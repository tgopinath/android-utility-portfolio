plugins {
    alias(libs.plugins.portfolio.android.application)
    alias(libs.plugins.portfolio.android.compose)
    alias(libs.plugins.portfolio.hilt)
    alias(libs.plugins.portfolio.room)
}

// Firebase is wired only when you drop this app's google-services.json in this folder.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
}

val appKey = "filemaster"
fun prop(name: String): String = (findProperty(name) as String?).orEmpty()

android {
    namespace = "com.yourstudio.filemaster"
    defaultConfig {
        applicationId = "${prop("portfolio.appIdPrefix").ifBlank { "com.yourstudio" }}.$appKey"
        versionCode = 2
        versionName = "1.1.0"
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            // Signing is configured only when the keystore properties exist (see documentation/play-store-release.md).
            val store = prop("release.storeFile")
            if (store.isNotBlank()) {
                signingConfig = signingConfigs.create("release") {
                    storeFile = file(store)
                    storePassword = prop("release.storePassword")
                    keyAlias = prop("release.keyAlias")
                    keyPassword = prop("release.keyPassword")
                }
            }
        }
    }
}

dependencies {
    implementation(project(":shared:common-ui"))
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.pdfbox.android)
    implementation(libs.play.services.nearby)
    implementation(libs.zip4j)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.documentfile)
    implementation(libs.zxing.core)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.text.recognition.devanagari)
    implementation(libs.mlkit.text.recognition.chinese)
    implementation(libs.mlkit.text.recognition.japanese)
    implementation(libs.mlkit.text.recognition.korean)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.androidx.test.core)
}
