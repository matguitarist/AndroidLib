# AndroidLib

Shared Android Library modules (`:shell`, `:glass`, `:log`, `:qr`, `:markdown`, `:image`) for personal Android apps. Kotlin, Jetpack Compose, compile SDK 37 (`minSdk` 24–26 for shared modules, 33 for `:glass`).

@~/.claude/project-layout.md

## Build and test
```zsh
export JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH=/opt/homebrew/opt/openjdk@21/bin:$PATH
quiet ./gradlew -q :shell:assembleDebug :glass:assembleDebug :log:assembleDebug :qr:assembleDebug :markdown:assembleDebug :image:assembleDebug :shell:testDebugUnitTest :glass:testDebugUnitTest :log:testDebugUnitTest :qr:testDebugUnitTest :markdown:testDebugUnitTest :image:testDebugUnitTest
```
