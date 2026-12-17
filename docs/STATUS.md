# DASH 407 – 5.0

Nová spodní lišta nahrazuje původní dok. Další krok je ověření plovoucích oken a hlasitosti na stojícím rádiu po instalaci aktualizace.


## 17. 12. 2026 – nativní test na větvi navrh-5.0.1-radio
- Uživatel potvrdil, že APK 4.7.1.46.0-test selhalo v rádiu i bez experimentální lišty hovorů: černá obrazovka, nemožnost ukončit hovor. Nejde o schválenou opravu.
- PWA předloha není nativní vzhled. Produkční v5.0 (f801b718) přidalo nativní dok, nikoliv nové widgety z předlohy. Zkušební větev vychází přímo z této revize.
- Navrženy nativní kovové widgety a výslovně volitelná předloha Domů v Nastavení > Widgety; záloha původních widgetů Domů. Kontakty a ostatní stránky se nemění. Skutečné hodnoty, nikoliv údaje z makety. 
- Dok: pokud nefungují plovoucí okna, standardní otevření aplikace. OEM lištu klimatizace nelze zaručeně skrýt pomocí Android immersive; bez ověření firmware ji nenahrazujeme. Hlasitost závisí na OEM.
- Zachováno volitelné pozorování oznámení z předchozího návrhu, nikoliv oprava příčiny pádu. Diagnostické logy Dash407Diag bez jména/telefonního čísla. Nejdříve izolovaný test OEM telefonu s ukončeným DASH a záznam logcat; až poté další oprava BT.
- Vývojová větev, testovací APK a snímky v Actions; test na skutečném rádiu není proveden. Žádné produkční vydání ani Cloudflare.
