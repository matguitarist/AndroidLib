plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "io.github.matguitarist.androidlib.discovery"
    defaultConfig.minSdk = 26
}

dependencies {
    implementation(libs.coroutines.android)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
