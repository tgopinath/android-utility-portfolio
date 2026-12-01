plugins {
    alias(libs.plugins.portfolio.android.library)
    alias(libs.plugins.portfolio.hilt)
}

android { namespace = "com.yourstudio.shared.preferences" }

dependencies {
    api(project(":shared:design-system")) // ThemeMode
    api(libs.androidx.datastore.preferences)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
