package com.yourstudio.shared.database

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ToolUsageRepository @Inject constructor(private val dao: ToolUsageDao) {
    val favoriteIds: Flow<List<String>> = dao.favorites().map { list -> list.map { it.toolId } }
    fun recentIds(limit: Int = 8): Flow<List<String>> = dao.recents(limit).map { list -> list.map { it.toolId } }

    suspend fun setFavorite(toolId: String, favorite: Boolean) {
        if (favorite) dao.addFavorite(FavoriteToolEntity(toolId, System.currentTimeMillis())) else dao.removeFavorite(toolId)
    }

    suspend fun markUsed(toolId: String) = dao.markUsed(toolId, System.currentTimeMillis())
    suspend fun clearRecents() = dao.clearRecents()
    suspend fun clearAll() { dao.clearRecents(); dao.clearFavorites() }
}

@Singleton
class HistoryRepository @Inject constructor(private val dao: HistoryDao) {
    val all: Flow<List<HistoryEntryEntity>> = dao.all()
    fun forTool(toolId: String) = dao.forTool(toolId)
    suspend fun get(id: Long) = dao.byId(id)

    /**
     * Saves a result. Saving the same inputs again moves the existing entry to the top
     * instead of creating a duplicate. Returns the entry id.
     */
    suspend fun save(toolId: String, summary: String, detail: String, payload: String): Long {
        val now = System.currentTimeMillis()
        dao.findDuplicate(toolId, payload)?.let { dao.touch(it.id, now); return it.id }
        return dao.insert(HistoryEntryEntity(toolId = toolId, summary = summary, detail = detail, payload = payload, createdAt = now))
    }

    suspend fun delete(id: Long) = dao.delete(id)
    suspend fun clearTool(toolId: String) = dao.clearTool(toolId)
    suspend fun clearAll() = dao.clearAll()
}
