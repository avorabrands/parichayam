# Sharing the app as an APK (no Play Store)

Customers scan the QR code (`docs/store-assets/download-qr.png`), which opens
https://parichayam-cafe-d80a2.web.app/download. That page downloads the APK and explains the install steps.
Installed apps check `version.json` on every launch and offer an update when a newer APK is published.

## One-time setup

Done on 13 Dec 2026: key `mobile/android/parichayam-release.jks` + `keystore.properties` (git-ignored; backup in
`~/Documents/Parichayam-signing-key-BACKUP` — also copy it off this Mac). SHA-1 `BB:6E:CE:03:30:1C:87:C0:02:93:7C:F4:82:89:39:B6:52:5C:C2:48`
is registered in Firebase and on the Maps key. Still to do: Truecaller registration for `com.parichayam.cafe`
(put its client id in `local.properties` as `TRUECALLER_CLIENT_ID_RELEASE`; the server's TRUECALLER_CLIENT_ID must match the app that calls it).

For reference, the steps were:

1. Create the release key in `mobile/android` (you choose and type the passwords):

       keytool -genkeypair -v -keystore parichayam-release.jks -alias parichayam -keyalg RSA -keysize 2048 -validity 10000

2. Create `mobile/android/keystore.properties` (git-ignored):

       storeFile=parichayam-release.jks
       storePassword=…
       keyAlias=parichayam
       keyPassword=…

3. Get the key's fingerprints: `keytool -list -v -keystore parichayam-release.jks -alias parichayam`
   Add its **SHA-1 and SHA-256** to:
   - Firebase console → Project settings → the `com.parichayam.cafe` Android app (phone OTP and Google login need it),
   - the Google Maps API key's Android restriction (package `com.parichayam.cafe`),
   - Truecaller developer console: register `com.parichayam.cafe` with the SHA-1 (the current client id is only for the test app `com.parichayam.cafe.debug`).
   Then re-download `google-services.json`.

**If the keystore is lost, installed apps can never be updated** — customers would have to uninstall and reinstall. Back it up.

## Every release

1. Raise `versionCode` (and `versionName`) in `android/app/build.gradle.kts`.
2. Run `scripts/publish-apk.sh "What's new"` (add `--required` to force everyone to update).
