plugins {
    alias(libs.plugins.portfolio.android.library)
    alias(libs.plugins.portfolio.android.compose)
}

android { namespace = "com.yourstudio.shared.designsystem" }

dependencies {
    api(project(":shared:core"))
    api(libs.androidx.core.ktx)
}
