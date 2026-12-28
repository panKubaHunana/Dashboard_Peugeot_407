# DASH 407 – stav

- Verze 7.0 (návrh, větev `navrh-7.0`, 28. 12. 2026): opravy zbylých nálezů auditu 6.0.11 a trvalé testy (`app/src/test`). V rádiu neověřeno. Další krok: schválení, pak kontrola v autě podle seznamu ve zprávě k verzi 7.0.
  - Data: `data/SafeFile.kt` (zápis s fsync, poškozený soubor stranou), obnova zálohy ve dvou krocích (`data/Backup.kt`), nejnovější stav tachometru místo nejvyššího, časy přes `data/Clock.kt`, ustálé chyby v `data/Diag.kt` (Nastavení › Záznam pádů).
  - Beze změny z auditu: podpisový klíč (B1, rozhodnutí v docs/DECISIONS.md), dotyková zóna Rychlé volby (V6, záměr). Zprávy o hovoru od cizí aplikace (V7) se omezují jen tím, že rádio musí mít svůj telefon.
- Verze 6.6.1 (vydána 26. 12. 2026, poslední verze ověřená v rádiu, záchytný bod pro návrat): spodní lišta má zpět zkratky aplikací, ovládání klimatizace z 6.6 odstraněno. Piktogramy a teploty zůstávají.
- Verze 6.6 (vydána 26. 12. 2026): ovládání klimatizace příkazem CAN boxu Raise 0x8A. V autě bez reakce, nefunguje ani z původní lišty rádia.
- Verze 6.5.1 (vydána 26. 12. 2026): Rychlá volba vytáčí službou telefonu rádia `com.qf.bluetooth` (příkaz 4 dialing, `data/CallState.kt` dial), dřív ji ACTION_CALL poslal přes SIM v rádiu. Po hovoru ze SIM protokol ukázal, že displej vypnul Android a buzení nepomohlo. Bez připojeného mobilu se jen ukáže hláška, na SIM se nepřechází. V autě neověřeno.
- Verze 6.5 (vydána 26. 12. 2026, stejný obsah jako 6.0.12, jen nové číslo): opravy z auditu 6.0.11. Rychloměr podle povolené rychlosti z mapy (`data/SpeedZone.kt`), OBD: platnost hodnot 10 s, opakované hledání řídicí jednotky, kódy ověřené proti PID 01 a oprava jejich čísel (dřív „P401“ místo „P0401“), mlčící OBD za jízdy neukončí jízdu (`car/Engine.kt` onSpeed), výpadek GPS do 10 min se doplní vzdušnou čarou (`data/Trip.kt`), Přijmout při neúspěchu otevře telefon rádia. Další krok: test v autě (neověřeno v rádiu).
- Verze 6.0.11 (vydána 25. 12. 2026): ruční záchrana zhaslého displeje z horní lišty (`car/CallScreen.kt` touched/rescue). Neověřeno v rádiu.
- Verze 6.0.10 (vydána 25. 12. 2026): zavěšení příkazem 5 (příkazy 1–3 rádio bez své obrazovky hovoru zahodí); po hovoru `car/CallScreen.kt` zapisuje stav displeje a znovu ho rozsvítí (černá obrazovka po hovoru, příčina nepotvrzená). Neověřeno v rádiu.
- Verze 6.0.9 (vydána 25. 12. 2026): panel jasu tahem dolů z horní lišty (`bar/BrightnessView.kt`, `data/Brightness.kt`, systémový jas Androidu). Neověřeno v rádiu; hodnoty ukazuje Nastavení › Lišty.
- Verze 6.0.8 (vydána 25. 12. 2026): `car/TripGuard.kt` ve verzi 6.0.6 obrazovku TRIP v autě nezavřel (příčina nezjištěna); nově nezávisí na názvu aplikace a zapisuje cizí obrazovky do Nastavení › Lišty.
- Verze 6.0.7 (vydána 25. 12. 2026): hlídač polohy v `data/Gps.kt` (za jízdy zamrzla rychlost, jiná aplikace GPS dostávala). Neověřeno v rádiu; výpadky ukazuje Nastavení › Poloha.
- Verze 6.0.6 (vydána 25. 12. 2026): `car/TripGuard.kt` zavírá obrazovku výrobce „řidicí počítač“ po stisku TRIP (neověřeno v rádiu); hlasitost na spodní liště je vpravo.
- V rádiu: 6.0.4 (test v autě 25. 12. 2026: vše z posledních změn funguje).
- Verze 6.0.5 (vydána 25. 12. 2026): 0 km/h u stojícího auta, teplota klimatizace na spodní liště. Neověřeno v rádiu: hodnoty teploty.
- Verze 6.0.4 (vydána 25. 12. 2026): okno probíhajícího hovoru podle zpráv Bluetooth telefonu rádia (`com.qf.bluetooth`).
- Verze 6.0.4 dál: typ silnice z offline mapy `assets/silnice.bin` (vyrábí `tools/roads_cz.py` z dat OpenStreetMap / Overture), hlasitost přes firmware QF (`car/RadioVolume.kt`), signalizace klimatizace z `com.qf.vehicle` (`car/Climate.kt`), volba spouštěče rádia (`car/RadioLauncher.kt`).
