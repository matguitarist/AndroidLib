# AndroidLib

Shared Android Library modules (`:shell`, `:glass`, `:log`, `:qr`, `:markdown`, `:image`, `:store`, `:download`, `:discovery`) for personal Android apps. Kotlin, Jetpack Compose, compile SDK 37, `minSdk` 26 (24 for `:glass`, `:qr` and `:store`). README.md says what each one gives and which Mac kit it mirrors.

@~/.claude/project-layout.md

## Build and test
```zsh
export JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH=/opt/homebrew/opt/openjdk@21/bin:$PATH
quiet ./gradlew -q assembleDebug testDebugUnitTest lintDebug
# On the test phone (Pixel 7 Pro, unlocked, on Wi-Fi), never the daily one:
ANDROID_SERIAL=<serial> quiet ./gradlew -q connectedDebugAndroidTest
```

## Rules
- Apps use this folder through a composite build: a change reaches them at their next build. Keep the API stable and additive, and build the apps that use the module you changed.
- Shared settings (SDK, JVM, lint, version) are in the root `build.gradle.kts`; dependency versions in `gradle/libs.versions.toml`. Raising one raises it in every app.
- `ReleaseVersion` follows DownloadKit's rules and test cases: change both together.
- What Android does differently from the JVM (Keystore, ICU regular expressions, HttpURLConnection, ImageDecoder) is tested in `androidTest`.
- A new module needs no app permission it doesn't use itself, and no dependency Android already covers.
