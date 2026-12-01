plugins {
    alias(libs.plugins.portfolio.android.library)
    alias(libs.plugins.portfolio.android.compose)
    alias(libs.plugins.portfolio.hilt)
}

android { namespace = "com.yourstudio.shared.commonui" }

dependencies {
    api(project(":shared:design-system"))
    api(project(":shared:preferences"))
    api(project(":shared:database"))
    api(project(":shared:notifications"))
    api(project(":shared:ads"))
    api(project(":shared:analytics"))
    api(libs.androidx.activity.compose)
    api(libs.androidx.navigation.compose)
    api(libs.androidx.hilt.navigation.compose)
    api(libs.androidx.lifecycle.runtime.compose)
    api(libs.androidx.lifecycle.viewmodel.compose)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
