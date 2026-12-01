package com.yourstudio.lifeorganizer.di

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.ui.graphics.Color
import androidx.room.Room
import com.yourstudio.lifeorganizer.BuildConfig
import com.yourstudio.lifeorganizer.data.LifeDatabase
import com.yourstudio.lifeorganizer.data.LifeEraser
import com.yourstudio.lifeorganizer.tools.LifeOrganizerContent
import com.yourstudio.lifeorganizer.tools.LifeOrganizerTools
import com.yourstudio.shared.ads.AdsConfig
import com.yourstudio.shared.commonui.AppDataEraser
import com.yourstudio.shared.commonui.ToolContentProvider
import com.yourstudio.shared.core.AppInfo
import com.yourstudio.shared.core.OpenSourceNotice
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
        appName = "Life Organizer",
        tagline = "Notes, tasks, habits and reminders in one calm place",
        logo = Icons.Outlined.EventNote,
        brandColor = Color(0xFF6D4AE8),
        categories = LifeOrganizerTools.categories,
        tools = LifeOrganizerTools.all,
        onboardingPoints = listOf(
            "Notes, to-dos, habits, a day planner and reminders",
            "QR codes, document scanning and voice notes",
            "Everything stays on your phone — no account",
        ),
        privacyPolicyUrl = BuildConfig.PRIVACY_POLICY_URL.ifBlank { null },
        contactEmail = BuildConfig.CONTACT_EMAIL.ifBlank { null },
        packageName = BuildConfig.APPLICATION_ID,
        versionName = BuildConfig.VERSION_NAME,
        usesNotifications = true,
        openSourceNotices = listOf(OpenSourceNotice.ZXING),
    )

    @Provides @Singleton fun tools(): ToolContentProvider = LifeOrganizerContent

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): LifeDatabase =
        Room.databaseBuilder(context, LifeDatabase::class.java, LifeDatabase.NAME).build()

    @Provides
    @Singleton
    fun adsConfig(): AdsConfig =
        if (BuildConfig.USE_TEST_ADS) AdsConfig.Test
        else AdsConfig.fromBuildConfig(BuildConfig.ADMOB_BANNER_ID, BuildConfig.ADMOB_INTERSTITIAL_ID, BuildConfig.ADMOB_REWARDED_ID, BuildConfig.ADMOB_NATIVE_ID)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AppBindings {
    @Binds abstract fun eraser(impl: LifeEraser): AppDataEraser
}
