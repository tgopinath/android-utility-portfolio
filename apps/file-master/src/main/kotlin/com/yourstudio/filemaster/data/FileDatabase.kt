package com.yourstudio.filemaster.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** OCR results and speech transcripts the user chose to save. */
@Entity(tableName = "saved_texts")
data class SavedTextEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** "ocr" or "speech". */
    val kind: String,
    val title: String,
    val text: String,
    /** BCP-47 tag or script name used, for the record. */
    val language: String = "",
    val at: Long,
)

/** Folders the user granted through the system folder picker (File Manager and Duplicate Finder roots). */
@Entity(tableName = "folders")
data class FolderEntity(@PrimaryKey val uri: String, val name: String, val addedAt: Long)

@Dao
interface FileDao {
    @Upsert suspend fun upsertText(t: SavedTextEntity): Long
    @Query("SELECT * FROM saved_texts WHERE kind = :kind ORDER BY at DESC") fun texts(kind: String): Flow<List<SavedTextEntity>>
    @Query("DELETE FROM saved_texts WHERE id = :id") suspend fun deleteText(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addFolder(f: FolderEntity)
    @Query("SELECT * FROM folders ORDER BY name COLLATE NOCASE") fun folders(): Flow<List<FolderEntity>>
    @Query("SELECT * FROM folders") suspend fun allFolders(): List<FolderEntity>
    @Query("DELETE FROM folders WHERE uri = :uri") suspend fun removeFolder(uri: String)
}

@Database(entities = [SavedTextEntity::class, FolderEntity::class], version = 1, exportSchema = true)
abstract class FileDatabase : RoomDatabase() {
    abstract fun dao(): FileDao
    companion object { const val NAME = "file_master.db" }
}
