package com.yourstudio.lifeorganizer.data

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.yourstudio.lifeorganizer.widget.StickyNotesWidget
import com.yourstudio.shared.commonui.AppDataEraser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LifeEraser @Inject constructor(
    private val db: LifeDatabase,
    private val files: FileStore,
    private val sync: NotesSyncRepository,
    @ApplicationContext private val context: Context,
) : AppDataEraser {
    override suspend fun eraseAll() = withContext(Dispatchers.IO) {
        db.clearAllTables()
        files.deleteAll()
        sync.disable() // forget the sync code here; notes already on the server stay for the other phones
        StickyNotesWidget().updateAll(context)
    }
}
