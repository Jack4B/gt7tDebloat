# Platformy: jak dodać nowy system

LekkOS sprząta dziś jedną rodzinę: OPlus (ColorOS, realme UI, OxygenOS). HyperOS i MIUI rozpoznaje
tylko do odczytu. Silnik, kopie, raporty i ekrany nie znają żadnego producenta z nazwy. Wszystko,
co zależy od systemu, siedzi w trzech miejscach:

| Co | Gdzie |
| --- | --- |
| Wykrywanie, wersja, region, czerwone linie, pakiety do ART | `core/.../platform/<Nazwa>Platform.kt` |
| Opisane pakiety | `app/src/main/assets/<id>_packages.json` |
| Instrukcja odblokowania zapisu z powłoki | `ShellUnlockHint` i `ui/setup/UnlockTexts.kt` |

Ile wolno na danym systemie, mówi `SupportLevel`:

| Poziom | Skan, kopie, przywracanie | Zamrażanie i ograniczanie w tle | Odinstalowanie |
| --- | --- | --- | --- |
| `READ_ONLY` i system nierozpoznany | tak | nie | nie |
| `TRIAL` | tak | tylko pozycje „Bezpieczne” z bazy | nie |
| `FULL` | tak | tak, poza chronionymi | tak, jeśli system ma kopię pakietu |

Granic pilnuje `BootloopGuard` w silniku, więc obejście ekranu ich nie zmieni.

## Kroki

1. Napisz `object XyzPlatform : OemPlatform` z `SupportLevel.READ_ONLY` i dopisz go do
   `PlatformRegistry.all`. Czerwone linie wpisz do `criticalRules`, zanim dodasz bazę; pilnuje tego
   `PlatformContractTest`. Na `TRIAL` i `FULL` przechodź dopiero po teście na telefonie.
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

Status: kod etapów 1–4 jest gotowy, etap 5 czeka na telefon. HyperOS pozostaje `READ_ONLY`.
Nazwy pakietów i zgłoszenia awarii pochodzą z listy UAD-NG i publicznych poradników, a nie z naszych testów.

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

### Etap 2. Czerwone linie (kod gotowy)

Tych pakietów nie da się na żadnym systemie zamrozić, ograniczyć ani odinstalować:

| Obszar | Pakiety | Powód |
| --- | --- | --- |
| Rdzeń | `com.miui.system`, `com.miui.rom`, `com.miui.core`, `com.miui.core.internal.services*`, `com.android.provision` | bez nich system nie działa |
| Zgłaszane pętle restartów | `com.miui.securitycenter`, `com.miui.securitycore`, `com.miui.securityadd`, `com.miui.powerkeeper`, `com.miui.packageinstaller`, `com.miui.global.packageinstaller`, `com.android.updater`, `com.android.htmlviewer`, `com.google.android.ext.shared` | zależnie od wydania i modelu |
| Uprawnienia | `com.lbe.security.miui`, `com.miui.guardprovider`, `com.xiaomi.powerchecker` | aplikacje nie dostaną zgód |
| Konto i push | `com.xiaomi.account`, `com.xiaomi.finddevice`, `com.xiaomi.micloud.sdk`, `com.xiaomi.xmsf` | blokada aktywacji, reset z Ustawień, powiadomienia |
| Interfejs | `com.miui.home`, `com.mi.android.globallauncher`, `miui.systemui.plugin`, `com.miui.notification`, `com.xiaomi.misettings`, `com.miui.miwallpaper`, `com.miui.face`, `com.miui.systemui.*` | gesty, centrum sterowania, ekran blokady |
| Łączność i sprzęt | `com.xiaomi.phone`, `com.xiaomi.bluetooth`, `com.xiaomi.mbnloader`, `com.miui.euicc`, `com.xiaomi.bsp.gps.nps`, `com.trustonic.*` | telefon, eSIM, GPS, klucze |

Nakładki `*.overlay*` i `*.rro*`, `com.android.wifi*` i `com.android.networkstack*` chroni wspólna lista Androida.
Część źródeł uważa `updater`, `securitycenter` czy `htmlviewer` za bezpieczne od MIUI 13. Zostają
chronione, bo korzyść z ich wyłączenia jest mała, a skutek pomyłki duży.

### Etap 3. Baza pakietów (gotowa, niesprawdzona na telefonie)

- `hyperos_packages.json`: 345 pozycji, w tym 207 aplikacji Xiaomi i jej partnerów, 36 chronionych
  z wyjaśnieniem i 102 wspólne z bazą OPlus (Google, Meta, partnerzy). Opisy napisane od zera.
- Pozycje Xiaomi nigdy nie mają oceny łagodniejszej niż w UAD-NG. Wśród wspólnych jest 10 wyjątków, np.
  podpowiedzi drukarek i wygaszacz ekranu, z tą samą oceną co na OPlus. Zegar, aparat, galeria, zrzuty ekranu, motywy
  i aktualizator aplikacji mają poziom „Eksperckie”, więc żaden profil ich nie rusza.
- Na HyperOS skan pokazuje dzięki temu kondycję, opisy i filtry, ale bez rad „można zamrozić”.

### Etap 4. Odblokowanie powłoki (teksty gotowe, skutek do sprawdzenia)

- `ShellUnlockHint.XIAOMI_SECURITY_SETTINGS`: „Debugowanie USB (ustawienia bezpieczeństwa)”. Wymaga
  karty SIM, internetu komórkowego i konta Xiaomi. Instrukcja pojawia się na telefonach Xiaomi jeszcze
  przed skanem, według nazwy producenta.
- Zgłoszenia z HyperOS 4 (Android 17) mówią, że system odmawia powłoce zamrożenia („Cannot disable system
  packages”) i odinstalowania („only root can delete system app”) niezależnie od tego przełącznika.
  Aplikacja traktuje to jako blokadę producenta i proponuje ograniczenie w tle. Nie potwierdziliśmy tego sami.
- Do sprawdzenia: czy na takim telefonie działa `cmd appops set … RUN_ANY_IN_BACKGROUND ignore`,
  a jeśli tak, czy samo ograniczenie wystarcza. Do rozważenia: `pm suspend`, który według zgłoszeń przechodzi.

### Etap 5. Wydanie (czeka na telefon)

Kod jest przygotowany: zmiana `SupportLevel.READ_ONLY` na `TRIAL` w `HyperOsPlatform` włącza zamrażanie
samych pozycji „Bezpieczne”. Wcześniej trzeba na jednym telefonie Global i jednym CN przejść tę listę:

1. Zebrać próbkę i sprawdzić, że żaden parser nie zgłasza „rozpoznał 0”.
2. Dodać próbkę do danych testowych w miejsce zmyślonych pakietów z `hyperOsPhone()`.
3. Zapisać wersję HyperOS i Androida oraz stan „Debugowanie USB (ustawienia bezpieczeństwa)”.
4. W wersji testowej z `TRIAL` utworzyć Punkt Zero i zamrozić tylko `com.miui.analytics`. Zapisać wynik.
5. Uruchomić telefon ponownie. Sprawdzić połączenie, SMS, Wi-Fi, aparat, odcisk palca i powiadomienia.
6. Zamrozić profil Minimalny, znowu uruchomić ponownie i powtórzyć sprawdzenie z punktu 5.
7. Przywrócić wszystko z Punktu Zero, a osobno sprawdzić skrypt ratunkowy z komputera.

Wydanie z `TRIAL` dopiero wtedy, gdy oba telefony przejdą całość. `FULL` po raportach z kilku modeli.

## Następne w kolejce

| System | Wykrywanie | Uwaga |
| --- | --- | --- |
| One UI | `ro.build.version.oneui` | Knox i `com.sec.*` wymagają własnych czerwonych linii |
| OriginOS / Funtouch | `ro.vivo.os.version` | ta sama ścieżka co HyperOS |
