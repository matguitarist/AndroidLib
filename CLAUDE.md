# AndroidLib

Shared Android Library modules (`:shell`, `:glass`) for personal Android apps (Orchard and future Liquid Glass / Android apps). Kotlin, Jetpack Compose, min SDK 33, compile SDK 37.

@~/.claude/project-layout.md

## Build and test
```zsh
export JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH=/opt/homebrew/opt/openjdk@21/bin:$PATH
./gradlew -q :shell:assembleDebug :glass:assembleDebug :shell:testDebugUnitTest :glass:testDebugUnitTest
```
