# AndroidLib

Shared Android Library modules (Kotlin, Jetpack Compose) used across personal Android apps via Gradle composite builds.

## Modules
- `:shell` (`io.github.matguitarist.androidlib.shell`, `minSdk = 26`):
  - `AppLock`: zero-dependency biometric / device screen lock prompt (`BiometricPrompt`, API 30+, re-entry safe).
  - `AppLanguage`: System / English / Français per-app language model for Android 13+ `LocaleManager` (`current`, `apply`, `isSupported`), plus `AppLanguage.label()` and Material 3 `LanguagePickerRows`.
  - `SafFolder`: generic Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`) folder helper (persist/release URI permissions, display name, list children, write/replace text by MIME type, delete).
  - `AutoBackup` & `BackupFolder`: weekly JSON backup retention/pruning built on `SafFolder`, `weeklyBackupSummary`, and Material 3 `WeeklyBackupRow`.
  - `TextSearch`: accent- and case-insensitive prefix/word/initials matching and A–Z `#` sectioning.
  - `ReduceMotion` & `rememberReduceMotion()`: live observer for Android's "Remove animations" accessibility setting and `Unscaled` fallback motion scale.
- `:glass` (`io.github.matguitarist.androidlib.glass`, `minSdk = 33`):
  - `GlassPlatter`, `GlassLens`, `GlassBlur`, `GlassStrength`: Liquid Glass AGSL refraction + tilt-lit specular rim + off-main LRU-cached blur.
  - `ContinuousShape` (`ContinuousRoundedShape`, `ContinuousCornerShape`, `HasCornerRadius`, `continuousPath`) and `MaskClip` (`Modifier.maskClip`).
  - `WallpaperCopy`, `wallpaperCrop`, `WallpaperZoom`, `TiltLight`.
- `:log` (`io.github.matguitarist.androidlib.log`, `minSdk = 26`):
  - `LogStore` & `AppLog`: thread-safe ring buffer with size-rotated file persistence (`app.log` + `app.prev.log`), optional Logcat mirroring, and uncaught-exception crash recording.
  - `LogFilter`, `LogSummary`, `ClearMark`: LogKit-style per-level toggle counts, problem-source summary, source filtering, accent-insensitive search, consecutive repeat folding (`×N`), and non-destructive clear.
  - `DiagnosticReport`: plain-text device + log report builder and `ACTION_SEND` share intent helper.
  - `LogViewerScreen`: Material 3 Compose log viewer (level chips with counts, problem-source chips, source picker, repeat folding, non-destructive clear, entry detail sheet, copy, share, EN & FR).
- `:qr` (`io.github.matguitarist.androidlib.qr`, `minSdk = 24`):
  - `QrScanner` & `QrScanResult`: QR code scanning via Play Services' `GmsBarcodeScanning` (callback and `suspend`), shipping the R8 full-mode `ComponentRegistrar` consumer ProGuard rules.
- `:markdown` (`io.github.matguitarist.androidlib.markdown`, `minSdk = 26`):
  - `MarkdownBlock`, `MarkdownParser`, `InlineMarkdown`: zero-dependency block and nested inline Markdown parser (headings, paragraphs, lists, quotes, fenced code blocks, dividers, images, bold, italic, code, links).
  - `MarkdownBody`: Material 3 Compose renderer with memoized inline styling and an optional `imageContent` slot.
- `:image` (`io.github.matguitarist.androidlib.image`, `minSdk = 26`):
  - `ImageLoader` & `RemoteImage`: zero-dependency web image loader (`cacheDir/images` disk cache with LRU trimming, memory `LruCache`, downsampled hardware bitmaps, failure backoff, adaptive-height Compose component).

## Usage (Gradle composite build)
In your app's `settings.gradle.kts` (adjust relative path to `android/libraries/AndroidLib`):
```kotlin
includeBuild("../../libraries/AndroidLib")
```
In `app/build.gradle.kts` (import only the modules you need):
```kotlin
implementation("io.github.matguitarist.androidlib:shell:0.1.0")
implementation("io.github.matguitarist.androidlib:glass:0.1.0")
implementation("io.github.matguitarist.androidlib:log:0.1.0")
implementation("io.github.matguitarist.androidlib:qr:0.1.0")
implementation("io.github.matguitarist.androidlib:markdown:0.1.0")
implementation("io.github.matguitarist.androidlib:image:0.1.0")
```

## Build & test
```zsh
export JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH=/opt/homebrew/opt/openjdk@21/bin:$PATH
./gradlew -q :shell:testDebugUnitTest :glass:testDebugUnitTest :log:testDebugUnitTest :qr:testDebugUnitTest :markdown:testDebugUnitTest :image:testDebugUnitTest
```
