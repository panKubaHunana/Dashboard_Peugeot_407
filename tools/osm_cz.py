#!/usr/bin/env python3
"""
Offline mapa silnic ČR pro Dash 407 (typ silnice pro barvu rychloměru).

Vstup: výřez OSM (.osm.pbf, nejlépe už zúžený `osmium tags-filter` na silnice a zastavěná území).
Výstup: osm-cz.zip – jeden soubor JSON na čtverec mřížky 0,01° × 0,015° (stejná mřížka jako
SpeedLimit.kt v rádiu), název `<y>_<x>.json`, y = floor(lat/0,01), x = floor(lon/0,015).

Formát čtverce (v2):
  {"v":2,"roads":[{"h":highway,"m":maxspeed,"t":maxspeed:type…,"n":ref/název,"p":[lat,lon,dlat,dlon,…]}],
   "areas":[[lat,lon,dlat,dlon,…], …],
   "fuel":[[lat,lon,"název"], …]}   – čerpací stanice (amenity=fuel), pro automatické tankování
  Souřadnice v milióntinách stupně; první bod celý, další jako rozdíl od předchozího (menší soubor).
Silnice se rozdělí po čtvercích (s přesahem, aby nechyběly na okraji), obrys zastavěného území
se vloží celý do každého čtverce, kterého se dotkne (kvůli testu „bod uvnitř“).
"""
import json
import math
import sys
import time
import zipfile

import osmium

CELL_LAT = 0.01
CELL_LON = 0.015
MARGIN_LAT = 0.0025
MARGIN_LON = 0.00375
SIMPLIFY_M = 3.0

ROADS = {
    "motorway", "motorway_link", "trunk", "trunk_link", "primary", "primary_link", "secondary", "secondary_link",
    "tertiary", "tertiary_link", "unclassified", "residential", "living_street",
}
BUILT_UP = {"residential", "retail", "commercial"}
HINTS = ("maxspeed:type", "zone:traffic", "zone:maxspeed", "source:maxspeed")


def cell_y(lat):
    return math.floor(lat / CELL_LAT)


def cell_x(lon):
    return math.floor(lon / CELL_LON)


def cells_for_box(min_lat, min_lon, max_lat, max_lon):
    for y in range(cell_y(min_lat - MARGIN_LAT), cell_y(max_lat + MARGIN_LAT) + 1):
        for x in range(cell_x(min_lon - MARGIN_LON), cell_x(max_lon + MARGIN_LON) + 1):
            yield (y, x)


def simplify(pts, tol_m=SIMPLIFY_M):
    """Douglas–Peucker v metrech (lokální přepočet stupňů)."""
    if len(pts) < 3:
        return pts
    k_lon = 111_320.0 * math.cos(math.radians(pts[0][0]))
    k_lat = 111_320.0

    def dist(p, a, b):
        ax, ay = (a[1] - p[1]) * k_lon, (a[0] - p[0]) * k_lat
        bx, by = (b[1] - p[1]) * k_lon, (b[0] - p[0]) * k_lat
        dx, dy = bx - ax, by - ay
        l2 = dx * dx + dy * dy
        t = 0.0 if l2 == 0 else max(0.0, min(1.0, -(ax * dx + ay * dy) / l2))
        px, py = ax + t * dx, ay + t * dy
        return math.hypot(px, py)

    keep = [False] * len(pts)
    keep[0] = keep[-1] = True
    stack = [(0, len(pts) - 1)]
    while stack:
        i, j = stack.pop()
        best, idx = 0.0, -1
        for k in range(i + 1, j):
            d = dist(pts[k], pts[i], pts[j])
            if d > best:
                best, idx = d, k
        if idx >= 0 and best > tol_m:
            keep[idx] = True
            stack.append((i, idx))
            stack.append((idx, j))
    return [p for p, k in zip(pts, keep) if k]


def encode(pts):
    out = []
    plat = plon = 0
    for i, (lat, lon) in enumerate(pts):
        a, b = round(lat * 1e6), round(lon * 1e6)
        if i == 0:
            out += [a, b]
        else:
            out += [a - plat, b - plon]
        plat, plon = a, b
    return out


class Handler(osmium.SimpleHandler):
    def __init__(self):
        super().__init__()
        self.cells = {}
        self.ways = 0
        self.areas = 0
        self.fuel = 0

    def cell(self, key):
        c = self.cells.get(key)
        if c is None:
            c = self.cells[key] = {"roads": [], "areas": [], "fuel": []}
        return c

    def way(self, w):
        h = w.tags.get("highway")
        if h not in ROADS:
            return
        pts = []
        for n in w.nodes:
            if n.location.valid():
                pts.append((n.location.lat, n.location.lon))
        if len(pts) < 2:
            return
        pts = simplify(pts)
        hint = next((w.tags.get(k) for k in HINTS if w.tags.get(k)), "")
        name = w.tags.get("ref") or w.tags.get("name") or ""
        base = {"h": h, "m": w.tags.get("maxspeed", ""), "t": hint, "n": name}
        # Rozdělit po čtvercích: úsek patří do všech čtverců, kterých se (s přesahem) dotkne.
        pieces = {}  # key -> list of point lists
        for i in range(len(pts) - 1):
            a, b = pts[i], pts[i + 1]
            for key in cells_for_box(min(a[0], b[0]), min(a[1], b[1]), max(a[0], b[0]), max(a[1], b[1])):
                lst = pieces.setdefault(key, [])
                if lst and lst[-1][1] == i:
                    lst[-1][0].append(b)
                    lst[-1][1] = i + 1
                else:
                    lst.append([[a, b], i + 1])
        for key, lst in pieces.items():
            c = self.cell(key)
            for seg, _ in lst:
                c["roads"].append(dict(base, p=encode(seg)))
        self.ways += 1

    def add_fuel(self, tags, lat, lon):
        brand = tags.get("brand") or tags.get("name") or "Čerpací stanice"
        place = tags.get("addr:street") or tags.get("addr:city")
        name = f"{brand}, {place}" if place else brand
        for key in cells_for_box(lat, lon, lat, lon):
            self.cell(key)["fuel"].append([round(lat * 1e6), round(lon * 1e6), name])
        self.fuel += 1

    def node(self, n):
        if n.tags.get("amenity") == "fuel" and n.location.valid():
            self.add_fuel(n.tags, n.location.lat, n.location.lon)

    def area(self, a):
        if a.tags.get("amenity") == "fuel":
            for ring in a.outer_rings():
                pts = [(n.location.lat, n.location.lon) for n in ring if n.location.valid()]
                if pts:
                    self.add_fuel(a.tags, sum(p[0] for p in pts) / len(pts), sum(p[1] for p in pts) / len(pts))
                break
            return
        if a.tags.get("landuse") not in BUILT_UP:
            return
        for ring in a.outer_rings():
            pts = [(n.location.lat, n.location.lon) for n in ring if n.location.valid()]
            if len(pts) < 4:
                continue
            pts = simplify(pts)
            if len(pts) < 4:
                continue
            lats = [p[0] for p in pts]
            lons = [p[1] for p in pts]
            enc = encode(pts)
            for key in cells_for_box(min(lats), min(lons), max(lats), max(lons)):
                self.cell(key)["areas"].append(enc)
            self.areas += 1


def main(src, dst):
    t0 = time.time()
    h = Handler()
    h.apply_file(src, locations=True)
    today = time.strftime("%Y-%m-%d")
    with zipfile.ZipFile(dst, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for (y, x), c in sorted(h.cells.items()):
            body = {"v": 2, "roads": c["roads"], "areas": c["areas"], "fuel": c["fuel"]}
            z.writestr(f"{y}_{x}.json", json.dumps(body, ensure_ascii=False, separators=(",", ":")))
        meta = {"date": today, "cells": len(h.cells), "ways": h.ways, "areas": h.areas, "fuel": h.fuel,
                "grid": [CELL_LAT, CELL_LON], "source": "© OpenStreetMap contributors (ODbL)"}
        z.writestr("meta.json", json.dumps(meta, ensure_ascii=False))
    print(json.dumps(meta, ensure_ascii=False), f"{time.time() - t0:.0f} s", file=sys.stderr)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
