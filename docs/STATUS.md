# DASH 407 – stav 16. 12. 2026

- Produkční základ: c303591; stabilní vydání v4.7.1.46. Návrh 4.7.2 pouze na navrh-4.7.2.
- Kritická regrese: neviditelné okno BT hovoru, nemožnost zavěsit, černá obrazovka po vzdáleném ukončení. Příčina zamrznutí bez logů a HW testu nepotvrzena.
- v3.0 (697a67f) používala ACTION_CALL/ACTION_DIAL bez vlastního řízení hovoru. Ve 4.3 (7e9fdba) přidány polling AudioManageru a pokusy o zavěšení přes Telecom/sluchátka, ve 4.7.1 (830e44e) nahrazeny sledováním oznámení. Firmware nemusí publikovat oznámení, systémový telefon zůstává jediným zdrojem pravdy.
- Návrh vrací bezpečný výchozí nativní režim, volitelnou lištu se zapnutím v nastavení, přímé tlačítko Telefon; žádná akce po vzdáleném zavěšení; neověřený stav neblokuje další volání. Změny v TopBar/AutoStart zatím neprovádíme: mohou být samostatným faktorem, ověřit odděleně.
- Další krok: sestavit přes Kontrola návrhu (Actions). Test pouze na stojícím vozidle: výchozí nativní režim s originální lištou, poté custom lišta, poté opt-in DASH lišta. Ověřit příchozí/přijatý/odmítnutý, odchozí, vzdálené zavěšení, opakovaný hovor, odpojení BT, chybějící oznámení, návrat na plochu. Pokud zamrzne, získat logcat/ANR bez kontaktů a nepovolovat produkci.
- Testovací APK má versionCode 46 a označení 4.7.1.46.0-test; stabilní vydání se nemění. Před instalací záloha, rollback původním APK v4.7.1.46 se stejným podpisem a kódem verze (ověřit na konkrétní jednotce).
