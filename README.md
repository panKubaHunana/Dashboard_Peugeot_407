# Dash 407

Vlastní prostředí (launcher) pro autorádio s firmwarem QF (K706) v Peugeotu 407 SW: rychloměr s povolenou rychlostí, navigace, kniha jízd, tankování, servisní knížka, OBD a telefon.

## Jak začít

1. Potřebuješ JDK 17, Android SDK 35 a Gradle 8.11 nebo novější. Cestu k SDK zapiš do `local.properties` (`sdk.dir=…`).
2. Zkušební sestavení: `gradle :app:assembleDebug`.
3. Testy bez rádia: `gradle :app:testDebugUnitTest`. Se `SNIMKY=/tmp/snimky` navíc uloží obrázky všech obrazovek.

## Vydání

- Push do `main` sestaví a vydá novou verzi, kterou rádio nabídne k aktualizaci.
- Návrhy patří do větve `navrh-<verze>`; ta se jen zkompiluje a nic nevydá.
- Před vydáním zvyš `versionName` v `app/build.gradle.kts` a doplň `.github/release-notes.md`.

## Projektová dokumentace

- [Aktuální stav a další krok](docs/STATUS.md)
- [Důležitá rozhodnutí a jejich důvody](docs/DECISIONS.md)
