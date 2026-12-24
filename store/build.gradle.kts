plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "io.github.matguitarist.androidlib.store"
    defaultConfig.minSdk = 24
}

dependencies {
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
