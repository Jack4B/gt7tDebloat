# Platformy: jak dodać nowy system

LekkOS obsługuje dziś jedną rodzinę: OPlus (ColorOS, realme UI, OxygenOS). Silnik, kopie, raporty
i ekrany nie znają żadnego producenta z nazwy. Wszystko, co zależy od systemu, siedzi w trzech
miejscach:

| Co | Gdzie |
| --- | --- |
| Wykrywanie, wersja, region, czerwone linie, pakiety do ART | `core/.../platform/<Nazwa>Platform.kt` |
| Opisane pakiety | `app/src/main/assets/<id>_packages.json` |
| Instrukcja odblokowania zapisu z powłoki | `ShellUnlockHint` i `ui/setup/UnlockTexts.kt` |

Na nierozpoznanym systemie aplikacja działa w trybie odczytu: skan, kopie i przywracanie tak,
zamrażanie nie. To zamierzone, bo bez listy czerwonych linii nie ma jak chronić przed bootloopem.

## Kroki

1. Napisz `object XyzPlatform : OemPlatform` i dopisz go do `PlatformRegistry.all`.
2. Dodaj `xyz_packages.json`. Pole `platform` musi równać się `id`, `version` to data RRRRMMDD.
3. Jeśli system ma własną blokadę powłoki, dodaj wartość do `ShellUnlockHint`. Kompilator wskaże
   `when`, w którym brakuje tekstu.
4. Dopisz nazwę systemu do `unsupported_body` w `res/values` i `res/values-en`.
5. Uruchom `./gradlew :core:test`. `PlatformContractTest` i `PackageDatabaseIntegrityTest`
   przechodzą po wszystkich platformach z rejestru, więc nowa jest sprawdzana bez dopisywania testów.
   Dodaj tylko przypadki wykrywania z prawdziwego `getprop`.

`PlatformRegistry.isCriticalAnywhere` sumuje czerwone linie wszystkich platform. Nowa platforma może
więc ochronę tylko zaostrzyć, nigdy poluzować innej.

## Plan dla HyperOS

Status: zaplanowane, w kodzie nie ma jeszcze nic poza miejscem na wpięcie. Nazwy pakietów pochodzą
z listy UAD-NG. Punkty oznaczone „do sprawdzenia” wymagają prawdziwego telefonu.

### Etap 1. Tylko odczyt

- `HyperOsPlatform`, `id = "hyperos"`, nazwa „HyperOS / MIUI”.
- Wykrywanie: `ro.mi.os.version.name` (HyperOS), zapasowo `ro.miui.ui.version.name` (MIUI).
- Region: fragment oznaczenia kompilacji, np. `CNXM` oznacza Chiny, a `EUXM` i `MIXM` wersje globalne.
- Zebrać z telefonu `getprop`, `pm list packages -f -U` oraz zrzuty `dumpsys`, zanonimizować
  i dodać jako dane testowe parserów.
- Do sprawdzenia: format `dumpsys batterystats` i `meminfo` na HyperOS.

### Etap 2. Czerwone linie

Dokładne nazwy, które trafią do `criticalRules`:

| Obszar | Pakiety |
| --- | --- |
| Rdzeń | `com.miui.system`, `com.miui.rom`, `com.miui.core`, `com.miui.core.internal.services` |
| Bezpieczeństwo i uprawnienia | `com.miui.securitycenter`, `com.miui.securitycore`, `com.miui.securityadd`, `com.lbe.security.miui` |
| Konto i lokalizacja telefonu | `com.xiaomi.finddevice`, `com.xiaomi.micloud.sdk`, `com.xiaomi.xmsf` |
| Interfejs | `com.miui.home`, `com.mi.android.globallauncher`, `com.miui.notification`, `com.xiaomi.misettings` |
| Zasilanie | `com.miui.powerkeeper` |
| Instalator | `com.miui.global.packageinstaller` |
| Sieć i telefonia | `com.miui.systemui.carriers.overlay`, `com.android.wifi.resources.xiaomi`, nakładki `*.overlay.miui` |

Nakładki RRO są już chronione na każdej platformie. `com.xiaomi.xmsf` obsługuje powiadomienia push
i UAD-NG daje mu poziom „Expert”; na start zostaje chroniony, a do bazy można go przenieść, gdy
potwierdzimy skutki na telefonie.

### Etap 3. Baza pakietów

- `hyperos_packages.json`. UAD-NG ma dla Xiaomi, Redmi i POCO około 300 wpisów, z czego około 190
  z oceną „Recommended”. Opisy piszemy od zera po polsku i angielsku, bo lista UAD-NG jest na GPL-3.
- Pierwsza wersja: około 80 pewnych pozycji (`com.miui.msa.global`, `com.miui.analytics`,
  Mi Browser, GetApps, Mi Video, partnerzy), reszta później.
- Pakiety nieznane pozostają „tylko zamrażanie”, jak na OPlus.

### Etap 4. Odblokowanie powłoki

- Nowa wartość `ShellUnlockHint.XIAOMI_SECURITY_SETTINGS`: Opcje programisty › „Debugowanie USB
  (ustawienia bezpieczeństwa)”. Przełącznik wymaga konta Xiaomi i karty SIM.
- Do sprawdzenia: czy ten przełącznik wpływa na `pm disable-user`, czy tylko na nadawanie uprawnień.
- Do sprawdzenia: które pakiety nowsze HyperOS odmawia wyłączyć. Aplikacja już to obsłuży:
  sprawdza stan po każdej komendzie i pokazuje „Zablokowane przez producenta” zamiast sukcesu.

### Etap 5. Wydanie

- Test na jednym telefonie Global i jednym CN: Punkt Zero, profil Minimalny, restart, przywrócenie.
- Pierwsze wydanie tylko z profilem Minimalnym; pozostałe po zebraniu raportów.

## Następne w kolejce

| System | Wykrywanie | Uwaga |
| --- | --- | --- |
| One UI | `ro.build.version.oneui` | Knox i `com.sec.*` wymagają własnych czerwonych linii |
| OriginOS / Funtouch | `ro.vivo.os.version` | ta sama ścieżka co HyperOS |
