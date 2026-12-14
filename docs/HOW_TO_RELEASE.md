# How to Release LUMA

This guide covers building, signing, and publishing a release of **LUMA** (`com.narvo.luma`) by **NARVO STUDIO**.

---

## 1. Signing key rules (CRITICAL)

- Every public release of `com.narvo.luma` **must** be signed with the **same private release keystore** (`my-upload-key.jks`).
- If you lose your release keystore or switch keys between versions, Android will refuse to install updates over `1.0.0` and users will have to uninstall and lose their saved settings.
- **Never commit** your `.jks` keystore or passwords to Git. Back up the keystore and its passwords in at least two secure offline locations.

### Generating a release keystore (one-time, on your own secure machine)

```bash
keytool -genkeypair -v \
  -keystore my-upload-key.jks \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias my-key-alias
```

### Configuring release signing via environment variables

`app/build.gradle.kts` reads signing credentials from environment variables (falling back to `my-upload-key.jks` at the project root when `KEYSTORE_PATH` is unset):

```bash
export KEYSTORE_PATH=/absolute/path/to/my-upload-key.jks
export STORE_PASSWORD="your-store-password"
export KEY_ALIAS="my-key-alias"
export KEY_PASSWORD="your-key-password"
```

---

## 2. Updating version & release notes

For every new release (e.g. `1.0.1` or `1.1.0`):

1. **Bump version** in `app/build.gradle.kts`:
   - Increment `versionCode` by 1 (integer, strictly increasing).
   - Update `versionName` to the new semantic version (e.g. `"1.0.1"`).
2. **Add a new `ReleaseEntry` at the top of `ReleaseNotes.ENTRIES`** in `app/src/main/java/com/example/model/ReleaseNotes.kt`:
   - Match `versionCode` and `versionName` exactly.
   - Add entries under `NEW`, `IMPROVED`, `FIXED`, and `REMOVED` (leave unused groups empty — the UI displays `"None"` automatically).
   - Link each `NEW`, `IMPROVED`, and `FIXED` item to a real `Screen` and `anchorKey` where applicable.
   - Existing users upgrading from an older `versionCode` will automatically see the **What’s New** pop-up once on Home.
3. **Update `CHANGELOG.md`** and create **`RELEASE_NOTES_<version>.md`**.

---

## 3. Running checks & building the release APK

```bash
# Run local unit & Robolectric audit tests
./gradlew :app:testDebugUnitTest

# Build signed release APK
./gradlew :app:assembleRelease
```

Copy and checksum the output APK:

```bash
cp app/build/outputs/apk/release/app-release.apk LUMA-<version>.apk
sha256sum LUMA-<version>.apk > LUMA-<version>.apk.sha256
```

Verify the signature and certificate fingerprint before publishing:

```bash
keytool -printcert -jarfile LUMA-<version>.apk
```

Confirm the certificate `Owner` / `SHA256` matches your permanent NARVO STUDIO release key (never a debug certificate).

---

## 4. Publishing to GitHub Releases

1. Tag the commit (`v1.0.0`, etc.) and push the tag.
2. Create a GitHub Release for that tag using the contents of `RELEASE_NOTES_<version>.md`.
3. Upload both `LUMA-<version>.apk` and `LUMA-<version>.apk.sha256` as release assets.
4. Verify **About -> Updates (GitHub Releases) -> Check for updates** inside LUMA detects the new tag and offers the APK download link.
