# DASH 407 – stav

- V rádiu: 6.0.3.
- Návrh 6.0.4 (větev `navrh-6.0.4`, nevydáno): okno probíhajícího hovoru podle zpráv Bluetooth telefonu rádia (`com.qf.bluetooth`).
- Návrh 6.0.4 dál: typ silnice z offline mapy `assets/silnice.bin` (vyrábí `tools/roads_cz.py` z dat OpenStreetMap / Overture), hlasitost přes firmware QF (`car/RadioVolume.kt`), signalizace klimatizace z `com.qf.vehicle` (`car/Climate.kt`), volba spouštěče rádia (`car/RadioLauncher.kt`).
- Neověřeno v rádiu: hlasitost, údaje klimatizace a změna spouštěče; výsledky ukazují karty v Nastavení (Lišty, Spuštění po zapnutí rádia, O aplikaci).
- Další krok: Kubovo schválení, pak test ve stojícím autě – odchozí, příchozí a odmítnutý hovor, zavěšení z okna hovoru.
- Neověřeno v rádiu: názvy zpráv a příkazy služby telefonu (rozhraní výrobce není veřejně zdokumentované).
