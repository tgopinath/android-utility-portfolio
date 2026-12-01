plugins {
    alias(libs.plugins.portfolio.android.library)
    alias(libs.plugins.portfolio.android.compose)
}

android { namespace = "com.yourstudio.shared.core" }

dependencies {
    api(libs.kotlinx.coroutines.android)
}
