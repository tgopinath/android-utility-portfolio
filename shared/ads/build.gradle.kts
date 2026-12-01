plugins {
    alias(libs.plugins.portfolio.android.library)
    alias(libs.plugins.portfolio.android.compose)
    alias(libs.plugins.portfolio.hilt)
}

android { namespace = "com.yourstudio.shared.ads" }

dependencies {
    api(project(":shared:design-system"))
    implementation(project(":shared:preferences"))
    implementation(libs.play.services.ads)
    implementation(libs.ump)
    implementation(libs.androidx.lifecycle.runtime.compose)
}
