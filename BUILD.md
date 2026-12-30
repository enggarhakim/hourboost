# Building HourBoost

Requirements: JDK 17 or newer and the Android SDK with platform 36. Set `ANDROID_HOME`, or let Android
Studio create `local.properties`.

```sh
./gradlew checkSources testDebugUnitTest lintDebug   # credits, tests and lint
./gradlew assembleDebug                 # app/build/outputs/apk/debug/
./gradlew assembleRelease               # shrunk; unsigned without the values below
./gradlew connectedReleaseAndroidTest -PtestRelease   # shrunk build on a connected device
```

## Signing a release

Create a key once and keep it safe. Android only installs an update signed with the same key.

```sh
keytool -genkeypair -keystore release.keystore -alias hourboost -keyalg RSA -keysize 4096 -validity 10000
```

Locally, put the values in `keystore.properties`, which Git ignores:

```properties
HOURBOOST_KEYSTORE=release.keystore
HOURBOOST_KEYSTORE_PASSWORD=...
HOURBOOST_KEY_ALIAS=hourboost
HOURBOOST_KEY_PASSWORD=...
```

For GitHub Actions, add repository secrets with the same names, except that the key file itself goes in
`HOURBOOST_KEYSTORE_BASE64` (`base64 -w0 release.keystore`).

GitHub Actions offers two packages when no release key is set: `-testkey` is the small release build and
`-debug` the large debug build. Their keys are throwaway ones that change in every run, so uninstall
the old one before installing the next. Uninstalling also signs you out.

## Publishing a version

Raise `versionCode` and `versionName`, update `CHANGELOG.md` and `docs/RELEASE_NOTES.md`, then run
the Release workflow from the Actions tab. It prepares a draft release. With the signing secrets in place the package is
ready to publish. Without them it is unsigned and has to be signed first with `apksigner`.
