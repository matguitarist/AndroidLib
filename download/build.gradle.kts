plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "io.github.matguitarist.androidlib.download"
    defaultConfig.minSdk = 26
}

dependencies {
    implementation(libs.coroutines.android)
    testImplementation(libs.json)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
