package com.yourstudio.timetools.di

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.ui.graphics.Color
import androidx.room.Room
import com.yourstudio.timetools.BuildConfig
import com.yourstudio.timetools.data.TimeDatabase
import com.yourstudio.timetools.data.TimeEraser
import com.yourstudio.timetools.tools.TimeToolsContent
import com.yourstudio.timetools.tools.TimeToolsTools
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
        appName = "Time Tools",
        tagline = "Clocks, alarms, timers and dates that matter",
        logo = Icons.Outlined.Schedule,
        brandColor = Color(0xFFD9480F),
        categories = TimeToolsTools.categories,
        tools = TimeToolsTools.all,
        onboardingPoints = listOf(
            "Alarms, timers, stopwatch, Pomodoro and world clock",
            "Birthdays, anniversaries, countdowns and a calendar",
            "Sleep, work-hours, travel and meeting planners",
        ),
        privacyPolicyUrl = BuildConfig.PRIVACY_POLICY_URL.ifBlank { null },
        contactEmail = BuildConfig.CONTACT_EMAIL.ifBlank { null },
        packageName = BuildConfig.APPLICATION_ID,
        versionName = BuildConfig.VERSION_NAME,
        usesNotifications = true,
    )

    @Provides @Singleton fun tools(): ToolContentProvider = TimeToolsContent

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): TimeDatabase =
        Room.databaseBuilder(context, TimeDatabase::class.java, TimeDatabase.NAME).build()

    @Provides
    @Singleton
    fun adsConfig(): AdsConfig =
        if (BuildConfig.USE_TEST_ADS) AdsConfig.Test
        else AdsConfig.fromBuildConfig(BuildConfig.ADMOB_BANNER_ID, BuildConfig.ADMOB_INTERSTITIAL_ID, BuildConfig.ADMOB_REWARDED_ID, BuildConfig.ADMOB_NATIVE_ID)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AppBindings {
    @Binds abstract fun eraser(impl: TimeEraser): AppDataEraser
}
