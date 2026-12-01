package com.yourstudio.calculatorhub.di

import androidx.compose.ui.graphics.Color
import com.yourstudio.calculatorhub.BuildConfig
import com.yourstudio.calculatorhub.tools.CalculatorHubTools
import com.yourstudio.calculatorhub.tools.CalculatorHubContent
import com.yourstudio.shared.ads.AdsConfig
import com.yourstudio.shared.commonui.ToolContentProvider
import com.yourstudio.shared.core.AppInfo
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import android.content.Context
import androidx.room.Room
import com.yourstudio.calculatorhub.data.CalculatorHubDatabase
import com.yourstudio.calculatorhub.data.CalculatorHubEraser
import com.yourstudio.calculatorhub.data.ExchangeRateProvider
import com.yourstudio.calculatorhub.data.FrankfurterProvider
import com.yourstudio.shared.commonui.AppDataEraser
import dagger.Binds
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun appInfo(): AppInfo = AppInfo(
        appName = "Calculator Hub",
        tagline = "Everyday calculators, all in one place",
        logo = CalculatorHubTools.LOGO,
        brandColor = Color(0xFF315EF7),
        categories = CalculatorHubTools.categories,
        tools = CalculatorHubTools.all,
        onboardingPoints = listOf(
            "15 calculators: EMI, GST, salary, age, BMI, unit and currency conversion and more",
            "Works offline — no sign-up (currency rates need the internet to update)",
            "Save results to History and star your favourite tools",
        ),
        privacyPolicyUrl = BuildConfig.PRIVACY_POLICY_URL.ifBlank { null },
        contactEmail = BuildConfig.CONTACT_EMAIL.ifBlank { null },
        packageName = BuildConfig.APPLICATION_ID,
        versionName = BuildConfig.VERSION_NAME,
    )

    @Provides @Singleton fun tools(): ToolContentProvider = CalculatorHubContent

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): CalculatorHubDatabase =
        Room.databaseBuilder(context, CalculatorHubDatabase::class.java, CalculatorHubDatabase.NAME).build()

    @Provides fun currencyDao(db: CalculatorHubDatabase) = db.currency()

    @Provides
    @Singleton
    fun adsConfig(): AdsConfig =
        if (BuildConfig.USE_TEST_ADS) AdsConfig.Test
        else AdsConfig.fromBuildConfig(BuildConfig.ADMOB_BANNER_ID, BuildConfig.ADMOB_INTERSTITIAL_ID, BuildConfig.ADMOB_REWARDED_ID, BuildConfig.ADMOB_NATIVE_ID)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AppBindings {
    @Binds abstract fun eraser(impl: CalculatorHubEraser): AppDataEraser
    @Binds abstract fun rates(impl: FrankfurterProvider): ExchangeRateProvider
}
