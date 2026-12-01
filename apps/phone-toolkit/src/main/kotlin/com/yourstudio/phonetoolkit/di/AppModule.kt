package com.yourstudio.phonetoolkit.di

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.ui.graphics.Color
import androidx.room.Room
import com.yourstudio.phonetoolkit.BuildConfig
import com.yourstudio.phonetoolkit.data.PhoneDatabase
import com.yourstudio.phonetoolkit.data.PhoneEraser
import com.yourstudio.phonetoolkit.speed.CloudflareSpeedTest
import com.yourstudio.phonetoolkit.speed.SpeedTestProvider
import com.yourstudio.phonetoolkit.tools.PhoneToolkitContent
import com.yourstudio.phonetoolkit.tools.PhoneToolkitTools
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
        appName = "Phone Toolkit",
        tagline = "Everyday tools for your Android phone",
        logo = Icons.Outlined.PhoneAndroid,
        brandColor = Color(0xFF0B7285),
        categories = PhoneToolkitTools.categories,
        tools = PhoneToolkitTools.all,
        onboardingPoints = listOf(
            "Speed test, Wi-Fi analyzer and data usage",
            "Battery, storage, screen time and device details",
            "Flashlight, magnifier, level, compass, sound meter and more",
        ),
        privacyPolicyUrl = BuildConfig.PRIVACY_POLICY_URL.ifBlank { null },
        contactEmail = BuildConfig.CONTACT_EMAIL.ifBlank { null },
        packageName = BuildConfig.APPLICATION_ID,
        versionName = BuildConfig.VERSION_NAME,
        usesNotifications = false,
    )

    @Provides @Singleton fun tools(): ToolContentProvider = PhoneToolkitContent

    /** Swap the speed-test backend here (see documentation/api-integrations.md). */
    @Provides @Singleton fun speedTest(): SpeedTestProvider = CloudflareSpeedTest()

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): PhoneDatabase =
        Room.databaseBuilder(context, PhoneDatabase::class.java, PhoneDatabase.NAME).build()

    @Provides
    @Singleton
    fun adsConfig(): AdsConfig =
        if (BuildConfig.USE_TEST_ADS) AdsConfig.Test
        else AdsConfig.fromBuildConfig(BuildConfig.ADMOB_BANNER_ID, BuildConfig.ADMOB_INTERSTITIAL_ID, BuildConfig.ADMOB_REWARDED_ID, BuildConfig.ADMOB_NATIVE_ID)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AppBindings {
    @Binds abstract fun eraser(impl: PhoneEraser): AppDataEraser
}
