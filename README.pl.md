# LekkOS

[English](README.md)

Audyt, zamrażanie zbędnych pakietów i ograniczanie pracy w tle na telefonach realme, OPPO i OnePlus.
Bez roota, przez [Shizuku](https://shizuku.rikka.app/). Pisane pod realme GT 7T z ColorOS 17.

Aplikacja nie ma uprawnienia `INTERNET`: build kończy się błędem, jeśli jakakolwiek biblioteka je doda.

<p>
<img src="docs/img/audyt.png" width="200" alt="Audyt z wynikiem kondycji">
<img src="docs/img/podglad.png" width="200" alt="Podgląd komend przed zmianą">
<img src="docs/img/raport.png" width="200" alt="Raport przed i po">
<img src="docs/img/szczegoly.png" width="200" alt="Szczegóły pakietu">
</p>

Zrzuty pochodzą z testów na symulowanym telefonie, stąd jednakowe ikony. Kolory bierze z tapety.

> [!WARNING]
> Na prawdziwym GT 7T (RMX5085, ColorOS 17.0.0.110 EX) sprawdzono dotąd skan, profil Zalecany i raport.
> Skryptu ratunkowego i przywracania nikt tam jeszcze nie próbował. Zacznij od profilu Minimalnego i zapisz
> skrypt ratunkowy na komputerze.

## Co robi

- **Audyt**: RAM, wybudzenia, zadania w tle i energia każdego pakietu, wynik 0–100 i zdanie zwykłym językiem.
- **Zmiany**: zamrożenie, ograniczenie w tle albo odinstalowanie dla użytkownika 0. Domyślne jest zamrożenie.
- **Podgląd**: przed grupową zmianą widać każdy pakiet i dokładną komendę, a każdy można odznaczyć.
  Aplikacje, których używasz, są odznaczone z góry.
- **Sprawdzanie**: po każdej komendzie odczytuje stan. Jeśli producent zablokował zmianę, zobaczysz to
  zamiast fałszywego sukcesu.
- **Cofanie**: Punkt Zero sprzed pierwszej zmiany, kopia przed każdą sesją, „Cofnij” po pojedynczej akcji.
- **Raporty**: porównanie przed i po, eksport do `.md`, `.html` i `.json`.
- **Po OTA**: przebudowa kodu najważniejszych aplikacji (`speed-profile`).

## Instalacja na realme GT 7T (ColorOS 17)

1. Pobierz APK. Na GitHubie wejdź w **Actions**, otwórz ostatni udany build i pobierz `lekkos-apk`.
   Wybierz `app-release.apk`: jest dziesięć razy mniejszy od wersji debug.
2. Zainstaluj [Shizuku](https://shizuku.rikka.app/).
3. Włącz opcje programisty: Ustawienia › O urządzeniu › Wersja, siedem dotknięć numeru kompilacji.
4. W Opcjach programisty włącz **Debugowanie bezprzewodowe** oraz **Wyłącz monitorowanie uprawnień**.
   Bez drugiego przełącznika ColorOS odrzuca zamrażanie.
5. W Shizuku wybierz „Uruchom przez debugowanie bezprzewodowe”, sparuj telefon i uruchom usługę.
   Po restarcie telefonu trzeba ją uruchomić ponownie. Zamrożone pakiety zostają zamrożone.
6. Otwórz LekkOS, zezwól na dostęp do Shizuku i dotknij **Skanuj telefon**.

## Pierwsze użycie

1. W zakładce **Kopie** dotknij **Zrób kopię teraz**, potem **Skrypt ratunkowy**. Skopiuj oba pliki
   (`.sh` i `.bat`) na komputer. Włącz też Debugowanie USB, podłącz kabel i zezwól temu komputerowi:
   bez tej zgody skrypt nie zadziała.
2. W zakładce **Audyt** wybierz profil **Minimalny**, przejrzyj listę i zatwierdź.
3. Uruchom telefon ponownie. Sprawdź połączenia, SMS-y, aparat, odcisk palca i powiadomienia.
4. Dopiero potem próbuj profilu **Zalecany**.

## Gdy coś przestanie działać

- Telefon działa: **Kopie › Przywróć do Punktu Zero**.
- Telefon nie pokazuje pulpitu, ale widzi go komputer: podłącz USB i uruchom skrypt ratunkowy.
  Wymaga to włączonego wcześniej debugowania USB i zgody dla tego komputera.

Pojedynczy pakiet oddasz tak:

```bash
adb shell pm enable com.przyklad.pakiet
```

```bash
adb shell cmd package install-existing --user 0 com.przyklad.pakiet
```

Dopóki nie minie kilka dni bez problemów, zostaw włączone debugowanie USB.

## Czego nie da się usunąć

Pakiety krytyczne są zablokowane w kodzie, a import nowej bazy nie może tego zmienić. Listę i powody opisuje
[docs/ANALIZA_REPO.md](docs/ANALIZA_REPO.md). Własne wyjątki dodasz przyciskiem **Chroń**.

## Inne systemy

HyperOS i MIUI są rozpoznawane, ale tylko do odczytu: skan, kopie i przywracanie działają, zamrażanie nie, bo
nie ma jeszcze listy pakietów krytycznych. Na telefonie Xiaomi nikt tego jeszcze nie sprawdził. Jeśli masz taki
telefon, po skanie dotknij **Zbierz próbkę** i dołącz plik do zgłoszenia; najpierw zobaczysz całą jego treść.
Plan: [docs/PLATFORMY.md](docs/PLATFORMY.md). Każdy inny system też działa tylko do odczytu.

## Budowanie

Potrzebne: JDK 21 i Android SDK z platformą 37.

```bash
./gradlew testDebugUnitTest lint assembleDebug
```

`:core` zawiera całą logikę bez zależności od Androida, `:app` interfejs, Shizuku i bazę danych.

### Podpis wydania

Bez konfiguracji APK podpisuje klucz testowy z repozytorium (`app/debug.keystore`). Jest publiczny, więc
nadaje się do własnego użytku, a nie do rozdawania. Własny klucz podasz w sekretach GitHub Actions:
`LEKKOS_KEYSTORE_BASE64`, `LEKKOS_KEYSTORE_PASSWORD`, `LEKKOS_KEY_ALIAS`, `LEKKOS_KEY_PASSWORD`.
Zmiana klucza wymaga odinstalowania aplikacji, a wtedy znikają kopie. Najpierw je wyeksportuj.

## Licencja

Właściciel repozytorium nie wybrał jeszcze licencji. Czcionka Onest jest na licencji [OFL 1.1](docs/licencje/Onest-OFL.txt).
