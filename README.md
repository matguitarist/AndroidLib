# AndroidLib

Shared Android Library modules (Kotlin, Jetpack Compose, Android 13+ / minSdk 33) used across personal Android apps via Gradle composite builds.

## Modules
- `:shell` (`io.github.matguitarist.androidlib.shell`):
  - `AppLock`: zero-dependency biometric / device screen lock prompt (`BiometricPrompt`, API 33+, re-entry safe).
  - `AppLanguage`: System / English / Français per-app language model for Android 13+ `LocaleManager`.
  - `AutoBackup` & `BackupFolder`: SAF persistable folder picker and weekly backup retention/pruning.
- `:glass` (`io.github.matguitarist.androidlib.glass`):
  - `GlassPlatter`, `GlassLens`, `GlassBlur`, `GlassStrength`: Liquid Glass AGSL refraction + tilt-lit specular rim + off-main LRU-cached blur.
  - `ContinuousShape` (`ContinuousRoundedShape`, `ContinuousCornerShape`, `HasCornerRadius`, `continuousPath`) and `MaskClip` (`Modifier.maskClip`).
  - `WallpaperCopy`, `wallpaperCrop`, `WallpaperZoom`, `TiltLight`.

## Usage (Gradle composite build)
In your app's `settings.gradle.kts`:
```kotlin
includeBuild("../../AndroidLib")
```
In `app/build.gradle.kts`:
```kotlin
implementation("io.github.matguitarist.androidlib:shell:0.1.0")
implementation("io.github.matguitarist.androidlib:glass:0.1.0")
```

## Build & test
```zsh
export JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH=/opt/homebrew/opt/openjdk@21/bin:$PATH
./gradlew -q :shell:testDebugUnitTest :glass:testDebugUnitTest
```
