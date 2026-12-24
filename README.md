# AndroidLib

Shared Android Library modules (Kotlin, Jetpack Compose) used across personal Android apps via Gradle composite builds. The Android side of the Mac kits: same ideas, same words, same test cases where a format is shared.

| Module | Mac kit | What it gives |
|---|---|---|
| `:shell` | AppShellKit | language, app lock, backups to a folder, search, reduced motion |
| `:glass` | | Liquid Glass surfaces |
| `:log` | LogKit | log store, crash record, viewer, report |
| `:markdown` | | release notes and READMEs in Compose |
| `:image` | PictureKit | web images, and photos made small and upright |
| `:store` | FileKit | secrets in the Keystore, atomic file writes |
| `:download` | DownloadKit | checked downloads, GitHub releases, versions |
| `:discovery` | | services on the local network |
| `:qr` | | QR scanner |

## Modules
- `:shell` (`io.github.matguitarist.androidlib.shell`, `minSdk = 26`):
  - `AppLock`: zero-dependency biometric / device screen lock prompt (`BiometricPrompt`, API 30+, re-entry safe, `onError`), and `hideContent` for the recent apps screen.
  - `AppLanguage`: System / English / Français per-app language: Android 13+'s `LocaleManager` (`current`, `apply`, `isSupported`), and older versions with `AppLanguage(prefsName = …)` and `wrap(base)` in `attachBaseContext`; plus `AppLanguage.label()` and Material 3 `LanguagePickerRows`.
  - `SafFolder`: generic Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`) folder helper (persist/release URI permissions, display name, list children, subfolders, read, write/replace text or bytes by MIME type, delete).
  - `AutoBackup` & `BackupFolder`: weekly JSON backup retention/pruning built on `SafFolder`, `weeklyBackupSummary`, and Material 3 `WeeklyBackupRow`.
  - `TextSearch`: accent- and case-insensitive prefix/word/initials matching and A–Z `#` sectioning.
  - `ReduceMotion` & `rememberReduceMotion()`: live observer for Android's "Remove animations" accessibility setting and `Unscaled` fallback motion scale.
- `:glass` (`io.github.matguitarist.androidlib.glass`, `minSdk = 24`; the glass shaders draw from Android 13):
  - `GlassPlatter`, `GlassLens`, `GlassBlur`, `GlassStrength`: Liquid Glass AGSL refraction + tilt-lit specular rim + off-main LRU-cached blur.
  - `ContinuousShape` (`ContinuousRoundedShape`, `ContinuousCornerShape`, `HasCornerRadius`, `continuousPath`) and `MaskClip` (`Modifier.maskClip`).
  - `WallpaperCopy`, `wallpaperCrop`, `WallpaperZoom`, `TiltLight`.
- `:log` (`io.github.matguitarist.androidlib.log`, `minSdk = 26`):
  - `LogStore` & `AppLog`: thread-safe ring buffer with size-rotated file persistence (`app.log` + `app.prev.log`) written off the calling thread, `flush()`, optional Logcat mirroring, and uncaught-exception crash recording.
  - `LogFilter`, `LogSummary`, `ClearMark`: LogKit-style per-level toggle counts, problem-source summary, source filtering, accent-insensitive search, consecutive repeat folding (`×N`), and non-destructive clear.
  - `DiagnosticReport`: plain-text device + log report builder and `ACTION_SEND` share intent helper.
  - `LogViewerScreen`: Material 3 Compose log viewer (level chips with counts, problem-source chips, source picker, repeat folding, non-destructive clear, entry detail sheet, copy, share, EN & FR).
- `:qr` (`io.github.matguitarist.androidlib.qr`, `minSdk = 24`):
  - `QrScanner` & `QrScanResult`: QR code scanning via Play Services' `GmsBarcodeScanning` (callback and `suspend`), shipping the R8 full-mode `ComponentRegistrar` consumer ProGuard rules.
- `:markdown` (`io.github.matguitarist.androidlib.markdown`, `minSdk = 26`):
  - `MarkdownBlock`, `MarkdownParser`, `InlineMarkdown`: zero-dependency block and nested inline Markdown parser (headings, paragraphs, lists, quotes, numbered, nested and task lists, tables, fenced code blocks, dividers, images, bold, italic, strikethrough, code, links, bare addresses, the HTML release notes use).
  - `MarkdownBody`: Material 3 Compose renderer with memoized inline styling and an optional `imageContent` slot.
- `:image` (`io.github.matguitarist.androidlib.image`, `minSdk = 26`):
  - `ImageLoader` & `RemoteImage`: zero-dependency web image loader (`cacheDir/images` disk cache with LRU trimming, memory `LruCache`, upright downsampled hardware bitmaps, failure backoff, adaptive-height Compose component).
  - `Pictures`, `PictureStyle`: a picked or shared photo as an app keeps it: upright, long side 1600, JPEG, WebP or PNG, without its place and time.
- `:store` (`io.github.matguitarist.androidlib.store`, `minSdk = 24`):
  - `SecretStore`: tokens and passwords encrypted with an Android Keystore key. `InMemorySecrets` for tests, both `Secrets`.
  - `File.writeAtomically`, `writeTextAtomically`: the whole file or the old one, never half.
- `:download` (`io.github.matguitarist.androidlib.download`, `minSdk = 26`):
  - `Download.file`: to disk with progress, retries, resume, and a SHA-256 checked before the file appears. `Download.text` for an API.
  - `GitHubRelease`: latest, by tag or all, its assets and their checksums. `ReleaseVersion`: DownloadKit's comparison.
- `:discovery` (`io.github.matguitarist.androidlib.discovery`, `minSdk = 26`):
  - `ServiceDiscovery`: Bonjour services as a `Flow` (`services`) or the first that matches (`first`). `LocalNetworkAccess`: the permission to ask for on Android 17, whatever the app targets, unless its manifest removes it.

## Usage (Gradle composite build)
In your app's `settings.gradle.kts` (adjust relative path to `android/libraries/AndroidLib`):
```kotlin
includeBuild("../../libraries/AndroidLib")
```
In `app/build.gradle.kts` (import only the modules you need):
```kotlin
implementation("io.github.matguitarist.androidlib:shell:0.2.1")
implementation("io.github.matguitarist.androidlib:glass:0.2.1")
implementation("io.github.matguitarist.androidlib:log:0.2.1")
implementation("io.github.matguitarist.androidlib:qr:0.2.1")
implementation("io.github.matguitarist.androidlib:markdown:0.2.1")
implementation("io.github.matguitarist.androidlib:image:0.2.1")
implementation("io.github.matguitarist.androidlib:store:0.2.1")
implementation("io.github.matguitarist.androidlib:download:0.2.1")
implementation("io.github.matguitarist.androidlib:discovery:0.2.1")
```

## Build & test
```zsh
export JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH=/opt/homebrew/opt/openjdk@21/bin:$PATH
./gradlew assembleDebug testDebugUnitTest lintDebug
ANDROID_SERIAL=<test phone> ./gradlew connectedDebugAndroidTest   # unlocked, on Wi-Fi
```

## License
MIT. See [LICENSE](LICENSE).
