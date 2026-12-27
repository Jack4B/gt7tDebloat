# Analiza projektów źródłowych

Z tych projektów wzięte są fakty (nazwy pakietów i zachowanie systemu). Kod i opisy w LekkOS
napisano od nowa.

| Projekt | Licencja | Co wnosi | Czego nie przejmujemy |
| --- | --- | --- | --- |
| Universal Android Debloater NG | GPL-3.0 | około 480 pakietów OPlus z oceną ryzyka; przywracanie przez `install-existing` | oceny brane 1:1; część wpisów dotyczy starych wydań |
| Canta | LGPL-3.0 | obsługa stanów Shizuku i zgody, oznaczenia ryzyka przy pakiecie | odinstalowanie jako akcja domyślna |
| Faferer / ColorOS toolkit | MIT | sprawdzanie stanu po każdej operacji; na Androidzie 17 część pakietów zwraca `new state: default` i nic się nie zmienia | ocena `com.oplus.appplatform` jako „recommended” |
| op-debloat | GPL-3.0 | rozróżnienie ROM-ów CN i Global, profile, „najpierw spróbuj” | strażnik bootloopu działający w roocie; zastępuje go skrypt ratunkowy |
| realmeui-debloater | brak | schemat „odinstaluj, a gdy się nie da, wyłącz” | brak sprawdzania zależności |
| OPlus-Turbo | brak | ograniczanie w tle zamiast usuwania, `speed-profile` po OTA | agresywne zmiany ustawień systemu |

## Wnioski, które widać w kodzie

1. Komunikat komendy nie jest dowodem. O wyniku decyduje ponowny odczyt stanu (`SessionEngine`).
2. Zamrożenie jest domyślne. Odinstalować można tylko opisany pakiet systemowy, bo jego kopia zostaje
   w partycji.
3. `appops` wraca do `allow`, a nie `default`: na ColorOS wartość domyślna bywa zmieniona.
4. Przywracanie tylko oddaje. Nigdy nie usuwa niczego, co przybyło po zrobieniu kopii.
5. Liczniki wybudzeń rosną od startu telefonu, więc raport porównuje tempo na godzinę.

## Czerwone linie

Pakiety na sztywno zablokowane w `AndroidCore` i `OplusPlatform`. Plik z bazą nie może tego
osłabić: baza z niższym ryzykiem dla któregokolwiek z nich zostaje odrzucona.

| Obszar | Przykłady | Skutek usunięcia |
| --- | --- | --- |
| Rdzeń OPlus | `com.oplus.appplatform`, `com.oplus.exsystemservice`, `com.oplus.uxdesign`, `com.oplus.cosa` | SystemUI w pętli awarii, bootloop |
| Start i ekran blokady | `com.coloros.bootreg`, `com.coloros.lockassistant`, `com.oplus.keyguard*` | telefon nie wychodzi z konfiguracji lub blokady |
| Bezpieczeństwo | `com.oplus.safecenter`, `com.oplus.securitypermission`, `com.oplus.encryption` | brak uprawnień, utrata dostępu do danych |
| Sieć i telefonia | `com.oplus.wirelesssettings`, `com.oplus.nhs`, `com.oplus.subsys`, `com.coloros.simsettings` | brak zasięgu, Wi-Fi lub ustawień SIM |
| Zasilanie i procesy | `com.oplus.battery`, `com.oplus.athena*` | przegrzewanie, zabijanie aplikacji |
| Biometria | `com.oplus.face`, `com.oplus.fingerprints.fingerprintservice` | brak odblokowania |
| Launcher i gesty | `com.oppo.launcher`, `com.oplus.gesture`, `com.coloros.recents` | brak ekranu głównego |
| Android | SystemUI, Ustawienia, dostawcy danych, WebView, Usługi Google Play, instalator | bootloop lub nieużywalny telefon |

Do tego dochodzi ochrona zależna od telefonu: aktywny launcher, klawiatura, telefon, SMS, WebView,
usługi dostępności, administratorzy urządzenia, nakładki RRO oraz nieznane pakiety z UID systemu.
Łańcuch widżetów ColorOS 17 (`com.oplus.pantanal.ums`, `com.oplus.metis`, `com.oplus.obrain`,
`com.coloros.assistantscreen` i pokrewne) ma poziom „Ekspert” i nie wchodzi do żadnego profilu.

## Obserwacje z prawdziwego GT 7T

RMX5085, ColorOS 17.0.0.110 (EX01), raport z 27 grudnia 2026. Profil Zalecany: 48 z 52 pakietów zamrożonych.

Te pakiety system odmawia zamrozić (`new state: default`). Aplikacja zapamiętuje taką blokadę do
następnej kompilacji systemu i proponuje ograniczenie w tle:

- `com.tencent.soter.soterserver`
- `com.nearme.instant.platform`
- `com.oplus.olc`
- `com.oplus.gleanerservice`
