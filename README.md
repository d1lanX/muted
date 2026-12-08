# Muted

Muted is a small Android proof of concept that lowers the saturation of the
whole display, so scrolling feels less colorful and less rewarding. It uses
[Shizuku](https://shizuku.rikka.app/) to borrow shell (ADB) privileges; the app
itself holds no system permission and never runs arbitrary shell commands.

Tested on Android 16 (Moto G55) using Shizuku's `color_display` backend. The
SurfaceFlinger fallback is kept for older devices.

## Features

- One slider: 0% grayscale, 100% full color.
- Reset to full color at any time.
- Onboarding that explains the Shizuku model and walks through setup.
- Material You colors (Android 12+) with light/dark themes.
- English and Spanish UI, with an in-app language picker in Settings. On
  Android 13+ the choice is also registered as the system per-app language.
- Settings screen with diagnostics and an onboarding restart.

## Repository setup

### Requirements

- JDK 17 or newer.
- Android SDK with **platform 36** and **build-tools 36**.
- A real Android device (Android 8.0 / API 26 or newer). The PoC is meant to
  run on hardware, not emulators, because it changes a real display.
- Shizuku installed and running on the device for color control.

### Clone and configure

```bash
git clone <your-repository-url> muted
cd muted
```

Point Gradle at your SDK. Either set `ANDROID_HOME`:

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
```

or create `local.properties` in the repository root (this file is ignored by
git):

```properties
sdk.dir=/home/you/Android/Sdk
```

### Build and install

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Or, with a device connected:

```bash
./gradlew :app:installDebug
```

Open the app and follow onboarding. The app package is `app.muted`.

### Android Studio

1. Open the repository root.
2. Let Gradle sync (the wrapper is committed, so no local Gradle install is
   needed).
3. Select the `app` run configuration and your device, then Run.

### Versioning and signing

- `versionCode` and `versionName` live in `app/build.gradle.kts`. Bump them for
  every distributed build.
- Debug builds use the developer's debug keystore. Release builds use the
  keystore configured through `keystore.properties`.
- Debug and release APKs are signed with different keys, so a device with the
  debug build installed must uninstall it before installing a release APK
  (`adb uninstall app.muted`).
- Back up the release keystore and its passwords. Losing them means you can no
  longer publish updates under the same app identity.

#### Building a release APK

1. Copy the example and fill in the values:

   ```bash
   cp keystore.properties.example keystore.properties
   ```

2. Create a keystore if you do not have one:

   ```bash
   keytool -genkeypair -v -keystore release.jks -alias muted \
     -keyalg RSA -keysize 4096 -validity 10000
   ```

3. Build:

   ```bash
   ./gradlew :app:assembleRelease
   ```

4. The signed APK is written to
   `app/build/outputs/apk/release/app-release.apk`.

`keystore.properties` and `*.jks` / `*.keystore` are ignored by git. The release
build is only signed when `keystore.properties` exists; otherwise Gradle
produces an unsigned APK.

### Publishing to a repository

The included `.gitignore` excludes build output, `local.properties`, IDE files
and signing material. The Gradle wrapper (`gradlew`, `gradlew.bat`,
`gradle/wrapper/`) must be committed.

```bash
git init
git add .
git commit -m "Initial commit"
git branch -M main
git remote add origin <your-repository-url>
git push -u origin main
```

Add a `LICENSE` of your choice before making the repository public (none is
included yet).

## Project structure

```text
app/
  build.gradle.kts
  src/main/
    AndroidManifest.xml
    aidl/app/muted/IColorService.aidl     # one-method interface for the privileged process
    java/app/muted/
      MainActivity.kt                     # theme, scaffold, main screen, settings/diagnostics
      Onboarding.kt                       # pure step function + onboarding UI
      ColorEngine.kt                      # EngineState + backend interface
      ShizukuColorEngine.kt               # Shizuku permission, binding, state machine
      ColorService.kt                     # runs as shell; performs the saturation call
      AppLocale.kt                        # app language picker + pre-Android 13 fallback
    res/
      values/strings.xml                  # all translatable UI text (English default)
      values-es/strings.xml               # Spanish translation
      values/colors.xml                   # launch window background (light)
      values-night/colors.xml             # launch window background (dark)
      values/styles.xml
      xml/locales_config.xml              # per-app language list
gradle/wrapper/                           # committed Gradle wrapper
gradlew, gradlew.bat
build.gradle.kts                          # plugin versions
settings.gradle.kts
gradle.properties
```

## How it works

`MainActivity` never talks to the system directly. The flow is:

1. `ShizukuColorEngine` asks Shizuku for permission and binds a
   **UserService** (`ColorService`) that Shizuku runs with shell privileges.
2. `IColorService` exposes only `setSaturation`, `activeMethod` and `destroy`.
3. `ColorService` tries, in order:
   1. `cmd color_display set-saturation 0..100` (works on Android 16/Moto;
      gated by `CONTROL_DISPLAY_COLOR_TRANSFORMS`).
   2. `service call SurfaceFlinger 1022 f 0.0..1.0` (kept for older devices;
      can return "Operation not permitted" on newer builds).
4. The winning method is cached for later calls, and shown in Diagnostics.

The effect intentionally outlives the UI: `release()` does not reset color. A
reboot always restores full color. The app never writes
`persist.sys.sf.color_saturation`, because that would survive reboots and remove
the safety net.

### Onboarding

`stepFor(engineState, welcomed, explained, tried)` in `Onboarding.kt` is a pure
function mapping the current engine state to a step, so the flow advances by
itself when the user returns from Shizuku. Onboarding can be restarted from
**Settings → Restart onboarding**, or reset fully with
`adb shell pm clear app.muted`.

### Diagnostics

**Settings → Diagnostics** shows whether Shizuku is installed/running, whether
Muted has access, whether color control is working (and through which method),
plus the last result or failure text. It also offers the relevant fix-up action
for the current state.

## Translating

All UI strings are in `app/src/main/res/values/strings.xml`. See
[TRANSLATING.md](TRANSLATING.md) for adding a locale, placeholder rules and
testing per-app languages.

## PoC questions (run on real devices)

1. Does `service call SurfaceFlinger 1022 f 0.5` succeed at shell privilege on
   this device? The UI shows the raw failure text if not.
2. Does 0% look like true grayscale, and is the slider smooth between 0 and 100?
3. Does the level survive: screen off/on, rotation, app swipe-away, Shizuku
   stopping?
4. Does a reboot restore full color? (It should; this is the safety net.)
5. Interaction with Night Light, Extra Dim, the system daltonizer and dark mode.
6. Repeat on Android 12, 13, 14, 15+ and on Pixel, Samsung and one more OEM.

### First device test (Android 16, Moto G55)

`service call SurfaceFlinger 1022` returned "Operation not permitted" for the
shell UID. `cmd color_display set-saturation` works. Manual check over adb:

```bash
adb shell cmd color_display set-saturation 40
adb shell cmd color_display set-saturation 100
```

Known fallback tiers if both methods fail on a device:

- `Settings.Secure` monochrome toggle
  (`accessibility_display_daltonizer_enabled` / `_daltonizer=0`): on/off only.
  Android's color-correction intensity key
  (`accessibility_display_daltonizer_saturation_level`, range 0-10) is
  feature-flagged and may not apply to grayscale mode, so do not rely on it
  without testing.
- Overlay engine (approximate).

Other candidates to test: SurfaceFlinger 1015 (color matrix) and the hidden
`ColorDisplayManager` saturation API called inside the UserService.

## Design notes

- The UserService exposes one method (`setSaturation`). No generic shell access.
- The engine never resets on `release()`: the effect must outlive the UI.
- Do not use `persist.sys.sf.color_saturation`: it would survive reboots and
  remove the reboot safety net.
