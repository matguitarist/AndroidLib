plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "io.github.matguitarist.androidlib.qr"
    defaultConfig.minSdk = 24
    defaultConfig.consumerProguardFiles("consumer-rules.pro")
}

dependencies {
    implementation(libs.play.services.code.scanner)
    implementation(libs.coroutines.android)
}
