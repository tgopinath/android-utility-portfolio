package com.yourstudio.filemaster.di

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.ui.graphics.Color
import androidx.room.Room
import com.yourstudio.filemaster.BuildConfig
import com.yourstudio.filemaster.data.FileDatabase
import com.yourstudio.filemaster.data.FileEraser
import com.yourstudio.filemaster.tools.FileMasterContent
import com.yourstudio.filemaster.tools.FileMasterTools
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
        appName = "File Master",
        tagline = "PDF, image, file and text tools that work on your phone",
        logo = Icons.Outlined.FolderOpen,
        brandColor = Color(0xFFC2410C),
        categories = FileMasterTools.categories,
        tools = FileMasterTools.all,
        onboardingPoints = listOf(
            "Merge, split and convert PDFs and photos",
            "Compress and resize images, read text from photos",
            "Browse folders, find duplicates and open ZIP files",
        ),
        privacyPolicyUrl = BuildConfig.PRIVACY_POLICY_URL.ifBlank { null },
        contactEmail = BuildConfig.CONTACT_EMAIL.ifBlank { null },
        packageName = BuildConfig.APPLICATION_ID,
        versionName = BuildConfig.VERSION_NAME,
        usesNotifications = false,
        openSourceNotices = listOf(
            OpenSourceNotice("PdfBox-Android", "Copyright The Apache Software Foundation; Android port by Tom Roush", OpenSourceNotice.APACHE_2, "https://github.com/TomRoush/PdfBox-Android"),
            OpenSourceNotice("Bouncy Castle", "Copyright The Legion of the Bouncy Castle Inc.", "MIT License", "https://www.bouncycastle.org/licence.html"),
            OpenSourceNotice("zip4j", "Copyright Srikanth Reddy Lingala", OpenSourceNotice.APACHE_2, "https://github.com/srikanth-lingala/zip4j"),
            OpenSourceNotice.ZXING,
        ),
    )

    @Provides @Singleton fun tools(): ToolContentProvider = FileMasterContent


    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): FileDatabase =
        Room.databaseBuilder(context, FileDatabase::class.java, FileDatabase.NAME).build()

    @Provides
    @Singleton
    fun adsConfig(): AdsConfig =
        if (BuildConfig.USE_TEST_ADS) AdsConfig.Test
        else AdsConfig.fromBuildConfig(BuildConfig.ADMOB_BANNER_ID, BuildConfig.ADMOB_INTERSTITIAL_ID, BuildConfig.ADMOB_REWARDED_ID, BuildConfig.ADMOB_NATIVE_ID)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AppBindings {
    @Binds abstract fun eraser(impl: FileEraser): AppDataEraser
}
