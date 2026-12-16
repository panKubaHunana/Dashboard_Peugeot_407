# Test 4.7.2 – Bluetooth telefon

Pouze ve stojícím autě. Testovací APK má stejný applicationId a versionCode 46 jako výchozí stable build 46; podpis APK byl ověřen, shodu s instalovaným certifikátem ověří instalátor Androidu. Zálohuj nastavení a měj připravené původní APK v4.7.1.46. Při odmítnutí instalace kvůli podpisu nebo novější instalované verzi nic neodinstalovávej a nahlas chybu.

1. Nastavení › Telefon a kontakty: vyber skutečnou OEM aplikaci Bluetooth telefonu. Vypni zkušební lištu DASH; pro první izolovaný test dočasně použij původní horní lištu rádia, autostart vypni, pokud zasahuje do zobrazení telefonu.
2. Spáruj telefon a přidej nebo zkontroluj kontakt Rychlé volby č. 4.
3. Zavolej přes widget, ověř systémové okno a ukonči hovor v telefonu rádia. Pokud se okno neukáže, použij tlačítko Telefon pod widgetem; poznamenej si, zda se správná OEM aplikace otevře.
4. Zopakuj odchozí hovor, nech jej ukončit protistranou. Rádio se musí vrátit do normálního stavu. Zopakuj bez restartu.
5. Příchozí hovor: přijmout, odmítnout, zavěsit lokálně, vzdáleně. Ověřit i odpojení/připojení BT a návrat na plochu.
6. Až po bezchybném nativním testu zapínej po jednom vlastní horní lištu a autostart. Zopakuj testy; pokud chyba vznikne až po zapnutí některé funkce, označ ji.
7. Volitelně zapni Zkušební lištu hovorů DASH. Vyžaduje funkční přístup k oznámením a potvrzený zdroj. Bez potvrzené akce se nesmí zobrazit aktivní zelené/červené ovládání; použij Telefon. Po skončení a po odpojení posluchače se stav musí vyčistit.
8. Při zamrznutí nepokračuj v pokusech za jízdy a neschvaluj návrh. Pokud je bezpečně dostupné ADB, zaznamenej logcat (main/system/crash) včetně okamžiku hovoru a případného ANR; před sdílením odstraň telefonní čísla, jména a klíče. Přesná příčina černé obrazovky dosud není potvrzena.

Pro produkční schválení požadujeme alespoň dvě úspěšná opakování každého scénáře, pokračující reakci launcheru, obnovení zvuku a žádný hardreset. PWA otestovala pouze simulaci.
