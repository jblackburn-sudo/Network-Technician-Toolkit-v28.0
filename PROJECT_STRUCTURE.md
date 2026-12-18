# Project Structure — Network Technician Toolkit

Overview of the repository layout and primary source modules (91 main Kotlin/Java source files, 18 JVM/Robolectric unit test files, 1 instrumentation test file).

---

## Root Directory

| Path | Purpose |
| --- | --- |
| `LICENSE` | Apache License, Version 2.0 (`Copyright 2026 Joel Blackburn`). |
| `build.gradle.kts` | Top-level Gradle plugin configuration (AGP 9.1.1, Kotlin Compose 2.2.10, KSP 2.3.5). |
| `settings.gradle.kts` | Gradle project name (`Network Toolkit`) and module inclusion (`:app`). |
| `gradle.properties` | JVM heap, parallel build, caching, configuration cache, and Kotlin compiler settings. |
| `gradle/libs.versions.toml` | Centralized Gradle Version Catalog for SDKs, libraries, and plugins. |
| `gradlew`, `gradlew.bat`, `gradle/wrapper/` | Gradle Wrapper scripts and wrapper JAR/properties for reproducible builds (Gradle 9.3.1). |
| `.gitignore` | Git exclusion rules for build outputs (`**/build/`, `**/outputs/`, including R8 `mapping.txt`), caches, raw `.apk`/`.aab`/`.zip` files, `app/release/`, keystores (`*.keystore`, `*.jks`, `debug.keystore*`), local `.env*` files (including `.env.example`), `local.properties`, and private workspace metadata (`metadata.json`, `.aistudio/`). Note: `*.apk.bin` and `*.zip.bin` are not excluded by `.gitignore`. |
| `README.md`, `RELEASE_CHECKLIST.md`, `RELEASE_NOTES_TEMPLATE.md`, `PROJECT_STRUCTURE.md` | Repository documentation and release guides. |

---

## App Module (`app/`)

| Path | Purpose |
| --- | --- |
| `app/build.gradle.kts` | Module build configuration (`applicationId` `com.aistudio.networktoolkit.tbznkz` — replaces historical `com.aistudio.networktoolkit.arqxcv`; `namespace` `com.example.networktoolkit`; `minSdk` `26`, `targetSdk` `36`, `compileSdk` `36` with `minorApiLevel = 1`; version `28.0` / `versionCode` `28`; `release` R8 minification enabled via `isMinifyEnabled = true`, `isShrinkResources` disabled, `isCrunchPngs = false`, `debug` unminified; `CopyDatedApkTask`; signing configuration; dependencies). |
| `app/proguard-rules.pro` | Active release R8/ProGuard rules (`SourceFile,LineNumberTable`, `-renamesourcefileattribute SourceFile`, `RuntimeVisibleAnnotations` + `@JavascriptInterface` method retention, and 9 narrow OkHttp 4.10.0 optional non-Android JVM TLS `-dontwarn` rules). |
| `app/src/main/AndroidManifest.xml` | Declared permissions (7), 14 activities, `allowBackup="false"`, `usesCleartextTraffic="false"`, and `FileProvider` authority (`${applicationId}.fileprovider`). |
| `app/debug/` | Dated debug APK copies emitted by `CopyDatedApkTask` (`app-debug-YYYY-MM-DD.apk` and downloadable `.apk.bin`). |
| `app/debug-minified/` | Current R8 release verification report (`R8-RELEASE-VERIFICATION-v28.0-tbznkz.txt`, December 16, 2026) plus archived historical November 28, 2026 verification reports (`BUILD-VERIFICATION.txt`, `R8-TEST-BUILD-VERIFICATION.txt`) and historical `.apk.bin` artifacts retained strictly for migration and verification history. |

---

## Source Packages (`app/src/main/java/com/example/`)

### Core App & Diagnostic Screens (`com.example.networktoolkit`)

- **Home & Legacy Hosts**: `MainActivity.java` (home dashboard, live connectivity card, Ping screen, Traceroute/LAN fallbacks, theme/battery-saver settings), `WebTestActivity.java` (WebView host for web speed test services).
- **Connectivity & Connection Report**: `NetworkConnectionIdentifier.kt`, `NetworkConnectivityMonitor.kt`, `NetworkDetails.kt`, `NetworkInfoActivity.kt`, `NetworkInfoScreen.kt`, `NetworkInfoViewModel.kt`, `diagnostics/IpAddressValidator.kt`.
- **Ping & Charts**: `CoroutinePingEngine.kt`, `PingD3LatencyChartView.kt`, `PingHistoryActivity.kt`, `PingHistoryScreen.kt`, `PingHistoryViewModel.kt`.
- **Traceroute**: `TracerouteActivity.kt`, `TracerouteEngine.kt`, `TracerouteScreen.kt`, `TracerouteViewModel.kt`, `TracerouteD3GraphView.kt`.
- **DNS Diagnostics**: `DnsLookupActivity.kt`, `DnsLookupEngine.kt`, `DnsLookupScreen.kt`, `DnsLookupViewModel.kt`, `NetworkDnsInspector.kt`.
- **LAN & Subnet Utilities**: `LanScannerActivity.kt`, `LanScannerEngine.kt`, `LanScannerScreen.kt`, `LanScannerViewModel.kt`, `SubnetCalculatorActivity.kt`, `SubnetCalculatorEngine.kt`, `SubnetCalculatorScreen.kt`, `SubnetCalculatorViewModel.kt`.
- **Wi-Fi Signal Telemetry, Privacy & Battery Policy**: `WifiTelemetryReader.kt`, `WifiPrivacyPreferences.kt`, `RealTimeWifiSignalProvider.kt`, `SignalStrengthClassifier.kt`, `SignalStrengthComponents.kt`, `WifiSignalFluctuationGraph.kt`, `AppBatterySaverManager.kt`.
- **Field Notes**: `NetworkNotesActivity.kt`, `NetworkNotesScreen.kt`, `NetworkNotesViewModel.kt`.

### Specialized Feature Packages

- `data/`: Room database (`NetworkToolkitDatabase.kt`), entities and DAOs (`PingResultEntity.kt`, `PingResultDao.kt`, `TracerouteResultEntity.kt`, `TracerouteResultDao.kt`, `NetworkNoteEntity.kt`, `NetworkNoteDao.kt`), repositories (`DiagnosticHistoryRepository.kt`, `PingHistoryRepository.kt`), Android Keystore AES-256-GCM credential-note encryption (`CredentialCryptoManager.kt`), CSV/JSON/text exporters (`DiagnosticReportExporter.kt`, `PingCsvExporter.kt`), and privacy-redacted SAF/share export manager (`TextReportExportManager.kt`, `TextReportExportUi.kt`).
- `iperf3/`: iPerf3 client/server protocol engine, diagnostics, Compose UI, and ViewModel (`IPerf3Activity.kt`, `IPerf3Engine.kt`, `IPerf3Diagnostics.kt`, `IPerf3Screen.kt`, `IPerf3ViewModel.kt`).
- `learning/`: Interactive Technician Learning Guide, onboarding persistence, 1–5 proficiency assessment, A–H tool walkthroughs, 50+ term offline glossary, contextual help dialogs, troubleshooting playbooks, and advanced references (`LearningGuideActivity.kt`, `LearningGuideScreen.kt`, `LearningGuideTabsContent.kt`, `LearningGuideViewModel.kt`, `LearningGuideCatalog.kt`, `LearningGlossaryCatalog.kt`, `LearningGuideModels.kt`, `LearningGuidePreferences.kt`, `ContextualHelpDialog.kt`).
- `signalmap/`: Room-by-room Wi-Fi survey & heatmap mapper (`SignalMapperActivity.kt`, `SignalMapEngine.kt`, `SignalMapCanvas.kt`, `SignalMapModels.kt`, `SignalMapScreen.kt`, `SignalMapCustomSetupComponents.kt`, `SignalMapSurveyRepository.kt`, `SignalMapViewModel.kt`).
- `speedtest/`: Native OkHttp speed benchmark and web service preferences (`SpeedTestActivity.kt`, `SpeedTestEngine.kt`, `SpeedTestScreen.kt`, `SpeedTestViewModel.kt`, `SpeedTestServicePreferences.kt`).
- `wifiscan/`: Nearby Wi-Fi access point scanner (`WifiScannerActivity.kt`, `WifiScannerEngine.kt`, `WifiNetworkInfo.kt`, `WifiScannerScreen.kt`, `WifiScannerViewModel.kt`).
- `ui/theme/`: Material Design 3 color palette, typography, and theme mode resolution (`Color.kt`, `Theme.kt`, `Type.kt`).

---

## Resources & Tests

- `app/src/main/res/`: Adaptive launcher icons (`mipmap-*`, `drawable/`), string/color/theme resources (`values/`), and XML configs (`xml/file_paths.xml`, `xml/backup_rules.xml`, `xml/data_extraction_rules.xml`).
- `app/src/test/java/com/example/` (18 JUnit 4 / Robolectric test files, running against unminified debug bytecode):
  - Root (`com.example`): `ExampleUnitTest.kt`, `ExampleRobolectricTest.kt` (declares `NetworkToolkitRobolectricTest`).
  - Feature suites (`com.example.networktoolkit`): `DiagnosticInvestigationFixesTest.kt`, `DnsPrivateDnsDiagnosticsTest.kt`, `Iperf3DiagnosticsTest.kt`, `MainActivityPingRepairTest.kt`, `NetworkNotesEncryptionHotfixTest.kt`, `NetworkTerminologyAndIdentificationTest.kt`, `Phase1CorrectiveFixesTest.kt`, `PreReleaseHardeningTest.kt`, `SecurityRemediationTest.kt`, `SignalMapCustomRoomsAndBatterySaverTest.kt`, `TechnicianLearningGuideTest.kt`, `TextReportExportTest.kt`, `TracerouteD3GraphTest.kt`, `WifiPrivacyControlsAndExportTest.kt`, `WifiRssiSnrTest.kt`, `WifiSsidBssidRetrievalTest.kt`.
- `app/src/androidTest/java/com/example/`: Android instrumentation test (`ExampleInstrumentedTest.kt`, verifying target context package name against `com.example.networktoolkit.BuildConfig.APPLICATION_ID`).
