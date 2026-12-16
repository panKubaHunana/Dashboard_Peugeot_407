# DASH 407 – stav 16. 12. 2026

- Produkční základ: c303591; stabilní vydání v4.7.1.46. Návrh 4.7.2 pouze na navrh-4.7.2.
- Kritická regrese: neviditelné okno BT hovoru, nemožnost zavěsit, černá obrazovka po vzdáleném ukončení. Příčina zamrznutí bez logů a HW testu nepotvrzena.
- v3.0 (697a67f) používala ACTION_CALL/ACTION_DIAL bez vlastního řízení hovoru. Ve 4.3 (7e9fdba) přidány polling AudioManageru a pokusy o zavěšení přes Telecom/sluchátka, ve 4.7.1 (830e44e) nahrazeny sledováním oznámení. Firmware nemusí publikovat oznámení, systémový telefon zůstává jediným zdrojem pravdy.
- Návrh vrací bezpečný výchozí nativní režim, volitelnou lištu se zapnutím v nastavení, přímé tlačítko Telefon; žádná akce po vzdáleném zavěšení; neověřený stav neblokuje další volání. Změny v TopBar/AutoStart zatím neprovádíme: mohou být samostatným faktorem, ověřit odděleně.
- Další krok: sestavit přes Kontrola návrhu (Actions). Test pouze na stojícím vozidle: výchozí nativní režim s originální lištou, poté custom lišta, poté opt-in DASH lišta. Ověřit příchozí/přijatý/odmítnutý, odchozí, vzdálené zavěšení, opakovaný hovor, odpojení BT, chybějící oznámení, návrat na plochu. Pokud zamrzne, získat logcat/ANR bez kontaktů a nepovolovat produkci.
- Testovací APK má versionCode 46 a označení 4.7.1.46.0-test; stabilní vydání se nemění. Před instalací záloha, rollback původním APK v4.7.1.46 se stejným podpisem a kódem verze (ověřit na konkrétní jednotce).

## Výsledek sestavení 16. 12. 2026

- Kontrola návrhu [#35](https://github.com/panKubaHunana/Dashboard_Peugeot_407/actions/runs/49763245251), zdrojový commit `ac5c1f7dcd30904f8ad9d5da0ca7dc79f31c7aa7`: SUCCESS; Kotlin/R8 sestavení i task testDebugUnitTest/recordPaparazziDebug dokončeny. Artefakt `Dash407-navrh-apk` (ID 16981447860, platnost do 23. 12. 2026) stažen a zkontrolován.
- APK `DASH407_4.7.2_BT_TEST.apk`: 3 983 418 B, applicationId `cz.kuba.dash407`, versionName `4.7.1.46.0-test`, versionCode 46, SHA-256 `c7577c5ae8786efff95a803148da7dd29f6bcb5ab9e5207133c869957335eb6a`. Integrita ZIP/APK a kryptografický v2 podpis včetně digestu obsahu ověřeny, shoda certifikátu s již nainstalovaným APK na konkrétním rádiu zatím neověřena.
- Skutečné BT volání a černá obrazovka: stále čeká na HW test. Produkční main a stabilní release v4.7.1.46 beze změny. Bez nasazení na Cloudflare.
