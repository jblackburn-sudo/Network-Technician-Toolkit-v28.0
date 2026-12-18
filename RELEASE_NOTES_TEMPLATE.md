# Release Notes — Network Technician Toolkit v<VERSION>

**Version:** `<versionName>` (`versionCode <versionCode>`)  
**Release Date:** `<YYYY-MM-DD>`  
**Application ID:** `com.aistudio.networktoolkit.tbznkz`  
**Namespace:** `com.example.networktoolkit`

---

## Highlights

- <Concise summary of the primary purpose of this release>

## New Features

- <List newly added diagnostic tools, screens, or capabilities>

## Improvements

- <List UI, performance, compatibility, or diagnostic accuracy enhancements>

## Bug Fixes

- <List resolved defects or edge cases>

## Compatibility

- **Minimum Android Version:** Android 8.0 (API 26)
- **Target SDK:** API 36
- **Compile SDK:** API 36 (`minorApiLevel = 1`)
- **Notes:** <Any permission, hardware, or OS-version behavior notes>

## Known Issues

- <Document any known limitations or open issues, or write "None reported.">

## Build Information

- **Build Command:** `./gradlew :app:assembleRelease --no-daemon --console=plain` / `./gradlew :app:bundleRelease --no-daemon --console=plain`
- **Commit / Tag:** `<git-tag-or-commit-sha>`
- **R8 Mapping Archive:** `<external archive location & SHA-256 of mapping.txt — do not commit to public repo>`
- **Verification:**
  - Unit & Robolectric Tests (`:app:testDebugUnitTest`): `<PASS/FAIL summary>`
  - R8 Release Minification (`:app:minifyReleaseWithR8`): `<PASS/FAIL summary>`
  - Android Lint (`:app:lintRelease` / `:app:lintDebug`): `<PASS/FAIL summary>`
  - Physical Device Verification: `<Devices & Android versions tested>`
