# Signing, installing, upgrading, going back

## The signing key

Make it once, on a computer you control, and keep two copies somewhere safe. **If it is lost, installed copies can never be upgraded.** Never put it in this repository.

```
keytool -genkeypair -keystore infinity-reader.p12 -storetype PKCS12 -alias reader -keyalg RSA -keysize 4096 -validity 10000
```

## A release

1. Raise `versionName`, update `CHANGELOG.md`, and commit.
2. Build with the key in the environment: `SIGNING_KEYSTORE`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`, and a `BUILD_NUMBER` higher than the last.
3. `./gradlew :core:test :app:assembleRelease`
4. Check: `apksigner verify --print-certs app-release.apk`, then `sha256sum app-release.apk`. Record both with the release.
5. Run `tools/device_check.sh` and keep its report.

The build workflow also makes an unsigned release file for signing by hand: `java -jar apksigner.jar sign --ks infinity-reader.p12 --out app-release.apk app-release-unsigned.apk`

## Install

Open the APK on the phone and allow installs from that app when Android asks, or run `adb install app-release.apk`.

## Upgrade

Install the newer file over the old one. Same key and a higher build number are required. Settings and saved posts are kept.

## Go back

Android refuses an older build number. Either rebuild the older source with a higher build number and install that over the top, or make a backup in the app, uninstall, install the older file and restore the backup. Uninstalling removes everything the app stored.

Keep every released APK and its checksum.
