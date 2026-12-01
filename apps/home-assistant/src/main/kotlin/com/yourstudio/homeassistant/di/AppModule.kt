package com.yourstudio.homeassistant.di

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cottage
import androidx.compose.ui.graphics.Color
import androidx.room.Room
import com.yourstudio.homeassistant.BuildConfig
import com.yourstudio.homeassistant.data.HomeDatabase
import com.yourstudio.homeassistant.data.HomeEraser
import com.yourstudio.homeassistant.tools.HomeContent
import com.yourstudio.homeassistant.tools.HomeTools
import com.yourstudio.shared.ads.AdsConfig
import com.yourstudio.shared.commonui.AppDataEraser
import com.yourstudio.shared.commonui.ToolContentProvider
import com.yourstudio.shared.core.AppInfo
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun appInfo(): AppInfo = AppInfo(
        appName = "Home & Daily",
        tagline = "Reminders and helpers for home and daily routines",
        logo = Icons.Outlined.Cottage,
        brandColor = Color(0xFF2F7D4F),
        categories = HomeTools.categories,
        tools = HomeTools.all,
        onboardingPoints = listOf(
            "Water, medicine and plant reminders",
            "Kitchen converter, recipe scaler and home inventory",
            "Laundry timers, parking spot, warranties and return deadlines",
        ),
        privacyPolicyUrl = BuildConfig.PRIVACY_POLICY_URL.ifBlank { null },
        contactEmail = BuildConfig.CONTACT_EMAIL.ifBlank { null },
        packageName = BuildConfig.APPLICATION_ID,
        versionName = BuildConfig.VERSION_NAME,
        usesNotifications = true,
    )

    @Provides @Singleton fun tools(): ToolContentProvider = HomeContent


    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): HomeDatabase =
        Room.databaseBuilder(context, HomeDatabase::class.java, HomeDatabase.NAME).build()

    @Provides
    @Singleton
    fun adsConfig(): AdsConfig =
        if (BuildConfig.USE_TEST_ADS) AdsConfig.Test
        else AdsConfig.fromBuildConfig(BuildConfig.ADMOB_BANNER_ID, BuildConfig.ADMOB_INTERSTITIAL_ID, BuildConfig.ADMOB_REWARDED_ID, BuildConfig.ADMOB_NATIVE_ID)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AppBindings {
    @Binds abstract fun eraser(impl: HomeEraser): AppDataEraser
}
