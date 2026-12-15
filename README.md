# Garage Door Auto

An Android app that puts **Open / Close** garage door buttons in a notification. The
notification shows up when your phone connects to your car over Bluetooth, and Android Auto
shows it on the car screen. It's for anyone whose garage door maker's app is too slow to open
while pulling into the driveway.

There's no Play Store listing. Build the APK and sideload it.

## Supported door systems

| Backend | Talks to | Speed | What you enter |
|---|---|---|---|
| **ESPHome / ratgdo** | The controller on your Wi-Fi, directly | Fastest (no cloud) | Device address, door name |
| **Home Assistant** | Your HA server's REST API | Fast (local) | HA URL, long-lived access token |
| **Aladdin Connect** | Genie / Overhead Door cloud | Cloud speed | App email and password, plus the app client ID and secret (see below) |

**Tested on real hardware:** Aladdin Connect, on a real door. ESPHome and Home Assistant have
only been tested against simulated servers so far. If you try either one, please open an issue
with your results, whether it worked or not.

Home Assistant covers most other brands. If HA can show your door as a `cover` entity (ratgdo,
Meross, Tailwind, Shelly, Konnected, myQ replacements, ...), this app can drive it.

### ESPHome notes

- The device needs `web_server:` in its YAML. ratgdo and Konnected firmware turn it on by default.
- **Door name** is the cover's name exactly as it appears on the device's web page, e.g.
  `Garage Door`. Separate several doors with commas. For a cover on an ESPHome sub-device, write
  `Device Name/Door Name`.
- If you set `web_server` `auth`, fill in the optional username and password.
- Newer firmware uses name-based URLs (`/cover/Garage%20Door`). Older firmware uses object IDs
  (`/cover/garage_door`). The app tries both and remembers whichever works.

### Aladdin Connect notes

Aladdin Connect sign-in goes through Amazon Cognito. Besides your own email and password, it needs
the **client ID** and **client secret** of Aladdin's mobile app. These identify Aladdin's app
to its sign-in service, not your account. This project doesn't include them: they belong to
Aladdin, so you need to supply them yourself in setup. They're saved only on your phone.

Aladdin can change these values or its cloud API at any time and without notice. If you can,
use the ESPHome / ratgdo or Home Assistant backends instead: they're faster, and they don't depend
on a vendor's cloud.

## Setup on the phone

1. Install the APK and open **Garage Door Setup**.
2. Choose your door system, fill in the fields, and tap **Save & Find Doors**. If there's more
   than one door, pick one.
3. Under **Car Bluetooth device**, pick your car. If you skip this, any Bluetooth connection
   shows the buttons.
4. Tap **Test Notification** to check that the buttons work.

After you tap a button, the app keeps checking the door until it finishes moving, and the
notification shows the current state.

## Building

You need JDK 17 and the Android SDK (platform 34). Android Studio includes both.

```sh
export ANDROID_HOME=/path/to/Android/Sdk   # or create local.properties with sdk.dir=...
./gradlew assembleDebug                    # APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest                # backend tests, run on the JVM
```

## Installing and updating on a phone

Each GitHub Release has a signed APK. To install it and get updates automatically:

1. Install **Obtainium** (it's on F-Droid).
2. In Obtainium, tap **Add App** and paste this repo's URL. For a private repo, first add a
   GitHub personal access token in Obtainium's settings. A fine-grained token with read-only
   *Contents* access to this one repo is enough.
3. Install from Obtainium. It then checks the repo in the background and offers each new
   release. If Obtainium did the first install, Android 12+ can let it update in the background.

The package ID is `io.github.nicklit.garagedoorauto`. If a build of the same ID is installed
with a different signing key, such as a debug build, uninstall it first. Android won't update an
app across signing keys, even when that copy is in another profile such as a work profile.
The original v1 app used a different ID, `com.garagedoor.auto`, so it can stay installed.

## Releases

Push a version tag to publish a release:

```sh
git tag v2.1.0 && git push origin v2.1.0
```

The `Release` workflow then runs the tests, builds the APK signed with the release key, and
attaches it to a GitHub Release. The version code comes from the tag: `vMAJOR.MINOR.PATCH` →
`MAJOR*10000 + MINOR*100 + PATCH`, so keep minor and patch at 99 or below.

The workflow needs four repository secrets: `GDA_KEYSTORE_BASE64` (the keystore, base64), plus
`GDA_KEYSTORE_PASSWORD`, `GDA_KEY_ALIAS` and `GDA_KEY_PASSWORD`. If they're missing it builds
nothing and leaves a warning. To build a signed APK locally, set `GDA_KEYSTORE` (the keystore
path) and the same three variables, then run `./gradlew assembleRelease`. Keep the keystore backed
up: if it's lost, installed copies can't be updated without uninstalling.

## Adding another door system

Each backend lives in `app/src/main/java/com/garagedoor/auto/provider/`. That package uses no
Android APIs, so you can unit-test it with OkHttp's `MockWebServer`.

1. Implement `GarageProvider`: `listDoors`, `getState`, `open`, `close`. Map the system's
   statuses onto `DoorState`. Throw `GarageException` with a message a user can act on.
2. Add an entry to `ProviderType` with a display name, a description, and the `ConfigField`s the
   setup screen should ask for. The setup screen, saved settings, notification, and Android Auto
   screen pick the entry up automatically.
3. To cache something across app restarts, such as an auth token, use the `KeyValueStore` passed
   to `create`.
4. Add a test next to the existing ones in `app/src/test/`.

## Layout

- `GarageController`: the one entry point the UI uses. It runs commands off the main thread and
  checks the door until it stops moving.
- `Settings`: the saved backend choice, fields, selected door, and car Bluetooth device. It also
  migrates logins saved by v1 of the app, which supported Aladdin Connect only.
- `GarageDoorNotificationService`, `GarageDoorActionReceiver`, `BluetoothConnectionReceiver`: the
  notification and when it appears.
- `GarageDoorCarAppService`, `GarageDoorScreen`: the full Android Auto screen. It only runs if the
  app is approved through the Play Store or you turn on developer mode in Android Auto.
