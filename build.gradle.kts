import com.android.build.api.dsl.LibraryExtension

plugins {
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

subprojects {
    group = "io.github.matguitarist.androidlib"
    version = "0.2.1"

    // What every module shares; a module's own file says its namespace, minSdk and dependencies.
    plugins.withId("com.android.library") {
        extensions.configure<LibraryExtension> {
            compileSdk = 37
            defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
            compileOptions.sourceCompatibility = JavaVersion.VERSION_21
            compileOptions.targetCompatibility = JavaVersion.VERSION_21
            testOptions.unitTests.isReturnDefaultValues = true
            // Versions move with the apps', not on their own: a newer one here would raise it in every app.
            lint.disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
        }
        dependencies.add("testImplementation", rootProject.libs.junit)
    }
}
