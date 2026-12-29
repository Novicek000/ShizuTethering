# ShizuTethering

A Quick Settings tile that turns USB tethering on and off, using root or [Shizuku](https://shizuku.rikka.app/).

[**Download the latest APK**](https://github.com/Novicek000/ShizuTethering/releases/latest)

| Light | Dark |
| --- | --- |
| <img src="docs/settings-light.png" width="300" alt="Settings in the light theme"> | <img src="docs/settings-dark.png" width="300" alt="Settings in the dark theme"> |

## Requirements

- Android 11 or newer
- Root (Magisk, KernelSU or APatch) or a running Shizuku. If both are available, root is used first. You can change this in the settings.

## Installation

1. Install the APK from [Releases](https://github.com/Novicek000/ShizuTethering/releases/latest).
2. Open the Quick Settings panel, tap edit, and drag the **USB tethering** tile into the panel. The app has no launcher icon, so the tile is the way in.
3. Tap the tile and allow access when root or Shizuku asks for it.

## How the tile works

| Action | Result |
| --- | --- |
| Tap with a cable connected | USB tethering turns on. |
| Tap without a cable | The app waits for a cable and turns tethering on when you plug it in. |
| Unplug the cable | The app waits for the cable to come back, then turns itself off. |
| Tap while on or waiting | Everything turns off right away. |
| Touch and hold | The settings open. |

The app waits 10 minutes by default. You can choose 1 to 60 minutes or no limit. The time only counts while no cable is connected, and the tile shows how much of it is left.

There is no permanent notification. Android requires one for a service that keeps running, so the app switches off that one notification category through root or Shizuku. On the very first use it may flash for a moment. Notifications about updates and problems stay.

## Updates

The app checks GitHub Releases once a week, installs a new version silently through root or Shizuku, and shows a notification afterwards. In the settings you can change how often it checks (every 1 to 30 days), turn updates off, or check right away.

If GitHub answers with error 403, you have reached its limit for anonymous requests. Add a GitHub token in the settings to raise the limit. The token needs no extra permissions and is stored encrypted on the phone.

## Troubleshooting

- **Shizuku stops when tethering turns on or off.** On some phones, switching the USB mode restarts wireless or USB debugging, which can stop a Shizuku that was started that way. Start Shizuku again, or use root.
- **The system refused to turn on tethering.** Your carrier or phone maker may block tethering. Check that USB tethering works in the system settings.
- **Shizuku is not running after a reboot.** Without root, Shizuku has to be started again after every restart of the phone.

## Building

You need JDK 21 and the Android SDK.

```sh
./gradlew testDebugUnitTest :app:lintRelease :app:assembleRelease
```

Without a signing key, the build uses the debug key. Such an APK cannot update an app installed from Releases.

## Releasing

Raise `versionName` in `version.properties` on `main`. GitHub Actions then:

1. runs the unit tests and lint,
2. tests the tile with Shizuku on Android 11, 13 and 16 emulators,
3. signs the APK and publishes it as a release,
4. tests that an older version updates itself to the new one.

If a test in step 1 or 2 fails, nothing is published. Signing needs the repository secrets `SIGNING_KEYSTORE_BASE64` and `SIGNING_PASSWORD`.

The SHA-256 fingerprint of the release certificate is:

```
3901d34cbb0b19b12a5f30d2cf0b7dc40252d2a1bedd5c2bbb3ab7a93c095838
```

## Third-party assets

The app includes a subset of Google Sans Flex under the [SIL Open Font License](third_party/GoogleSansFlex-OFL.txt).
