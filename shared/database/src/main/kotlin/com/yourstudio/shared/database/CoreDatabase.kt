package com.yourstudio.shared.database

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "favorite_tools")
data class FavoriteToolEntity(@PrimaryKey val toolId: String, val addedAt: Long)

@Entity(tableName = "recent_tools")
data class RecentToolEntity(@PrimaryKey val toolId: String, val lastUsedAt: Long, val useCount: Int)

/**
 * A saved result from any tool. `payload` is tool-specific JSON so a history entry
 * can reopen the tool with the same inputs.
 */
@Entity(tableName = "history_entries", indices = [Index("toolId"), Index("createdAt")])
data class HistoryEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val toolId: String,
    val summary: String,
    val detail: String,
    val payload: String,
    val createdAt: Long,
)

@Dao
interface ToolUsageDao {
    @Query("SELECT * FROM favorite_tools ORDER BY addedAt DESC")
    fun favorites(): Flow<List<FavoriteToolEntity>>

    @Upsert suspend fun addFavorite(entity: FavoriteToolEntity)

    @Query("DELETE FROM favorite_tools WHERE toolId = :toolId")
    suspend fun removeFavorite(toolId: String)

    @Query("SELECT * FROM recent_tools ORDER BY lastUsedAt DESC LIMIT :limit")
    fun recents(limit: Int): Flow<List<RecentToolEntity>>

    @Query("SELECT * FROM recent_tools WHERE toolId = :toolId")
    suspend fun recent(toolId: String): RecentToolEntity?

    @Upsert suspend fun upsertRecent(entity: RecentToolEntity)

    @Transaction
    suspend fun markUsed(toolId: String, now: Long) {
        val existing = recent(toolId)
        upsertRecent(RecentToolEntity(toolId, now, (existing?.useCount ?: 0) + 1))
    }

    @Query("DELETE FROM recent_tools") suspend fun clearRecents()
    @Query("DELETE FROM favorite_tools") suspend fun clearFavorites()
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history_entries ORDER BY createdAt DESC, id DESC")
    fun all(): Flow<List<HistoryEntryEntity>>

    @Query("SELECT * FROM history_entries WHERE toolId = :toolId ORDER BY createdAt DESC, id DESC")
    fun forTool(toolId: String): Flow<List<HistoryEntryEntity>>

    @Query("SELECT * FROM history_entries WHERE id = :id")
    suspend fun byId(id: Long): HistoryEntryEntity?

    @Query("SELECT * FROM history_entries WHERE toolId = :toolId AND payload = :payload LIMIT 1")
    suspend fun findDuplicate(toolId: String, payload: String): HistoryEntryEntity?

    @Insert suspend fun insert(entity: HistoryEntryEntity): Long

    @Query("UPDATE history_entries SET createdAt = :createdAt WHERE id = :id")
    suspend fun touch(id: Long, createdAt: Long)

    @Query("DELETE FROM history_entries WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM history_entries WHERE toolId = :toolId") suspend fun clearTool(toolId: String)
    @Query("DELETE FROM history_entries") suspend fun clearAll()
}

/**
 * Favourites, recents and history: the data every app in the portfolio shares.
 * Each app also has its own feature database for tool records.
 * Version 1. Add a Migration + bump the version for every schema change; never use
 * destructive migration (that would silently discard user data).
 */
@Database(
    entities = [FavoriteToolEntity::class, RecentToolEntity::class, HistoryEntryEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class CoreDatabase : RoomDatabase() {
    abstract fun toolUsageDao(): ToolUsageDao
    abstract fun historyDao(): HistoryDao

    companion object {
        const val NAME = "core.db"
        val MIGRATIONS = arrayOf<androidx.room.migration.Migration>()
    }
}
