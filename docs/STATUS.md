# DASH 407 – 5.0

Nová spodní lišta nahrazuje původní dok. Další krok je ověření plovoucích oken a hlasitosti na stojícím rádiu po instalaci aktualizace.


## 17. 12. 2026 – nativní test na větvi navrh-5.0.1-radio
- Uživatel potvrdil, že APK 4.7.1.46.0-test selhalo v rádiu i bez experimentální lišty hovorů: černá obrazovka, nemožnost ukončit hovor. Nejde o schválenou opravu.
- PWA předloha není nativní vzhled. Produkční v5.0 (f801b718) přidalo nativní dok, nikoliv nové widgety z předlohy. Zkušební větev vychází přímo z této revize.
- Navrženy nativní kovové widgety a výslovně volitelná předloha Domů v Nastavení > Widgety; záloha původních widgetů Domů. Kontakty a ostatní stránky se nemění. Skutečné hodnoty, nikoliv údaje z makety. 
- Dok: pokud nefungují plovoucí okna, standardní otevření aplikace. OEM lištu klimatizace nelze zaručeně skrýt pomocí Android immersive; bez ověření firmware ji nenahrazujeme. Hlasitost závisí na OEM.
- Zachováno volitelné pozorování oznámení z předchozího návrhu, nikoliv oprava příčiny pádu. Diagnostické logy Dash407Diag bez jména/telefonního čísla. Nejdříve izolovaný test OEM telefonu s ukončeným DASH a záznam logcat; až poté další oprava BT.
- Vývojová větev, testovací APK a snímky v Actions; test na skutečném rádiu není proveden. Žádné produkční vydání ani Cloudflare.

## 17. 12. 2026 – dokončený nativní test 5.0.1.47-test2

- Zdroj `c6df3f75be75258c7bc6f586b902fa5e71c8c27b`, [Actions #41](https://github.com/panKubaHunana/Dashboard_Peugeot_407/actions/runs/50064621322): SUCCESS, Kotlin/R8 a jednotkové testy prošly. Nativní snímek Paparazzi vytvořen, vizuálně zkontrolován; zobrazuje celou předlohu Domů a dok, bez OEM HVAC a služby horní lišty. Údaje v něm jsou ukázkové.
- APK `DASH407_5.0.1_RADIO_TEST.apk`, 4 017 342 B, manifest `cz.kuba.dash407`, versionName `5.0.1.47-test2`, versionCode 47, SHA-256 `b8cf3854a78c1195770790189dba8227cdd47a4a5b457fd75fc59cac74d72066`. Integrita ZIP, APK v2 kryptografický podpis a digest obsahu ověřeny; certifikát shodný s předchozím testovacím APK. Uložen APK a PNG do souborů uživatele.
- Předchozí interní test1 měl oříznuté teploty v kompaktní předpovědi; test2 je opravil. Volitelná nativní předloha z Nastavení > Widgety. Test2 ještě NENÍ ověřen na fyzickém rádiu a NEŘEŠÍ potvrzeně černý displej při telefonu; viz [test a diagnostika](https://github.com/panKubaHunana/Sansbox_Dash407/blob/main/RADIO_TEST_5.0.1.md).
- Produkční main f801b718 a latest v5.0 beze změny. PWA kód/verze nezměněny, Cloudflare bez nasazení.
