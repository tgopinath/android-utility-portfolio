plugins {
    alias(libs.plugins.portfolio.android.library)
    alias(libs.plugins.portfolio.hilt)
}

android { namespace = "com.yourstudio.shared.analytics" }

dependencies {
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.crashlytics)
    implementation(libs.kotlinx.coroutines.android)
}

dependencies {
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
