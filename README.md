# LekkOS

[Polski](README.pl.md)

Audit your phone, freeze bloatware and limit background work on realme, OPPO and OnePlus. No root, everything
goes through [Shizuku](https://shizuku.rikka.app/). Written for the realme GT 7T on ColorOS 17.

The app has no `INTERNET` permission, and the build fails if any library adds it.

<p>
<img src="docs/img/audyt.png" width="200" alt="Audit with a health score">
<img src="docs/img/podglad.png" width="200" alt="Command preview before a change">
<img src="docs/img/raport.png" width="200" alt="Before and after report">
<img src="docs/img/szczegoly.png" width="200" alt="Package details">
</p>

The screenshots come from tests on a simulated phone, which is why the icons are all the same. Colours follow
your wallpaper. The app is available in Polish and English.

> [!WARNING]
> On a real GT 7T (RMX5085, ColorOS 17.0.0.110 EX) only the scan, the Recommended profile and the report have
> been tried so far. The rescue script and restore have not. Start with the Minimal profile and keep the rescue
> script on a computer.

## What it does

- **Audit**: RAM, wakeups, background jobs and energy per package, a 0–100 score and a plain explanation.
- **Changes**: freeze, limit in background, or uninstall for user 0. Freezing is the default.
- **Preview**: you see every package and the exact command before a group change, and can untick any of them.
  Apps you use start unticked.
- **Verification**: the state is read back after each command. If the manufacturer blocks a change, the app
  says so instead of reporting success.
- **Undo**: a Zero Point from before the first change, a backup before every session, and Undo after single actions.
- **Reports**: before and after comparison, exported as `.md`, `.html` or `.json`.
- **After an OTA**: recompiles the most used apps (`speed-profile`).

## Install on a realme GT 7T (ColorOS 17)

1. Get the APK. On GitHub open **Actions**, pick the latest green build and download `lekkos-apk`.
   Use `app-release.apk`; it is ten times smaller than the debug one.
2. Install [Shizuku](https://shizuku.rikka.app/).
3. Turn on developer options: Settings › About device › Version, tap the build number seven times.
4. In Developer options turn on **Wireless debugging** and **Disable permission monitoring**. Without the second
   switch ColorOS rejects freezing.
5. In Shizuku choose “Start via Wireless debugging”, pair the phone and start the service. You have to start it
   again after a reboot. Frozen packages stay frozen.
6. Open LekkOS, allow Shizuku access and tap **Scan phone**.

## First run

1. In **Backups** make a backup, then open the rescue script. Copy both files (`.sh` and `.bat`) to a computer.
   Also turn on USB debugging, plug in the cable and authorise that computer; the script can't work without it.
2. In **Audit** pick the **Minimal** profile, read the list and confirm.
3. Reboot. Check calls, SMS, camera, fingerprint and notifications.
4. Only then try **Recommended**.

## If something breaks

- The phone still works: restore the Zero Point in **Backups**.
- No home screen, but the computer sees the phone: connect USB and run the rescue script. USB debugging must
  already be on and this computer authorised.

To bring back a single package:

```bash
adb shell pm enable com.example.package
```

```bash
adb shell cmd package install-existing --user 0 com.example.package
```

Keep USB debugging on until a few days pass without trouble.

## What can't be removed

Critical packages are locked in code and an imported database can't change that. The list and reasons are in
[docs/ANALIZA_REPO.md](docs/ANALIZA_REPO.md) (Polish). Add your own exceptions with **Protect**.

## Other systems

HyperOS and MIUI are recognised, but read-only. The scan rates packages against a 345-entry database, backups and
restoring work, and freezing stays off until someone has tested the list on a Xiaomi phone. If you have one, tap
**Collect a sample** after a scan and attach the file to an issue; you see all of it first.
Roadmap: [docs/PLATFORMY.md](docs/PLATFORMY.md) (Polish). Any other system is read-only too.

## Build

You need JDK 21 and the Android SDK with platform 37.

```bash
./gradlew testDebugUnitTest lint assembleDebug
```

`:core` holds all the logic with no Android dependency; `:app` holds the UI, Shizuku and the database.

### Release signing

By default the APK is signed with the test key in the repository (`app/debug.keystore`). That key is public, so
it is fine for your own phone and not for distribution. To use your own, set these GitHub Actions secrets:
`LEKKOS_KEYSTORE_BASE64`, `LEKKOS_KEYSTORE_PASSWORD`, `LEKKOS_KEY_ALIAS`, `LEKKOS_KEY_PASSWORD`.
Changing the key means uninstalling the app, which deletes its backups, so export them first.

## Licence

The repository owner has not chosen a licence yet. The Onest font is under [OFL 1.1](docs/licencje/Onest-OFL.txt).
