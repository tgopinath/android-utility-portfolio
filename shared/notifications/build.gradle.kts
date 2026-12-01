plugins {
    alias(libs.plugins.portfolio.android.library)
    alias(libs.plugins.portfolio.android.compose)
    alias(libs.plugins.portfolio.hilt)
}

android { namespace = "com.yourstudio.shared.notifications" }

dependencies {
    api(project(":shared:design-system"))
    api(libs.androidx.work.runtime)
    implementation(libs.androidx.activity.compose)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.work.testing)
}
