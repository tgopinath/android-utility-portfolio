plugins {
    alias(libs.plugins.portfolio.android.library)
    alias(libs.plugins.portfolio.hilt)
    alias(libs.plugins.portfolio.room)
}

android { namespace = "com.yourstudio.shared.database" }

dependencies {
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
