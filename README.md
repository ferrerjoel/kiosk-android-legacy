# Kiosk Panel for Android 4.4.2 (API 19)

A minimal, dependency-free Android kiosk app for old tablets. It turns an Android 4.4.2 device into an always-on wall panel that shows a local web page, survives reboots and network loss, follows a daily screen schedule, and can be controlled over HTTP from the LAN.

**Supported runtime: Android 4.4.2 (API 19) through Android 8.x (API 27) only ("Android ≤ 8").** Android 9+ (API 28+) is explicitly not supported because the foreground service requires `FOREGROUND_SERVICE`, which is not in the fixed six-permission list. The APK is also signed with v1 only and cannot be installed on Android 11+.

The project is built with Gradle 7.5, Android Gradle Plugin 7.4.2 and JDK 11. It does not need Android Studio, Kotlin, AndroidX, Jetpack, Google Play Services or any third-party library. Licensed under the [MIT License](LICENSE).

## What the app does

- Single full-screen `MainActivity` with one `WebView` on a black `FrameLayout`.
- Android 4.4 immersive mode applied on create, on window focus and every 2 seconds.
- `FLAG_KEEP_SCREEN_ON` plus a `SCREEN_BRIGHT_WAKE_LOCK` while the kiosk is active.
- Back, menu, search and app-switch key events are consumed; volume keys pass through.
- Configurable orientation with seven modes (fixed horizontal, reverse horizontal, sensor horizontal, fixed vertical, reverse vertical, sensor vertical, and full device sensor), landscape fixed at 90° by default; fixed in the manifest and reapplied with `setRequestedOrientation`.
- Boot receiver with a configurable network wait (20 seconds by default) before launching the kiosk.
- Optional HOME/launcher mode, disabled by default.
- Foreground `START_STICKY` service that keeps the kiosk alive, retries failed pages, handles task removal and schedules a power-aware exact watchdog: `RTC_WAKEUP` every 60 seconds while the screen is active, and non-wakeup `RTC` every 5 minutes while `screenOff` is active.
- Local offline error page in `assets/error.html` with live clock, date and error code.
- Exponential retry backoff: 5, 15, 30, 60, 120 and 300 seconds (capped at 300 seconds), reset after a successful load.
- Optional periodic reload and optional daily reload at midnight.
- Daily screen-off/screen-on schedule (23:30 and 07:00 by default) using exact alarms. Screen-off uses `DevicePolicyManager.lockNow()` when Kiosco is active as a device administrator (real display off); without that admin it falls back to a black screen with the display still on.
- PIN-protected settings opened with four taps in the top-right corner in less than 2 seconds. The initial PIN is `1234` and must be changed before the first settings save.
- PIN-protected **Salir del kiosco** button in settings for personal use: stops the foreground service, cancels all alarms, disables HOME mode if it was active, pauses kiosk auto-start/relaunch and returns to the Android launcher. Kiosco resumes only when opened again from the launcher.
- Plain HTTP control server on port 8080 (configurable, `0` disables it) with token or same-subnet authentication.

## Requirements

- JDK 11
- Android SDK Platform 33 and Build-Tools 33.0.2
- No Android Studio required; the Gradle wrapper is included

`compileSdk` is 33, `minSdk` is 19, `targetSdk` is 30 and Build-Tools are pinned to 33.0.2. Java source/target compatibility is 1.8.

Because `targetSdk` 30 is intentionally kept for API 19 requirements, current Android lint flags `ExpiredTargetSdkVersion` as a release-blocking check. `app/build.gradle` disables only that Play Store policy check (`lint { disable 'ExpiredTargetSdkVersion' }`); the rest of release lint runs and passes.

## Release description

Use this text on the release page / artifact description:

> Kiosk Panel for Android 4.4.2 (API 19).
>
> - **Supported runtime: Android 4.4.2 through Android 8.x (API 19–27) only.** Android 9+ is not supported because `FOREGROUND_SERVICE` is intentionally not declared; Android ≤ 8 is the real limit.
> - **Signed with JAR/v1 only.** Installing this APK on Android 11 or newer fails because `targetSdk` 30 requires v2+ signatures there. Use it on Android 4.4.2 (and at most Android 8.x).
> - Real screen-off requires activating Kiosco once as a device administrator in Settings (`DevicePolicyManager.lockNow()`). Without the administrator, screen-off falls back to a black screen with the display still on.
> - The watchdog uses `RTC_WAKEUP` every 60 seconds while the screen is active and non-wakeup `RTC` every 5 minutes while `screenOff` is active, so it does not wake the CPU every minute overnight.

The GitHub Actions workflow writes the same warnings to the job summary; `.github/workflows/android.yml` publishes the APK as the `kiosk-release-apk` artifact.

## Project layout

```text
.
├── .github/workflows/android.yml
├── .gitignore
├── LICENSE
├── README.md
├── build.gradle
├── settings.gradle
├── gradle.properties
├── gradlew
├── gradlew.bat
├── gradle/wrapper/
│   ├── gradle-wrapper.jar
│   └── gradle-wrapper.properties
└── app/
    ├── build.gradle
    └── src/main/
        ├── AndroidManifest.xml
        ├── assets/error.html
        ├── java/com/kiosk/panel/
        │   ├── BootReceiver.java
        │   ├── KioskAlarms.java
        │   ├── KioskConfig.java
        │   ├── KioskDeviceAdminReceiver.java
        │   ├── KioskHttpServer.java
        │   ├── KioskIntents.java
        │   ├── KioskRuntime.java
        │   ├── KioskScreen.java
        │   ├── KioskService.java
        │   ├── MainActivity.java
        │   ├── ScheduleReceiver.java
        │   ├── SettingsActivity.java
        │   └── WatchdogReceiver.java
        └── res/
            ├── drawable-mdpi/ic_launcher.png
            ├── drawable-hdpi/ic_launcher.png
            ├── drawable-xhdpi/ic_launcher.png
            ├── drawable-xxhdpi/ic_launcher.png
            ├── layout/activity_main.xml
            ├── layout/activity_settings.xml
            ├── values/
            │   ├── strings.xml
            │   └── styles.xml
            └── xml/device_admin.xml
```

## Build and sign

### 1. Create a release keystore

Run this once and keep the keystore outside version control. The default signing configuration expects `release.jks` in the project root, alias `kiosk`, and the passwords in environment variables.

```bash
keytool -genkeypair -keystore release.jks -alias kiosk -keyalg RSA -keysize 2048 -validity 10000 -storepass CHANGE_ME -keypass CHANGE_ME -dname "CN=Kiosk, OU=Panel, O=Kiosk, L=Local, ST=Local, C=ES"
```

`*.jks`, `*.keystore` and `*.b64` are ignored by Git.

### 2. Pass the signing values

`app/build.gradle` reads:

- `KEYSTORE_FILE` (optional, default `release.jks` in the project root)
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS` (default `kiosk`)
- `KEY_PASSWORD`

Linux/macOS:

```bash
export KEYSTORE_FILE="$PWD/release.jks"
export KEYSTORE_PASSWORD="CHANGE_ME"
export KEY_ALIAS="kiosk"
export KEY_PASSWORD="CHANGE_ME"
./gradlew assembleRelease
```

Windows PowerShell:

```powershell
$env:KEYSTORE_FILE = "$PWD\release.jks"
$env:KEYSTORE_PASSWORD = "CHANGE_ME"
$env:KEY_ALIAS = "kiosk"
$env:KEY_PASSWORD = "CHANGE_ME"
.\gradlew.bat assembleRelease
```

The output APK is `app/build/outputs/apk/release/app-release.apk`.

The release signing configuration explicitly enables v1 (JAR) signing and disables v2/v3 signing:

```groovy
v1SigningEnabled true
v2SigningEnabled false
```

To verify the APK against Android 4.4 through Android 10:

```bash
apksigner verify --verbose --min-sdk-version 19 --max-sdk-version 29 app/build/outputs/apk/release/app-release.apk
jarsigner -verify app/build/outputs/apk/release/app-release.apk
```

`apksigner` without the SDK range shows a "requires a minimum of signature scheme v2" error because `targetSdk` is 30 and the APK is intentionally v1-only. This is expected; Android 4.4.2 uses the verified v1 signature. **Release warning:** installing this v1-only APK on Android 11 or newer fails. See "Release description" above.

### 3. GitHub Actions secrets

The workflow `.github/workflows/android.yml` runs `./gradlew assembleRelease`, signs with repository secrets and uploads the APK as an artifact. Add these repository secrets:

- `KEYSTORE_BASE64`: base64 text of `release.jks`
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS` (for example `kiosk`)
- `KEY_PASSWORD`

Convert the keystore to base64:

Linux:

```bash
base64 -w0 release.jks > release.jks.b64
```

macOS:

```bash
base64 -i release.jks -o release.jks.b64
```

Windows PowerShell:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks")) | Set-Content -NoNewline release.jks.b64
```

Copy the contents of `release.jks.b64` into the `KEYSTORE_BASE64` secret. Do not commit the keystore or the `.b64` file.

## Install and update

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

`adb install -r` updates the APK and keeps app data (URL, PIN, token and all other settings). For a clean installation, uninstall first or clear app data.

## First start and settings

On first start there is no URL configured, so the app opens `SettingsActivity` directly. Two things are required before the first save succeeds:

1. Enter a page URL beginning with `http://` or `https://`.
2. Change the initial PIN `1234`. Type `1234` as **PIN actual**, then choose a new 4–12 digit PIN in **PIN nuevo** and **Repetir PIN nuevo**. The new PIN cannot be `1234`; saving with the default PIN still active or with `1234` as the new PIN is rejected.
3. Optionally activate Kiosco as a device administrator for real screen-off (see below). Without it, the app still works but screen-off is only a black screen with the display on.

The forced PIN change is enforced in `SettingsActivity.validateAndSave()` on every first-run button (**Guardar**, **Recargar página**, **Probar página**). The PIN is stored in `SharedPreferences` as a SHA-256 hash with a random 16-byte salt. Plain-text PINs are never stored.

After setup, settings are protected:

1. Tap the top-right corner of the kiosk four times, each within a 2-second window. The corner touch area is 100 dp.
2. Enter the PIN configured during setup.

Settings fields:

- **URL de la página**: target page; only `http://` and `https://` are accepted.
- **Recarga periódica (segundos, 0 = desactivada)**: periodic reload interval; `0` disables it. Range 0 to 86400.
- **Recargar también a medianoche**: enables the optional daily reload at local midnight.
- **Brillo**: window brightness from 0 to 255.
- **Apagado (HH:mm)** / **Encendido (HH:mm)**: daily schedule times. The two times must be different.
- **Orientación**: seven radio options:
  - **Horizontal normal (90°)** -> stored as `landscape` -> `SCREEN_ORIENTATION_LANDSCAPE` (default; forced fixed angle, never rotates 180°).
  - **Horizontal invertida (270°)** -> `landscape_reverse` -> `SCREEN_ORIENTATION_REVERSE_LANDSCAPE` (forced reverse horizontal).
  - **Horizontal con sensor (90°/270°)** -> `landscape_sensor` -> `SCREEN_ORIENTATION_SENSOR_LANDSCAPE` (locked to horizontal, flips between both landscape sides using the accelerometer).
  - **Vertical normal (0°)** -> `portrait` -> `SCREEN_ORIENTATION_PORTRAIT`.
  - **Vertical invertida (180°)** -> `portrait_reverse` -> `SCREEN_ORIENTATION_REVERSE_PORTRAIT`.
  - **Vertical con sensor (0°/180°)** -> `portrait_sensor` -> `SCREEN_ORIENTATION_SENSOR_PORTRAIT` (locked to vertical, flips using the accelerometer).
  - **Sensor** -> `sensor` -> `SCREEN_ORIENTATION_FULL_SENSOR` (no axis lock; follows the device sensor across all four orientations).
- **Retardo de arranque (segundos)**: boot wait before launching, default 20, range 0 to 300.
- **Usar como launcher del sistema (HOME)**: enables or disables the HOME activity alias.
- **Activar servidor HTTP**, **Puerto**, **Token**: HTTP control server settings. Port range 1 to 65535; an empty token means "same subnet only".
- **Apagado real (administrador de dispositivo)**: shows whether Kiosco is an active device administrator and offers **Activar administrador de dispositivo**, which launches `DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN` once. When active, screen-off uses `lockNow()` and actually turns the display off.
- **Cambiar PIN**: current PIN, new PIN and confirmation. New PIN must have 4 to 12 digits and cannot be `1234`. When the PIN is not being changed, leave all three PIN fields empty. While the initial `1234` PIN is still active, the PIN section is marked as mandatory and empty PIN fields are rejected.

Buttons:

- **Guardar**: validates, saves, applies the configuration and returns to the kiosk.
- **Recargar página**: saves, reloads the current page and returns to the kiosk.
- **Probar página**: saves, loads the configured URL immediately and returns to the kiosk.
- **Salir del kiosco**: asks for confirmation and exits to normal tablet use. It sets `kiosk_paused`, cancels the watchdog, daily and boot alarms, stops `KioskService` (which stops the HTTP server and removes the foreground notification), disables the HOME alias if HOME mode was active, launches the Android launcher chooser and finishes the kiosk task. While paused, `BootReceiver`, `ScheduleReceiver`, `WatchdogReceiver`, `KioskService.start()` and the service watcher do not relaunch anything, including after a reboot. Opening Kiosco again from the launcher clears `kiosk_paused`, starts the service and reschedules the alarms. An active device administrator is not removed by this action; deactivate it separately in Android Settings if desired.

Opening settings pauses the kiosk timers (periodic reload and midnight reload; the immersive runnable continues while the activity exists), and saving with reload disabled or the midnight checkbox off cancels the corresponding timers. The system Back button works normally only in settings. **Security note — intentional watchdog exception:** while the system device-administrator activation screen (`DeviceAdminAdd`, owned by Settings) is open on top of settings, the service watchdog treats it as a temporary external settings flow so it does not relaunch the kiosk over it. During that 120-second grace window `KioskRuntime.isKioskVisible()` returns true for both the 5-second service watcher and `WatchdogReceiver`: with the admin dialog open, the watchdog does not enforce the kiosk. If the user leaves `DeviceAdminAdd` to another app, relaunch can be delayed up to 120 seconds (or until settings resumes/destroys, which ends the window). This exception exists only to allow the one-time device-admin activation.

### Device administrator activation

Kiosco declares `<receiver android:name=".KioskDeviceAdminReceiver" android:permission="android.permission.BIND_DEVICE_ADMIN">` with `@xml/device_admin` requesting only `<force-lock />`. `BIND_DEVICE_ADMIN` is a receiver permission, not a `<uses-permission>`, so the app still declares exactly six `uses-permission` entries.

The user activates Kiosco once from Settings using `ACTION_ADD_DEVICE_ADMIN` (or from system Settings > Security > Device administrators). The status line and button update when returning from the system activation screen. Without activation, the same settings section reports that the simulated black-screen fallback will be used.

### HOME / launcher mode

The `HomeAlias` activity alias is disabled in the manifest and in the fresh install. Enabling the checkbox enables that alias with `PackageManager.setComponentEnabledSetting`. Afterward, pressing Home lets Android choose or remember Kiosk as the home app. Disabling the checkbox disables the alias again. **Salir del kiosco** also disables HOME mode when exiting so the tablet falls back to its normal launcher. This mode does not use `sharedUserId` or system privileges.

### Forgot the PIN

`adb install -r` does **not** clear app data and does not reset the PIN. If Kiosco is an active device administrator, Android 4.4 blocks uninstalling it until the administrator is deactivated:

1. If Kiosco is an active administrator, deactivate it in **Settings > Security > Device administrators** and confirm **Deactivate**.
2. Then recover on the device with **Settings > Apps > Kiosco > Clear data** (or **Uninstall**), or with adb:
   - `adb shell pm clear com.kiosk.panel`
   - `adb uninstall com.kiosk.panel` followed by reinstalling the APK

This resets all settings, including the URL, schedule, token, administrator state and PIN. The initial PIN returns to `1234` and the app opens settings on the next start, where the forced PIN change applies again before saving. There is no backdoor or PIN recovery endpoint by design.

## HTTP control server

The server is a plain `ServerSocket` bound to `0.0.0.0` on the configured port, in its own thread. It is enabled by default on port 8080. If the server is disabled in settings, or the effective port is 0, it is not started. Changing server settings restarts the listener.

- Only `GET` is accepted. Other methods return `405` with `Allow: GET`.
- Request headers are limited to 8 KB. Larger or malformed requests return `400`.
- `soTimeout` is 5 seconds for both accept and client reads.
- Responses use `Content-Type: text/plain; charset=utf-8`.
- Only the fixed endpoints below exist. No filesystem path is ever served.

### Authentication

- If a token is configured, every request must include it in `X-Kiosk-Token: <token>` or as `?token=<token>`. A missing or wrong token returns `403`.
- If no token is configured, only clients on the same IPv4 subnet as one of the tablet's active network interfaces are accepted. Loopback (`127.0.0.1`, for example through `adb forward`) is also accepted.
- Every `403` is logged to logcat with the attempted IP and path: `W/KioskHttp: 403 from <ip> for <path>`.

### Endpoints

| Endpoint | Response | Action |
| --- | --- | --- |
| `/ping` | `pong` | Health check |
| `/status` | JSON | `url`, `brightness`, `screenOn`, `uptime`, `versionName`, `ip`, `ssid`, `screenOff`, `deviceAdmin` |
| `/reload` | `ok` | Reloads the current page; if the error page is showing, retries the configured URL |
| `/url?u=<urlencoded>` | `ok` or `400` | Validates `http/https`, persists the URL and loads it |
| `/brightness?v=<0-255>` | `ok` or `400` | Persists brightness and applies it |
| `/screen/off` | `ok` | With device admin active: `lockNow()` real display off; without admin: black-screen fallback |
| `/screen/on` | `ok` | Sets `FLAG_TURN_SCREEN_ON \| FLAG_DISMISS_KEYGUARD`, wakes with a full wake lock, disables keyguard as far as API 19 permits, restores brightness and shows the kiosk |
| `/settings` | JSON | Current configuration without PIN, PIN hash or salt |

Unknown paths return `404`. Missing or invalid query values return `400`. Successful bodies are exactly `pong`, `ok` or the JSON document.

`/status` field notes:

- `screenOn` is the **real display state** read from `PowerManager.isScreenOn()`, not the app's logical state. Verify it independently with `adb shell dumpsys power` (`Display Power State: mScreenOn=true/false`).
- `screenOff` is the logical kiosk state persisted by `/screen/off`, `/screen/on` or the schedule.
- `deviceAdmin` reports whether `KioskDeviceAdminReceiver` is an active device administrator. `deviceAdmin:true` + `screenOff:true` means `lockNow()` was used and the display should really be off. `deviceAdmin:false` + `screenOff:true` + `screenOn:true` means the fallback black screen is active while the display is still ON.
- `uptime` is device uptime in seconds (`SystemClock.elapsedRealtime() / 1000`).
- `ip` is the Wi-Fi IPv4 address when available, otherwise the first non-loopback IPv4 interface address.
- `ssid` comes from `WifiManager`; on API 19 it requires only `ACCESS_WIFI_STATE`. Newer Android versions can return an empty or unknown SSID because of their location-permission restrictions.

Note: once `lockNow()` puts the tablet into real sleep, HTTP reachability depends on the Wi-Fi sleep policy. On the API 19 emulator the network is suspended while asleep, so `/screen/on` over HTTP cannot be used while truly off; the scheduled on alarm wakes the device independently of the network. If manual wake over LAN is required, set the tablet's Wi-Fi sleep policy to stay on during sleep and confirm it on the physical device.

`/settings` returns `url`, `refreshSeconds`, `dailyRefresh`, `brightness`, `offTime`, `onTime`, `orientation`, `bootDelaySeconds`, `homeMode`, `serverEnabled`, `port` and `token`. `port` is the effective port, so it is `0` when the server is disabled.

Examples:

```bash
curl "http://192.168.1.50:8080/ping"
curl -H "X-Kiosk-Token: my-secret" "http://192.168.1.50:8080/status"
curl -H "X-Kiosk-Token: my-secret" "http://192.168.1.50:8080/url?u=http%3A%2F%2F192.168.1.10%3A8000%2F"
curl -H "X-Kiosk-Token: my-secret" "http://192.168.1.50:8080/brightness?v=180"
curl -H "X-Kiosk-Token: my-secret" "http://192.168.1.50:8080/screen/off"
curl "http://192.168.1.50:8080/ping?token=my-secret"
```

If the app is not running when `/reload`, `/url` or `/brightness` is received, the server can only be running inside the foreground service, so the service posts a kiosk launch when appropriate. `/screen/off` and `/screen/on` persist the state first and then act on the main thread.

## Screen schedule, real screen-off and fallback

Defaults are screen off at `23:30` and screen on at `07:00`, local time. Both daily alarms are scheduled with `AlarmManager.setExact(AlarmManager.RTC_WAKEUP, ...)`:

- Scheduled in `BootReceiver` on `BOOT_COMPLETED`
- Rescheduled every time settings are saved
- Rescheduled when the service is created
- Rescheduled by `ScheduleReceiver` after each alarm fires

The off window handles overnight spans and same-day spans. Times must differ; equal times are rejected by settings validation and disable scheduling if they ever exist in preferences.

### Real screen-off with device administrator (`lockNow`)

On API 19 an ordinary app cannot call `PowerManager.goToSleep` (`DEVICE_POWER` is tied to the system UID), but a device administrator can lock and turn off the display with `DevicePolicyManager.lockNow()`. No root and no `DEVICE_POWER` are needed. The user must activate Kiosco once as a device administrator via `ACTION_ADD_DEVICE_ADMIN` (the button in Settings).

The manifest receiver is:

```xml
<receiver
    android:name=".KioskDeviceAdminReceiver"
    android:permission="android.permission.BIND_DEVICE_ADMIN">
    <meta-data
        android:name="android.app.device_admin"
        android:resource="@xml/device_admin" />
    <intent-filter>
        <action android:name="android.app.action.DEVICE_ADMIN_ENABLED" />
    </intent-filter>
</receiver>
```

`res/xml/device_admin.xml` requests only `<force-lock />`. `BIND_DEVICE_ADMIN` is a receiver permission, not a `<uses-permission>`, so the app still declares exactly six permissions.

When screen-off is requested (schedule alarm or `/screen/off`) and Kiosco is an active administrator:

1. Persist `screenOff = true`.
2. Cancel periodic and midnight reload timers.
3. Dismiss any PIN dialog.
4. Release the `SCREEN_BRIGHT_WAKE_LOCK`.
5. Clear `FLAG_KEEP_SCREEN_ON`, `FLAG_TURN_SCREEN_ON` and `FLAG_DISMISS_KEYGUARD`.
6. Set `WindowManager.LayoutParams.screenBrightness = 0.0f` and add the opaque black view.
7. Call `KioskScreen.lockNowIfAdmin()` -> `DevicePolicyManager.lockNow()`.

The display is then genuinely off, not merely showing black. This is checked with `adb shell dumpsys power`:

```text
Display Power State:
  mScreenOn=false
mWakefulness=Asleep
mScreenOn=false
```

In that state `/status.screenOn` (from `PowerManager.isScreenOn()`) is `false`, `/status.screenOff` is `true`, and `/status.deviceAdmin` is `true`.

### Fallback when no administrator is active

If Kiosco is not an active device administrator, `lockNowIfAdmin()` returns `false` and the same path falls back to a **black-screen fallback** ("pantalla en negro", not a real power-off):

1. Cancel periodic and midnight reload timers.
2. Release the `SCREEN_BRIGHT_WAKE_LOCK`.
3. Clear `FLAG_KEEP_SCREEN_ON`, `FLAG_TURN_SCREEN_ON` and `FLAG_DISMISS_KEYGUARD`.
4. Set `screenBrightness = 0.0f`.
5. Add the opaque black view on top of the `WebView`.

The kiosk looks black but the display may still be ON until the system's normal screen timeout. In this state `dumpsys power` shows `Display Power State: mScreenOn=true`, and `/status` reports `screenOn:true`, `screenOff:true`, `deviceAdmin:false`. An IPS panel at `1/255` consumes little power but not zero; only `lockNow()` actually turns the panel off.

### Screen-on

The daily on alarm is confirmed in `KioskAlarms.scheduleDaily()` as `AlarmManager.setExact(AlarmManager.RTC_WAKEUP, ...)` (not `RTC`). For a scheduled on alarm or `/screen/on`:

1. Persist `screenOff = false`.
2. In the broadcast/wake path (`KioskScreen.requestOn()` or `BootReceiver`) acquire `FULL_WAKE_LOCK | ACQUIRE_CAUSES_WAKEUP | ON_AFTER_RELEASE` with a 10-second timeout (`acquire(10000L)`) **before** calling `startActivity`.
3. Call the deprecated but functional API 19 `KeyguardManager.KeyguardLock.disableKeyguard()`.
4. Launch or reuse `MainActivity` with the screen-on extra (`FLAG_ACTIVITY_NEW_TASK`).
5. Explicitly release that wake lock after the launch call (`KioskScreen.releaseWake()`); the 10-second timeout remains as a safety net, and `ON_AFTER_RELEASE` keeps the screen on briefly after release.
6. In `MainActivity` add `FLAG_TURN_SCREEN_ON | FLAG_DISMISS_KEYGUARD` together with `FLAG_KEEP_SCREEN_ON` to the window.
7. Remove the black view, restore window brightness and acquire `SCREEN_BRIGHT_WAKE_LOCK`.

Because `lockNow()` turns the screen off and re-engages the keyguard, the scheduled on alarm is the primary wake path: `AlarmManager.setExact(RTC_WAKEUP, ...)` wakes the CPU, the full wake lock acquired before `startActivity` turns the screen on, and `FLAG_TURN_SCREEN_ON | FLAG_DISMISS_KEYGUARD` plus `KeyguardLock.disableKeyguard()` dismiss an insecure keyguard and show the kiosk.

Because brightness `0.0f` is the platform's "off" override, the configured brightness range 0 to 255 maps 0 to `1/255` while the kiosk is logically on. Use `/screen/off` or the schedule for a black screen or real screen-off.

The four-tap settings gesture is ignored while `screenOff` is active.

### Keyguard requirement: insecure lock screen only

`lockNow()` engages the keyguard. With a secure lock screen (PIN, pattern or password), `lockNow()` followed by the scheduled wake leaves the device on the lock screen and the kiosk is **not visible**. On API 19, `KeyguardLock.disableKeyguard()`, `FLAG_TURN_SCREEN_ON` and `FLAG_DISMISS_KEYGUARD` can wake the display and dismiss an insecure keyguard only; they cannot bypass a secure keyguard.

`FLAG_SHOW_WHEN_LOCKED` is intentionally **not** used: on API 19 it does not bypass security either, so it would not make the kiosk usable behind a PIN/pattern/password. The kiosk requires an insecure lock screen: **Screen lock = None or Swipe** in Android Settings. If a secure lock is configured, scheduled wake stops at the lock screen.

### Watchdog and off-window protection

The watchdog is power-aware and uses two modes in `KioskAlarms.scheduleWatchdog()`:

- **Screen active**: `AlarmManager.setExact(AlarmManager.RTC_WAKEUP, now + 60 s, ...)`. This is the 60-second watchdog used for prompt recovery while the panel is on.
- **Screen off** (`screenOff` active, inside the off window, or the display is not on): `AlarmManager.setExact(AlarmManager.RTC, now + 5 min, ...)`. `RTC` is a **non-wakeup** alarm, so it does not wake the CPU during the night; the interval is also relaxed from 60 seconds to 5 minutes for any moment when the device is awake during that period.

The watchdog alarm is rescheduled from `WatchdogReceiver`, `KioskService.onCreate()`, `KioskService` on `ACTION_CONFIG_CHANGED`, `KioskScreen.requestOff()` / `requestOn()`, and `MainActivity.onResume()`, so switching between off and on immediately replaces the wakeup alarm with the non-wakeup mode or vice versa.

- Both the watchdog receiver and the service's 5-second watcher check `screenOff` and the current off window **before** relaunching the kiosk.
- During the off window, `WatchdogReceiver` still reschedules itself (non-wakeup `RTC`, 5 minutes) and exits without launching the activity, acquiring a wake lock or turning the screen on.
- `KioskService.onTaskRemoved` and the service watcher also skip relaunching during the off window.
- Turning the screen on manually while inside the scheduled off window shows the page, but automatic relaunch stays suspended until the on alarm clears the window.
- The off-window protection does not rely on the watchdog: the daily on alarm is still `RTC_WAKEUP` and wakes the device at the configured on time independently of the watchdog mode.
- `adb shell dumpsys alarm` shows the difference: while active, the kiosk watchdog appears as `RTC_WAKEUP` around 60 seconds ahead; after `/screen/off`, it appears as `RTC` (type 1, no wakeup) around 5 minutes ahead.

## Boot, service and recovery

`BootReceiver` receives `BOOT_COMPLETED` and:

1. Reapplies HOME mode if enabled.
2. Schedules the daily off/on alarms.
3. Schedules a one-shot `setExact` boot-launch alarm after the configured delay (default 20 seconds, range 0 to 300).
4. On that alarm, starts `KioskService` and launches `MainActivity` with `FLAG_ACTIVITY_NEW_TASK`, applying screen-off state if the current time is inside the off window. If the screen should be on, it acquires `FULL_WAKE_LOCK | ACQUIRE_CAUSES_WAKEUP` with a 10-second timeout before launching, disables the insecure keyguard, launches with `FLAG_TURN_SCREEN_ON | FLAG_DISMISS_KEYGUARD`, and releases the wake lock right after the launch call.

Using an exact alarm instead of a `Handler.postDelayed` keeps the boot delay reliable even if the boot receiver's process is reclaimed after `onReceive` returns.

`KioskService`:

- Is a foreground service with an ongoing notification and returns `START_STICKY`.
- Checks every 5 seconds whether the kiosk or settings is visible; if neither is visible, it launches `MainActivity`.
- Owns the offline retry backoff timer. `MainActivity` reports page loading, error and success; the service schedules `ACTION_RETRY` after 5, 15, 30, 60, 120 or 300 seconds and resets the sequence on success.
- Restarts the HTTP server when configuration changes.
- Relaunches the activity from `onTaskRemoved` after a short delay, unless the screen should be off.
- Schedules the power-aware exact watchdog: `RTC_WAKEUP` every 60 seconds while active, non-wakeup `RTC` every 5 minutes while `screenOff`/off-window/display-off.

### Error page and retries

- `WebViewClient.shouldOverrideUrlLoading(WebView, String)` blocks every scheme except `http` and `https`.
- `onReceivedError(WebView, int, String, String)` is the API 19 callback. `onReceivedHttpError` (API 23) is not used.
- Only main-frame failures are handled; failing subresources do not replace a working page. URL comparison ignores case of scheme/host and trailing slashes, and also considers the last started URL and the WebView's current/original URL.
- The local error page is read from `assets/error.html` and loaded with `loadDataWithBaseURL("file:///android_asset/", html, "text/html", "UTF-8", null)`. It shows a live clock and Spanish date updating every second, the numeric WebView error code with its symbolic name, the WebView description and the failed URL.
- Retry delays are 5, 15, 30, 60, 120, then 300 seconds repeatedly. Loading the page successfully resets the backoff to 5 seconds on the next failure.
- Manual `/reload` while the error page is showing retries immediately and cancels any pending service retry. Periodic and midnight reloads are suspended while the error page is visible so they do not fight the retry loop.
- If the WebView renderer dies and takes the app process with it, recovery relies on `START_STICKY`, the 60-second exact watchdog alarm and, on the next start, loading the persisted URL again. `onRenderProcessGone` is API 26 and is not used. On the API 19 emulator, a raw `kill -9` of the app process did not produce an immediate `START_STICKY` restart; the exact watchdog restarted the service and relaunched the kiosk on its next firing. A normal crash or low-memory kill handled by the framework can restart through `START_STICKY` sooner, but the watchdog bounds recovery to 60 seconds.

## API 19 limitations and non-obvious constraints

- **WebView engine**: an un-updated Android 4.4.2 device ships Chromium 30 with its old CSS/JS surface, TLS stack and security fixes. The app enables JavaScript and DOM storage and disables zoom, but it cannot modernize the engine. Modern sites may not render or may require TLS versions the old WebView lacks.
- **No Lock Task Mode or screen pinning**: those APIs arrive in Android 5.0 (API 21). On API 19 the app uses immersive sticky flags, key-event consumption, `excludeFromRecents`, an optional HOME alias and watchdog relaunches instead.
- **Home key**: an activity cannot intercept the system Home key on API 19. Without HOME mode, pressing Home leaves the kiosk until the 5-second service watcher or the watchdog relaunches it. Enabling HOME mode and selecting Kiosk as the default launcher is the strongest available option.
- **Recents**: the `APP_SWITCH` key is consumed by the activity, but on the tested API 19 emulator the system's PhoneWindowManager opens `RecentsActivity` before the app receives that key. `MainActivity.onWindowFocusChanged(false)` detects the focus loss while resumed and relaunches the kiosk after 400 ms. This is a recovery, not a system-level block; long-press Home is also system-controlled. `excludeFromRecents="true"` keeps the kiosk task out of the recents list.
- **Immersive mode**: the first use of immersive sticky mode on Android 4.4 shows the system "Swipe down from the top to exit full screen" confirmation once. After that, transient system bars can still appear briefly when swiped from an edge; the 2-second runnable re-hides them.
- **Orientation modes**: fixed modes (`landscape`, `landscape_reverse`, `portrait`, `portrait_reverse`) force one exact angle and never flip on 180° rotation. Axis-sensor modes (`landscape_sensor`, `portrait_sensor`) force the axis and need a working accelerometer; on a perfectly flat mount the sensor may not distinguish the two directions. `Sensor` maps to `fullSensor` and allows Android to pick any of the four orientations. Degree labels follow the standard Android rotation convention; on a tablet whose natural orientation is landscape, the nominal 0°/90° labels can appear swapped physically.
- **Real screen-off requires device administrator**: `DevicePolicyManager.lockNow()` with a `DeviceAdminReceiver` requesting `<force-lock />` turns the display off on API 19 without root or `DEVICE_POWER`. The user must activate Kiosco once as a device administrator (`ACTION_ADD_DEVICE_ADMIN`; button in Settings). Without that activation, screen-off falls back to a black screen with the display still ON, which saves little but not zero power. `BIND_DEVICE_ADMIN` is declared on the receiver, not as a `uses-permission`.
- **Keyguard — insecure lock screen required**: with a PIN, pattern or password lock screen, `lockNow()` + wake leaves the device on the lock screen and the kiosk is not visible. `KeyguardLock.disableKeyguard()` (deprecated but functional on API 19), `FLAG_TURN_SCREEN_ON` and `FLAG_DISMISS_KEYGUARD` only work for None/Swipe. `FLAG_SHOW_WHEN_LOCKED` is deliberately not used because on API 19 it does not bypass security. Configure **Screen lock = None or Swipe**.
- **Watchdog exception / 120-second security window**: while the system `DeviceAdminAdd` dialog is open, `KioskRuntime.isKioskVisible()` returns true for up to 120 seconds, so neither the 5-second service watcher nor `WatchdogReceiver` enforces the kiosk during that dialog. This is an intentional exception for device-admin activation; there is no other watchdog grace window.
- **Watchdog power behavior**: active mode uses `RTC_WAKEUP` every 60 seconds; screen-off mode uses non-wakeup `RTC` every 5 minutes. While truly asleep, only the daily off/on `RTC_WAKEUP` alarms, boot alarms or external events wake the CPU; the non-wakeup watchdog does not.
- **Emulator deep sleep after `lockNow()` — pending on hardware**: on the API 19 x86 emulator, `dumpsys power` confirmed `Display Power State: mScreenOn=false` and `mWakefulness=Asleep` after `lockNow()`. On the final build, with admin active and off/on alarms set to `23:30`/`23:31` (`RTC_WAKEUP` confirmed in `dumpsys alarm`), the off alarm put the display to sleep, but at `23:31` the suspended emulator did not wake on the on alarm (`/status` unreachable, adb hung) until an external power-key event. A control test with `screenOff:false` and sleep triggered by the power key also failed to process `RTC_WAKEUP` in this emulator, so the failure is treated as an API 19 x86 emulator suspend limitation. The scheduled wake after real `lockNow()` is therefore marked **pending on physical hardware**; the code uses the standard API 19 sequence (exact `RTC_WAKEUP` alarm, full wake lock with `ACQUIRE_CAUSES_WAKEUP` acquired before `startActivity` and released after, `FLAG_TURN_SCREEN_ON | FLAG_DISMISS_KEYGUARD`).
- **HTTP error pages**: HTTP status errors (for example 404 or 500 responses) are rendered by the server's response page, not replaced by the local error page, because `onReceivedHttpError` is API 23. The local error page handles transport/WebView errors.
- **WebView APIs**: `setMediaPlaybackRequiresUserGesture(false)` exists since API 17. `setMixedContentMode` (API 21) and `WebView.setWebContentsDebuggingEnabled` are not used. No newer `onReceivedError` overload is referenced.
- **Renderer process**: KitKat WebView runs Chromium in a separate renderer. A renderer kill can take the app process down; the service, exact watchdog and persisted URL provide recovery rather than an in-process callback.
- **Supported runtime is Android ≤ 8 (API 19–27) only**: the permission list is fixed at exactly `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED` and `DISABLE_KEYGUARD`, with nothing else. Android 9+ (API 28+) requires `FOREGROUND_SERVICE` for a foreground service; without it `startForegroundService`/`startForeground` fails. Android 12+ additionally restricts background activity starts and exact alarms. The manifest intentionally does not add `FOREGROUND_SERVICE`. Notification-channel and `startForegroundService` guards exist for code hygiene, but **Android 9+ is explicitly unsupported**; the real platform limit is **Android 8.x or lower**.
- **v1-only signing / Android 11+ install failure**: JAR/v1 signing is required for Android 4.4. Android 11+ refuses v1-only APKs when `targetSdk` is 30 (R+ requires v2+). This is stated in the "Release description" section and in the GitHub Actions job summary: if someone installs this APK on Android 11+, installation fails. Use it on Android 4.4.2 through Android 8.x only.
- **PendingIntent flags**: `FLAG_IMMUTABLE`/`FLAG_MUTABLE` are API 23/31 concepts and are not used; `targetSdk` 30 means Android 12 does not enforce them. All `PendingIntent` objects are explicit and app-internal.
- **`usesCleartextTraffic`**: the manifest sets `android:usesCleartextTraffic="true"` as requested. It is recognized on API 23+; API 19 WebView allows cleartext HTTP regardless, so the attribute is harmlessly ignored there.
- **Daily reload**: it is scheduled with a main-thread handler to the next local midnight while the activity is resumed, visible and not in screen-off. If the kiosk is paused (settings open) or off, the reload waits for the next midnight after it becomes active again.
- **Status SSID**: `WifiManager.getConnectionInfo().getSSID()` works with `ACCESS_WIFI_STATE` on API 19. Newer versions restrict SSID access to location-permission holders, which this app intentionally does not request; `ssid` may be empty on newer devices.
- **RAM**: one WebView plus small Java components. A single-process app with no libraries; system WebView memory dominates. On the API 19 emulator, `dumpsys meminfo com.kiosk.panel` reported about 42 MB total PSS after boot and an initial page load; real-device figures depend on the WebView content and the system WebView version.
- **24-hour soak test is still required**: short emulator runs and synthetic error/reload cycles do not prove that a KitKat WebView stays memory-stable for a day with HTTP polling. The required test is **24 hours on a physical Android 4.4.2 tablet with the 60-second watchdog active and the screen on**, the HTTP server active with periodic `/ping` and `/status` requests, and repeated WebView/process memory samples (`adb shell dumpsys meminfo com.kiosk.panel` at start, every few hours and at the end, plus `dumpsys meminfo` WebView/renderer breakdown if present). The emulator is not a valid substitute for this soak test and the test has not been run; it is listed as pending in the acceptance checklist.

## Acceptance checklist

Tested on an Android 4.4.2 (API 19) x86 emulator unless noted; physical-device verification is still pending.

- [x] **Installs and starts on API 19 without `VerifyError` or `NoClassDefFoundError`** — release APK installed with `adb install -r` on an API 19 image; MainActivity, SettingsActivity, KioskService and the device-admin receiver were loaded without app exceptions. Code paths above API 19 are isolated in `KioskService.Api26` behind SDK checks.
- [x] **After reboot the kiosk starts by itself and shows the URL in under 60 seconds** — tested with `adb reboot` on the API 19 emulator using the default 20-second delay: `BootReceiver` ran at boot completion, `MainActivity` was started 20.05 seconds later and displayed 0.34 seconds after that, and the fullscreen page with the held `kiosk:screen` wake lock was visible about 28 seconds after the reboot command.
- [x] **Back, menu and search do not leave the page** — key events sent with `adb shell input keyevent` for Back, Menu and Search left MainActivity focused. Volume keys were not consumed. Recents is a partial block: the app handles focus loss and returns within about 1 second in the emulator, but the system overlay itself is controlled by PhoneWindowManager; HOME mode is the only stronger API 19 option.
- [x] **No status bar or navigation bar visible** — verified with screenshots after dismissing the one-time immersive confirmation; both bars were hidden and re-hidden every 2 seconds and on focus changes.
- [x] **Screen stays on while kiosk is in the foreground** — `FLAG_KEEP_SCREEN_ON` plus `SCREEN_BRIGHT_WAKE_LOCK`; `dumpsys power` on API 19 showed the `kiosk:screen` wake lock held, and the screen did not time out while active.
- [x] **Settings only open with four corner taps and the correct PIN; default PIN must be changed first** — four taps open the PIN dialog; a wrong PIN is rejected. On a clean install, saving with the PIN fields empty is rejected with "Debes cambiar el PIN por defecto 1234 antes de guardar"; entering current `1234` with new/confirm `1234` is rejected with "El PIN nuevo no puede ser 1234"; entering current `1234` with new/confirm `5678` saves successfully, and `5678` later opens settings. PIN hashes are salted and stored only in SharedPreferences.
- [x] **Device administrator activation** — the Settings button launched the system `DeviceAdminAdd` screen with the custom explanation and only "Lock the screen" (`force-lock`); activating it enabled `com.kiosk.panel/.KioskDeviceAdminReceiver` in `dumpsys device_policy` and the Settings status/button updated on return. The service watchdog no longer dismissed the system admin screen during activation because of the intentional 120-second external-flow grace window (with the admin dialog open, the watchdog does not enforce the kiosk; documented as a security note). The manifest still reports exactly six `uses-permission` entries; `BIND_DEVICE_ADMIN` is only the receiver permission.
- [x] **Real screen-off with `lockNow()`** — with the administrator active, `/screen/off` (the same `KioskScreen.requestOff()` path used by the schedule) produced `dumpsys power`: `Display Power State: mScreenOn=false`, `mWakefulness=Asleep`, `mScreenOn=false`. This is a real display power-off, not just a black layer. While the emulator was fully asleep, LAN HTTP was unreachable, so `/status` could not be polled live; the field is computed from `PowerManager.isScreenOn()`.
- [x] **Fallback without administrator reports the truth** — after deactivating the administrator, `/screen/off` produced `/status`: `"screenOn":true,"screenOff":true,"deviceAdmin":false`; `dumpsys power` showed `Display Power State: mScreenOn=true` with `mScreenBrightness=10`, and the screenshot was pure black (pixel 0,0,0). `/screen/on` returned `screenOff:false`. This is documented and reported as a black-screen fallback, never as real screen-off.
- [x] **Watchdog power modes and rescheduling** — on the final build, `dumpsys alarm` while active showed the kiosk watchdog as `RTC_WAKEUP #0 ... +48s` (60-second active interval). After `/screen/off` without admin, it showed `RTC #0: Alarm{... type 1 ...} ... +4m57s` (non-wakeup `RTC`, 5-minute off interval). After `/screen/on`, it was back to `RTC_WAKEUP` at `+57s`. `KioskAlarms.scheduleDaily()` uses `AlarmManager.setExact(AlarmManager.RTC_WAKEUP, ...)` for both daily off and on alarms, confirmed in `dumpsys alarm`.
- [x] **Wake-lock sequencing for screen-on** — `KioskScreen.acquireWakeForScreenOn()` creates `FULL_WAKE_LOCK | ACQUIRE_CAUSES_WAKEUP | ON_AFTER_RELEASE`, calls `acquire(10000L)` before `startActivity`, and `releaseWake()` explicitly releases it right after the launch call. Both the scheduled/HTTP path (`KioskScreen.requestOn`) and `BootReceiver` use this sequence. The `FLAG_TURN_SCREEN_ON | FLAG_DISMISS_KEYGUARD` window flags are applied in `MainActivity` when the screen should be on.
- [x] **`/ping`, `/status`, `/reload`, `/url?u=`, `/brightness?v=`, `/screen/off`, `/screen/on` work; missing token from another subnet returns 403** — all endpoints were exercised from the host through `adb forward`; `/ping` returned `pong`; `/status` and `/settings` returned the expected JSON; valid and invalid `/url`, `/brightness`, `/screen/off` and `/screen/on` were verified; POST returned 405; unknown path returned 404. With token configured, missing/wrong token returned 403 and logged `403 from 127.0.0.1`. Same-subnet matching and the non-matching-subnet rejection path were verified by code inspection; a second real subnet was not available in the emulator, and loopback is explicitly accepted.
- [x] **Without network the error page appears within seconds and retries; when network returns the page comes back** — `ifconfig eth0 down` triggered `onReceivedError` (code -2, `net::ERR_ADDRESS_UNREACHABLE`), the local error page appeared with live clock/date/code, and service retries fired at 5 s and 15 s intervals. After `eth0 up`, the scheduled automatic retry restored the page without manual intervention.
- [x] **Daily off/on alarms fire and reschedule** — tested on the API 19 emulator with temporary times: the off alarm fired with the fallback black screen, the on alarm fired 60 seconds later and restored the page, and both RTC_WAKEUP alarms were rescheduled for the next day. On the updated build, `dumpsys alarm` showed the next off and on RTC_WAKEUP alarms scheduled at the expected timestamps.
- [ ] **PENDING ON PHYSICAL HARDWARE — `/screen/off` with admin + scheduled on alarm wakes the display (`isScreenOn:true`)** — final build attempt on the API 19 x86 emulator: admin active, off `23:30` and on `23:31` alarms shown as `RTC_WAKEUP` in `dumpsys alarm`; the off alarm put the display to sleep via `lockNow()`, but at `23:31:34` the emulator had not woken on the on alarm (HTTP `/status` unreachable, adb hung). Control test: with `screenOff:false` and sleep triggered by the power key, this emulator also failed to process `RTC_WAKEUP` until an external power-key event. The emulator did not reproduce the wake; this item is pending verification on a physical Android 4.4.2 tablet, where `/status.screenOn` must read `true` after the alarm.
- [ ] **Secure lock screen (PIN/pattern/password) — documented unsupported; pending physical confirmation** — expected behavior after `lockNow()` + wake is to stop at the lock screen with the kiosk not visible. The app requires Screen lock = None or Swipe. `FLAG_SHOW_WHEN_LOCKED` is not used anywhere. This must be confirmed on a physical Android 4.4.2 tablet.
- [x] **No Play Services and no runtime permissions** — no dependencies; manifest contains exactly the six normal permissions listed in the requirements; no dangerous permissions and no runtime permission code.
- [x] **Seven orientation modes** — verified on the API 19 emulator that the Settings radio group shows all seven options (`Horizontal normal (90°)`, `Horizontal invertida (270°)`, `Horizontal con sensor (90°/270°)`, `Vertical normal (0°)`, `Vertical invertida (180°)`, `Vertical con sensor (0°/180°)` and `Sensor`). Selecting `Sensor` saved `"orientation":"sensor"` in `/settings` and `MainActivity` followed the emulator sensor (`cur=1200x1920` portrait after saving). The fixed/reverse and axis-sensor values map directly to the corresponding `ActivityInfo.SCREEN_ORIENTATION_*` constants; physical 180° mounting should be confirmed on a physical Android 4.4.2 tablet.
- [x] **`assembleRelease` produces an APK under 2 MB signed with v1** — built with Gradle 7.5, AGP 7.4.2 and JDK 11; APK is 52,296 bytes (about 51 KB); `apksigner verify --min-sdk-version 19 --max-sdk-version 29` reports v1 true and v2 false; `jarsigner -verify` reports "jar verified". Android 11+ installation failure is stated in the release description and workflow summary.
- [x] **Salir del kiosco from the tablet (PIN-protected)** — tested on the API 19 emulator: **Salir del kiosco** opened a confirmation dialog; confirming returned to the Android launcher, removed the foreground service, canceled the kiosk alarms and left the launcher in front after an 8-second wait with no relaunch. Opening Kiosco again from the launcher cleared the paused state, brought back `MainActivity` and the foreground service, and rescheduled the watchdog and daily alarms. HOME mode is disabled by the exit action if it was active.
- [x] **Logcat has no exceptions on startup, rotation or network loss** — startup, orientation switch, settings/PIN flows, admin activation, token changes, network down/up, error retries and process-kill recovery were exercised on API 19; no `FATAL EXCEPTION`, `VerifyError` or `NoClassDefFoundError` from the app was observed.
- [x] **Renderer/app process death recovery within 60 seconds (screen active)** — killing the app process at `23:13:17` removed both the WebView and the foreground service. `WatchdogReceiver` restarted the process at `23:13:55.401` (38 seconds later, on the next 60-second `RTC_WAKEUP` alarm) and `MainActivity` was displayed at `23:13:55.651`. Recovery is bounded by the 60-second active watchdog interval if `START_STICKY` does not restart immediately. During the off window the watchdog is non-wakeup `RTC` at 5 minutes and does not relaunch the kiosk.
- [ ] **Battery/consumption measurement during one night with the panel off (pending physical tablet)** — on the physical tablet with admin active, leave the schedule to turn the panel off overnight using real `lockNow()` and the non-wakeup `RTC` 5-minute watchdog. Record `adb shell dumpsys battery` and `adb shell dumpsys batterystats` before sleep and after the scheduled on alarm, and check that no kiosk wakeups occur overnight except the scheduled on alarm; compare against the fallback black-screen mode. The emulator cannot provide a meaningful panel/battery measurement.
- [ ] **24-hour soak test on physical hardware with watchdog active and screen on** — pending; not run. Leave the tablet for at least 24 hours with the screen on, the 60-second watchdog active, the HTTP server active with periodic `/ping` and `/status` requests, and sample `adb shell dumpsys meminfo com.kiosk.panel` several times (start, intermediate, end) to check WebView/process memory does not grow continuously. The emulator cannot answer this question.
- [ ] **Physical Android 4.4.2 tablet / wall installation** — pending on-device verification of real lockNow + scheduled wake on real hardware, actual panel brightness behavior, Wi-Fi sleep policy (including `/screen/on` reachability while locked), secure-keyguard behavior, battery drain and long-duration stability.

## License

MIT. See [LICENSE](LICENSE).
