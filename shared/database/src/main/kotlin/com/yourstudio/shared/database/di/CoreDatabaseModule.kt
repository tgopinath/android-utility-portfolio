package com.yourstudio.shared.database.di

import android.content.Context
import androidx.room.Room
import com.yourstudio.shared.database.CoreDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object CoreDatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): CoreDatabase =
        Room.databaseBuilder(context, CoreDatabase::class.java, CoreDatabase.NAME)
            .addMigrations(*CoreDatabase.MIGRATIONS)
            .build()

    @Provides fun toolUsageDao(db: CoreDatabase) = db.toolUsageDao()
    @Provides fun historyDao(db: CoreDatabase) = db.historyDao()
}
