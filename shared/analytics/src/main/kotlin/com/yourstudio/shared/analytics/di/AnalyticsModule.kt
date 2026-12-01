package com.yourstudio.shared.analytics.di

import com.yourstudio.shared.analytics.Analytics
import com.yourstudio.shared.analytics.CrashReporter
import com.yourstudio.shared.analytics.FirebaseTelemetry
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class AnalyticsModule {
    @Binds abstract fun analytics(impl: FirebaseTelemetry): Analytics
    @Binds abstract fun crashReporter(impl: FirebaseTelemetry): CrashReporter
}
