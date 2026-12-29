# Platformy: jak dodać nowy system

LekkOS sprząta dziś jedną rodzinę: OPlus (ColorOS, realme UI, OxygenOS). HyperOS i MIUI rozpoznaje
tylko do odczytu. Silnik, kopie, raporty i ekrany nie znają żadnego producenta z nazwy. Wszystko,
co zależy od systemu, siedzi w trzech miejscach:

| Co | Gdzie |
| --- | --- |
| Wykrywanie, wersja, region, czerwone linie, pakiety do ART | `core/.../platform/<Nazwa>Platform.kt` |
| Opisane pakiety | `app/src/main/assets/<id>_packages.json` |
| Instrukcja odblokowania zapisu z powłoki | `ShellUnlockHint` i `ui/setup/UnlockTexts.kt` |

Na nierozpoznanym systemie i na platformie `READ_ONLY` aplikacja działa w trybie odczytu:
skan, kopie i przywracanie tak, zamrażanie nie. To zamierzone, bo bez listy czerwonych linii nie ma jak chronić przed bootloopem.

## Kroki

1. Napisz `object XyzPlatform : OemPlatform` z `SupportLevel.READ_ONLY` i dopisz go do
   `PlatformRegistry.all`. Na `FULL` zmień dopiero po krokach 2 i 3 oraz z czerwonymi liniami
   w `criticalRules`; pilnuje tego `PlatformContractTest`.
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

Status: etap 1 jest w kodzie, etapy 2–5 są zaplanowane. Nazwy pakietów pochodzą z listy UAD-NG.
Punkty oznaczone „do sprawdzenia” wymagają prawdziwego telefonu.

### Etap 1. Tylko odczyt (kod gotowy, czeka na próbkę z telefonu)

Zrobione:

- `HyperOsPlatform`, `id = "hyperos"`, `SupportLevel.READ_ONLY`. Strażnik odrzuca każde zamrożenie,
  odinstalowanie i ograniczenie, a ekrany nie pokazują tych przycisków ani oceny „kondycji”.
- Wykrywanie wyłącznie po `ro.mi.os.version.name` (HyperOS) i `ro.miui.ui.version.name` (MIUI).
- Wersja i kompilacja z `ro.mi.os.version.incremental`, np. `OS2.0.204.0.VGPMIXM`. `ro.build.display.id`
  zawiera tam tylko oznaczenie Androida.
- Region z liter 4 i 5 kodu na końcu kompilacji: `CN` to Chiny, a `MI`, `EU`, `IN`, `JP` i inne to
  wersje globalne. Zapasowo `ro.miui.build.region`.
- Przycisk „Zbierz próbkę” (`SampleCollector`): właściwości, pakiety systemowe i fragmenty `dumpsys`
  z wynikiem parsera, bez aplikacji właściciela.

Czego unikać przy wykrywaniu (wartości z publicznych plików `build.prop` na GitHubie):

- LineageOS na telefonach Xiaomi też ustawia `ro.miui.build.region`, a czasem `ro.mi.os.version.code`
  i `ro.mi.os.version.incremental`.
- HyperOS 1 podaje w `ro.miui.ui.version.name` wartość `V816`, więc sam ten klucz udaje MIUI.
- Chińskie wersje testowe mają zamiast numeru datę, np. `23.9.28`.
- `ro.miui.region` to ustawienie właściciela, a nie wariant systemu.

Zostało, bo wymaga prawdziwego telefonu:

- Próbka z HyperOS dodana do danych testowych. Dziś `hyperOsPhone()` ma prawdziwy format właściwości,
  ale zmyślone pakiety i `dumpsys`.
- Sprawdzenie formatu `dumpsys batterystats` i `meminfo`. Wiersz „parser rozpoznał 0” w próbce
  wskaże, który parser trzeba poprawić.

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

- Zmiana na `SupportLevel.FULL` razem z tą bazą.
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
