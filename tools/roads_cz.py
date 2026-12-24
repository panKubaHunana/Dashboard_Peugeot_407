#!/usr/bin/env python3
"""
Offline mapa silnic ČR pro rychloměr Dash 407 → app/src/main/assets/silnice.bin

  python3 tools/roads_cz.py <pracovní složka> [vydání Overture, např. 2026-12-16.0]

Zdroj: OpenStreetMap v úpravě Overture Maps (ODbL, © OpenStreetMap contributors). Kde má silnice v OSM
povolenou rychlost, vezme se odtud. Kde chybí, platí v ČR 50 km/h v obci a 90 mimo ni; co z toho je, odhadne
model naučený na silnicích se známou rychlostí (zástavba kolem, hustota ulic a křižovatek, nejbližší známé úseky).
Přesnost odhadu skript změří na pětině známých silnic, které při učení schová, a vypíše ji.

Potřebuje: pyarrow, numpy, scipy, shapely, scikit-learn, pillow. Stažená data zůstanou v pracovní složce.

Formát (little endian): "SIL1", u16 rok, u8 měsíc, u8 den, i32 řádky, i32 sloupce mřížky, i32 začátek každé
buňky (+ konec poslední) od začátku dat, pak buňky zabalené raw deflate. Buňka 0,02° × 0,03° od LAT0/LON0:
varint počet názvů, názvy (varint délka + UTF-8), varint počet silnic a pro každou: bajt příznaků (bity 0–1 typ
0 obec / 1 mimo obec / 2 dálnice, bit 2 = rychlost je z OSM), bajt km/h, varint index názvu + 1, varint počet
bodů, body jako zigzag varint rozdíly (lat, lon) v 1e-5 stupně, první od rohu buňky.
"""
import gc
import os
import struct
import sys
import zlib

import numpy as np
import pyarrow.compute as pc
import pyarrow.dataset as ds
import pyarrow.fs as fs
import pyarrow.parquet as pq
import shapely
import shapely.ops
from PIL import Image, ImageDraw
from scipy.ndimage import uniform_filter
from scipy.sparse import coo_matrix
from scipy.spatial import cKDTree
from sklearn.ensemble import HistGradientBoostingClassifier

LON0, LAT0, LON1, LAT1 = 12.05, 48.5, 18.9, 51.1
CELL_LAT, CELL_LON = 2000, 3000  # v 1e-5 stupně
KX, KY = 111_320 * np.cos(np.radians(49.8)), 111_200  # metry na stupeň
PIXEL = 15.0  # rastr zástavby v metrech
STEP = 40.0  # odhad se počítá po 40 m silnice
CLASSES = ["motorway", "trunk", "primary", "secondary", "tertiary", "unclassified", "residential", "living_street"]
GUESSED = {"unclassified": 0, "tertiary": 1, "secondary": 2, "primary": 3, "trunk": 4}
TOWN, RURAL, MOTORWAY = 0, 1, 2
Image.MAX_IMAGE_PIXELS = None


def download(work, release):
    s3 = fs.S3FileSystem(anonymous=True, region="us-west-2")
    root = f"overturemaps-us-west-2/release/{release}/"
    f = pc.field
    box = (f("bbox", "xmin") < LON1) & (f("bbox", "xmax") > LON0) & (f("bbox", "ymin") < LAT1) & (f("bbox", "ymax") > LAT0)
    jobs = {
        "seg": ("theme=transportation/type=segment", ["geometry", "class", "speed_limits", "names", "routes"],
                box & (f("subtype") == "road") & f("class").isin(CLASSES)),
        "lu": ("theme=base/type=land_use", ["geometry", "subtype", "class"],
               box & f("subtype").isin(["residential", "developed", "education", "medical"])),
        "cz": ("theme=divisions/type=division_area", ["geometry"],
               box & (f("country") == "CZ") & (f("subtype") == "country") & (f("class") == "land")),
    }
    for name, (path, cols, where) in jobs.items():
        out = f"{work}/{name}.parquet"
        if not os.path.exists(out):
            pq.write_table(ds.dataset(root + path, filesystem=s3, format="parquet").to_table(columns=cols, filter=where), out)


def to_m(p):
    return np.column_stack(((p[:, 0] - LON0) * KX, (LAT1 - p[:, 1]) * KY))


def built_up(work):
    """Rastry: obytné plochy a veškerá zástavba."""
    t = pq.read_table(f"{work}/lu.parquet", columns=["geometry", "subtype", "class"])
    sub = np.array(t["subtype"].to_pylist())
    cls = np.array(t["class"].to_pylist(), dtype=object)
    geom = shapely.from_wkb(t["geometry"].to_numpy())
    size = int((LON1 - LON0) * KX / PIXEL), int((LAT1 - LAT0) * KY / PIXEL)
    homes = (sub == "residential") & (cls == "residential")
    other = np.isin(sub, ["developed", "education", "medical"]) | (cls == "garages")
    out = []
    for mask in (homes, other):
        img = Image.new("L", size)
        draw = ImageDraw.Draw(img)
        for poly in shapely.get_parts(geom[mask]):
            if poly.geom_type != "Polygon":
                continue
            for i, ring in enumerate([poly.exterior, *poly.interiors]):
                p = to_m(shapely.get_coordinates(ring)) / PIXEL
                if len(p) > 2:
                    draw.polygon(p.ravel().tolist(), fill=0 if i else 1)
        out.append(np.asarray(img))
    return out[0], np.maximum(out[0], out[1])


class Roads:
    def __init__(self, work):
        t = pq.read_table(f"{work}/seg.parquet", columns=["geometry", "class", "speed_limits", "names", "routes"])
        border = shapely.from_wkb(pq.read_table(f"{work}/cz.parquet")["geometry"].to_numpy())[0]
        shapely.prepare(border)
        geom = shapely.from_wkb(t["geometry"].to_numpy())
        keep = np.where(shapely.intersects(border, geom))[0]
        t = t.take(keep)
        self.deg = geom[keep]
        self.geom = shapely.transform(self.deg, to_m)
        self.len = shapely.length(self.geom)
        self.cls = np.array(t["class"].to_pylist())
        self.limits = [self._limits(x) for x in t["speed_limits"].to_pylist()]
        self.ref = [self._ref(x) for x in t["routes"].to_pylist()]
        self.name = [(x or {}).get("primary") or "" for x in t["names"].to_pylist()]

    @staticmethod
    def _limits(rules):
        out = []
        for r in rules or []:
            m = r["max_speed"]
            w = r["when"] or {}
            if m is None or any(w.get(k) for k in ("during", "using", "recognized", "mode", "vehicle")):
                continue  # jen v noci, jen nákladní…
            a, b = r["between"] or (0.0, 1.0)
            out.append((a, b, int(round(m["value"] * (1.609 if m["unit"] == "mph" else 1)))))
        return out

    @staticmethod
    def _ref(routes):
        refs = [r["ref"] for r in routes or [] if r["ref"] and not (r["network"] or "").lower().startswith(("e-road", "e_road"))
                and not r["ref"].startswith("E ")]
        return refs[0] if refs else ""


def samples(roads, which, step):
    n = np.maximum(1, (roads.len[which] / step).astype(int))
    seg = np.repeat(which, n)
    first = np.repeat(np.cumsum(n) - n, n)
    frac = (np.arange(len(seg)) - first + 0.5) / np.repeat(n, n)
    return seg, frac, shapely.get_coordinates(shapely.line_interpolate_point(roads.geom[seg], frac, normalized=True))


def features(roads, seg, p, work):
    homes, built = built_up(work)
    h, w = homes.shape

    def rc(q):
        return (q[:, 1] / PIXEL).astype(int).clip(0, h - 1), (q[:, 0] / PIXEL).astype(int).clip(0, w - 1)

    at = rc(p)
    cols = []

    def around(raster, sizes):
        for k in sizes:
            cols.append(uniform_filter(raster.astype("f4"), k, mode="constant")[at])
            gc.collect()

    def density(points):
        r = np.zeros((h, w), "f4")
        np.add.at(r, rc(points), 1)
        return r

    around(homes, (3, 7, 21))
    around(built, (5, 15, 41))
    streets = np.where(np.isin(roads.cls, ["residential", "living_street"]))[0]
    around(density(samples(roads, streets, 15.0)[2]), (7, 15, 31))
    ends = shapely.get_coordinates(np.concatenate([shapely.get_point(roads.geom, i) for i in (0, -1)]))
    around(density(ends), (7, 21))
    cols.append(np.array([GUESSED[c] for c in roads.cls[seg]], "f4"))
    cols.append(roads.len[seg].astype("f4"))
    return np.column_stack(cols)


def chain(roads, which, seg):
    """Sousední vzorky téže silnice – i přes konec úseku – pro vyhlazení odhadu."""
    first, last = np.searchsorted(seg, which), np.searchsorted(seg, which, side="right") - 1
    inner = np.where(seg[1:] == seg[:-1])[0]
    ends = {}
    for i, at in ((0, first), (-1, last)):
        q = np.round(shapely.get_coordinates(shapely.get_point(roads.geom[which], i)) * 10).astype("i8")
        for (x, y), k, s in zip(q.tolist(), which.tolist(), at.tolist()):
            ends.setdefault((x, y, roads.ref[k] or roads.cls[k]), []).append(s)
    joins = [(a, b) for l in ends.values() for i, a in enumerate(l) for b in l[:i] if a != b]
    e = np.concatenate([np.column_stack([inner, inner + 1]), np.array(joins)])
    m = coo_matrix((np.ones(len(e), "f4"), (e[:, 0], e[:, 1])), (len(seg), len(seg)))
    return (m + m.T).tocsr()


def guess(x, p, seg, kmh, known, links):
    """Pravděpodobnost obce (−1 mimo … +1 obec) pro každý vzorek; [known] = silnice, jejichž rychlost smí model vidět."""
    town = kmh <= 50
    ids = np.where(known)[0]
    tree = cKDTree(p[ids])

    def with_neighbours(q):
        out = []
        for c in np.array_split(q, max(1, len(q) // 200_000)):
            d, i = tree.query(p[c], k=24, workers=-1)
            d = np.where(seg[ids][i] == seg[c][:, None], np.inf, d)
            o = np.argsort(d, 1)[:, :4]
            d, t = np.take_along_axis(d, o, 1), np.take_along_axis(town[ids][i], o, 1).astype("f4")
            t[np.isinf(d)] = np.nan
            d[np.isinf(d)] = np.nan
            out.append(np.column_stack([x[c], d, t]))
        return np.concatenate(out)

    learn = ids[(kmh[ids] == 50) | (kmh[ids] == 90)]
    learn = np.random.default_rng(1).choice(learn, min(200_000, len(learn)), replace=False)
    model = HistGradientBoostingClassifier(max_iter=200).fit(with_neighbours(learn), town[learn])
    rest = np.where(~known)[0]
    prob = np.clip(model.predict_proba(with_neighbours(rest))[:, 1], 0.01, 0.99)
    u = np.empty(len(seg))
    u[rest] = 0.5 * np.log(prob / (1 - prob))
    u[ids] = np.where(town[ids], 5, -5)
    z = np.tanh(u)
    for _ in range(60):
        z = 0.5 * z + 0.5 * np.tanh(u + links @ z)
    return z


def report(roads, x, p, seg, kmh, usable, links):
    """Přesnost odhadu na schované pětině známých silnic (po silnicích a čtvercích 2,5 km)."""
    cell = (p // 2500).astype("i8")
    road = np.array([zlib.crc32(r.encode()) for r in roads.ref], "i8")[seg]
    hidden = usable & (((cell[:, 0] * 73856093) ^ (cell[:, 1] * 19349663) ^ road) % 5 == 0)
    z = guess(x, p, seg, kmh, usable & ~hidden, links)
    test = hidden & ((kmh == 50) | (kmh == 90))
    ok = (z > 0) == (kmh <= 50)
    print(f"odhad v obci / mimo obec: správně {ok[test].mean():.1%} délky")
    for name in GUESSED:
        c = roads.cls[seg] == name
        sign, right = (kmh[c] > 0).mean(), ok[test & c].mean()
        print(f"  {name:13} rychlost z OSM {sign:4.0%} · odhad správně {right:4.0%} · dohromady {sign + (1 - sign) * right:4.0%}")


def zone_of(cls, kmh):
    """Stejně jako RoadZone.of v aplikaci."""
    if cls == "motorway" or kmh >= 130:
        return MOTORWAY
    if kmh:
        return TOWN if kmh <= 50 else RURAL
    return TOWN if cls in ("residential", "living_street") else RURAL


def pieces(roads, k, town_at):
    """Úsek rozdělený na díly se stejným typem a rychlostí: (od, do, typ, km/h, z OSM)."""
    cls = roads.cls[k]
    cuts = {0.0, 1.0} | {c for a, b, _ in roads.limits[k] for c in (a, b)}
    guess_ = town_at.get(k)
    if guess_ is not None:
        n = len(guess_)
        cuts |= {(i + 1) / n for i in range(n - 1) if guess_[i] != guess_[i + 1]}
    cuts = sorted(cuts)
    out = []
    for a, b in zip(cuts, cuts[1:]):
        if b - a < 1e-6:
            continue
        mid = (a + b) / 2
        kmh = next((v for x, y, v in roads.limits[k] if x <= mid <= y), 0)
        if kmh:
            z = zone_of(cls, kmh)
        elif guess_ is not None:
            z = TOWN if guess_[min(int(mid * len(guess_)), len(guess_) - 1)] else RURAL
        else:
            z = zone_of(cls, 0)
        if out and out[-1][2:] == (z, kmh):
            out[-1] = (out[-1][0], b, z, kmh)
        else:
            out.append((a, b, z, kmh))
    return out


def varint(out, v):
    while v > 127:
        out.append(v & 127 | 128)
        v >>= 7
    out.append(v)


def zigzag(out, v):
    varint(out, v * 2 if v >= 0 else -v * 2 - 1)


def pack(roads, town_at, path, release):
    rows, cols = int((LAT1 - LAT0) * 1e5) // CELL_LAT + 1, int((LON1 - LON0) * 1e5) // CELL_LON + 1
    parts, meta = [], []
    for k in range(len(roads.cls)):
        ps = pieces(roads, k, town_at)
        for a, b, z, kmh in ps:
            parts.append((k, a, b))
            meta.append((z, kmh, roads.ref[k] or roads.name[k]))
    idx = np.array([k for k, _, _ in parts])
    ab = np.array([(a, b) for _, a, b in parts])
    g = roads.geom[idx]
    cut = np.where((ab[:, 0] > 0) | (ab[:, 1] < 1))[0]
    g[cut] = [shapely.ops.substring(x, a, b, normalized=True) for x, (a, b) in zip(g[cut], ab[cut])]
    # Zjednodušit na 2,5 m a dlouhé rovné úseky dělit po 600 m, ať každý leží ve své nebo sousední buňce.
    g = shapely.segmentize(shapely.simplify(g, 2.5), 600)
    cells = {}
    for line, m in zip(g, meta):
        q = shapely.get_coordinates(line)
        q = np.round(np.column_stack(((LAT1 - LAT0 - q[:, 1] / KY) * 1e5, q[:, 0] / KX * 1e5))).astype(int).tolist()
        run = [q[0]]
        for i in range(1, len(q)):
            if q[i] != run[-1]:
                run.append(q[i])
            here = (run[0][0] // CELL_LAT, run[0][1] // CELL_LON)
            if i == len(q) - 1 or (q[i][0] // CELL_LAT, q[i][1] // CELL_LON) != here:
                if len(run) > 1:
                    cells.setdefault(here, []).append((run, m))
                run = [q[i]]
    blobs, at = [], [0]
    for r in range(rows):
        for c in range(cols):
            here = cells.get((r, c))
            if here:
                blobs.append(cell_bytes(here, r, c))
            at.append(at[-1] + (len(blobs[-1]) if here else 0))
    y, mth, d = (int(v) for v in release.split(".")[0].split("-"))
    with open(path, "wb") as f:
        f.write(b"SIL1" + struct.pack("<HBBii", y, mth, d, rows, cols))
        f.write(struct.pack(f"<{len(at)}i", *at))
        f.write(b"".join(blobs))
    print(f"{path}: {os.path.getsize(path) / 1e6:.1f} MB, {len(cells)} buněk, {sum(map(len, cells.values()))} úseků")


def cell_bytes(items, r, c):
    names = sorted({m[2] for _, m in items if m[2]})
    index = {n: i + 1 for i, n in enumerate(names)}
    out = bytearray()
    varint(out, len(names))
    for n in names:
        b = n.encode()
        varint(out, len(b))
        out += b
    varint(out, len(items))
    for pts, (z, kmh, name) in items:
        out.append(z | (4 if kmh else 0))
        out.append(min(kmh, 255))
        varint(out, index.get(name, 0))
        varint(out, len(pts))
        la, lo = r * CELL_LAT, c * CELL_LON
        for a, b in pts:
            zigzag(out, a - la)
            zigzag(out, b - lo)
            la, lo = a, b
    z = zlib.compressobj(9, zlib.DEFLATED, -15)
    return z.compress(bytes(out)) + z.flush()


def main():
    work, release = sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else "2026-12-16.0"
    os.makedirs(work, exist_ok=True)
    download(work, release)
    roads = Roads(work)
    which = np.where(np.isin(roads.cls, list(GUESSED)))[0]
    seg, frac, p = samples(roads, which, STEP)
    kmh = np.zeros(len(seg), int)
    for k, a, b in zip(which, np.searchsorted(seg, which), np.searchsorted(seg, which, side="right")):
        for x, y, v in reversed(roads.limits[k]):
            kmh[a:b][(frac[a:b] >= x) & (frac[a:b] <= y)] = v
    x = features(roads, seg, p, work)
    links = chain(roads, which, seg)
    # 60 a 70 km/h bývá v obci i mimo ni, z nich se model neučí.
    usable = (kmh > 0) & ((kmh <= 50) | (kmh >= 80))
    report(roads, x, p, seg, kmh, usable, links)
    town = guess(x, p, seg, kmh, usable, links) > 0
    first = np.searchsorted(seg, which)
    town_at = {int(k): t for k, t in zip(which, np.split(town, first[1:]))}
    pack(roads, town_at, os.path.join(os.path.dirname(__file__), "../app/src/main/assets/silnice.bin"), release)


if __name__ == "__main__":
    main()
