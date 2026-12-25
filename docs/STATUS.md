# DASH 407 – stav

- V rádiu: 6.0.4 (test v autě 25. 12. 2026: vše z posledních změn funguje).
- Návrh 6.0.5 (větev `navrh-6.0.5`, nevydáno): 0 km/h u stojícího auta, teplota klimatizace na spodní liště. Neověřeno v rádiu: hodnoty teploty.
- Verze 6.0.4 (vydána 25. 12. 2026): okno probíhajícího hovoru podle zpráv Bluetooth telefonu rádia (`com.qf.bluetooth`).
- Verze 6.0.4 dál: typ silnice z offline mapy `assets/silnice.bin` (vyrábí `tools/roads_cz.py` z dat OpenStreetMap / Overture), hlasitost přes firmware QF (`car/RadioVolume.kt`), signalizace klimatizace z `com.qf.vehicle` (`car/Climate.kt`), volba spouštěče rádia (`car/RadioLauncher.kt`).
