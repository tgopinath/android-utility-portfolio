package com.yourstudio.shared.commonui.di

import com.yourstudio.shared.commonui.AppDataEraser
import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class CommonUiModule {
    @BindsOptionalOf abstract fun appDataEraser(): AppDataEraser
}
