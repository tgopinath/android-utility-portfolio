package com.yourstudio.lifeorganizer.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes WHERE archived = :archived ORDER BY pinned DESC, updatedAt DESC")
    fun notes(archived: Boolean): Flow<List<NoteEntity>>
    @Query("SELECT * FROM notes WHERE id = :id") suspend fun get(id: Long): NoteEntity?
    @Query("SELECT DISTINCT category FROM notes WHERE category != '' ORDER BY category COLLATE NOCASE") fun categories(): Flow<List<String>>
    @Insert suspend fun insert(n: NoteEntity): Long
    @Query("SELECT * FROM notes") suspend fun allNotes(): List<NoteEntity>
    @Insert suspend fun insertAll(n: List<NoteEntity>)
    @Update suspend fun update(n: NoteEntity)
    @Query("DELETE FROM notes WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM notes") suspend fun clear()
}

@Dao
interface StickyDao {
    @Query("SELECT * FROM sticky_notes ORDER BY pinned DESC, updatedAt DESC") fun all(): Flow<List<StickyNoteEntity>>
    @Query("SELECT * FROM sticky_notes ORDER BY pinned DESC, updatedAt DESC LIMIT :limit") suspend fun top(limit: Int): List<StickyNoteEntity>
    @Upsert suspend fun upsert(n: StickyNoteEntity): Long
    @Query("DELETE FROM sticky_notes WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM sticky_notes") suspend fun clear()
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY done, CASE WHEN dueDate IS NULL THEN 1 ELSE 0 END, dueDate, priority DESC, createdAt DESC")
    fun all(): Flow<List<TaskEntity>>
    @Query("SELECT DISTINCT category FROM tasks WHERE category != '' ORDER BY category COLLATE NOCASE") fun categories(): Flow<List<String>>
    @Upsert suspend fun upsert(t: TaskEntity): Long
    @Query("DELETE FROM tasks WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM tasks WHERE done = 1") suspend fun clearCompleted()
    @Query("DELETE FROM tasks") suspend fun clear()
}

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits WHERE archived = 0 ORDER BY id") fun habits(): Flow<List<HabitEntity>>
    @Query("SELECT * FROM habit_checks") fun checks(): Flow<List<HabitCheckEntity>>
    @Insert suspend fun insert(h: HabitEntity): Long
    @Update suspend fun update(h: HabitEntity)
    @Query("DELETE FROM habits WHERE id = :id") suspend fun delete(id: Long)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun check(c: HabitCheckEntity)
    @Delete suspend fun uncheck(c: HabitCheckEntity)
    @Query("DELETE FROM habits") suspend fun clear()
}

@Dao
interface PlannerDao {
    @Query("SELECT * FROM planner_blocks WHERE date = :date ORDER BY start") fun blocks(date: String): Flow<List<PlannerBlockEntity>>
    @Query("SELECT * FROM planner_goals WHERE date = :date ORDER BY id") fun goals(date: String): Flow<List<PlannerGoalEntity>>
    @Query("SELECT name FROM planner_categories ORDER BY name COLLATE NOCASE") fun categories(): Flow<List<String>>
    @Upsert suspend fun upsertBlock(b: PlannerBlockEntity)
    @Query("DELETE FROM planner_blocks WHERE id = :id") suspend fun deleteBlock(id: Long)
    @Upsert suspend fun upsertGoal(g: PlannerGoalEntity)
    @Query("DELETE FROM planner_goals WHERE id = :id") suspend fun deleteGoal(id: Long)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addCategory(c: PlannerCategoryEntity)
    @Query("DELETE FROM planner_categories WHERE name = :name") suspend fun deleteCategory(name: String)
    @Query("DELETE FROM planner_blocks") suspend fun clearBlocks()
    @Query("DELETE FROM planner_goals") suspend fun clearGoals()
    @Query("DELETE FROM planner_categories") suspend fun clearCategories()
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY done, startAt") fun all(): Flow<List<ReminderEntity>>
    @Query("SELECT * FROM reminders WHERE done = 0") suspend fun active(): List<ReminderEntity>
    @Query("SELECT * FROM reminders WHERE id = :id") suspend fun get(id: Long): ReminderEntity?
    @Upsert suspend fun upsert(r: ReminderEntity): Long
    @Query("DELETE FROM reminders WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM reminders") suspend fun clear()
}

@Dao
interface ShoppingDao {
    @Query("SELECT * FROM shopping_lists ORDER BY createdAt DESC") fun lists(): Flow<List<ShoppingListEntity>>
    @Query("SELECT * FROM shopping_items WHERE listId = :listId ORDER BY purchased, id") fun items(listId: Long): Flow<List<ShoppingItemEntity>>
    @Query("SELECT * FROM shopping_items") fun allItems(): Flow<List<ShoppingItemEntity>>
    @Insert suspend fun insertList(l: ShoppingListEntity): Long
    @Update suspend fun updateList(l: ShoppingListEntity)
    @Query("DELETE FROM shopping_lists WHERE id = :id") suspend fun deleteList(id: Long)
    @Upsert suspend fun upsertItem(i: ShoppingItemEntity)
    @Query("DELETE FROM shopping_items WHERE id = :id") suspend fun deleteItem(id: Long)
    @Query("DELETE FROM shopping_lists") suspend fun clear()
}

@Dao
interface GroceryDao {
    @Query("SELECT * FROM grocery_items ORDER BY checked, name COLLATE NOCASE") fun items(): Flow<List<GroceryItemEntity>>
    @Query("SELECT * FROM grocery_staples ORDER BY timesAdded DESC, name COLLATE NOCASE") fun staples(): Flow<List<GroceryStapleEntity>>
    @Query("SELECT * FROM grocery_categories ORDER BY position, name") fun categories(): Flow<List<GroceryCategoryEntity>>
    @Query("SELECT COUNT(*) FROM grocery_categories") suspend fun categoryCount(): Int
    @Upsert suspend fun upsertItem(i: GroceryItemEntity)
    @Query("DELETE FROM grocery_items WHERE id = :id") suspend fun deleteItem(id: Long)
    @Query("DELETE FROM grocery_items WHERE checked = 1") suspend fun clearChecked()
    @Query("SELECT * FROM grocery_staples WHERE name = :name COLLATE NOCASE") suspend fun staple(name: String): GroceryStapleEntity?
    @Upsert suspend fun upsertStaple(s: GroceryStapleEntity)
    @Query("DELETE FROM grocery_staples WHERE name = :name") suspend fun deleteStaple(name: String)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addCategories(c: List<GroceryCategoryEntity>)
    @Query("DELETE FROM grocery_categories WHERE name = :name") suspend fun deleteCategory(name: String)
    @Query("UPDATE grocery_items SET category = :to WHERE category = :from") suspend fun moveCategory(from: String, to: String)
    @Query("DELETE FROM grocery_items") suspend fun clearItems()
    @Query("DELETE FROM grocery_staples") suspend fun clearStaples()
    @Query("DELETE FROM grocery_categories") suspend fun clearCategories()

    /** Adds an item and remembers it as a frequently bought staple. */
    @Transaction
    suspend fun addItem(name: String, category: String) {
        upsertItem(GroceryItemEntity(name = name, category = category))
        val s = staple(name)
        upsertStaple(GroceryStapleEntity(s?.name ?: name, category, (s?.timesAdded ?: 0) + 1))
    }
}

@Dao
interface ClipDao {
    @Query("SELECT * FROM clips ORDER BY favorite DESC, createdAt DESC") fun all(): Flow<List<ClipEntity>>
    @Query("SELECT * FROM clips WHERE text = :text") suspend fun byText(text: String): ClipEntity?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(c: ClipEntity): Long
    @Update suspend fun update(c: ClipEntity)
    @Query("DELETE FROM clips WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM clips WHERE favorite = 0") suspend fun clearNonFavorites()
    @Query("DELETE FROM clips") suspend fun clear()
}

@Dao
interface ScanDao {
    @Query("SELECT * FROM scans ORDER BY createdAt DESC") fun all(): Flow<List<ScanEntity>>
    @Insert suspend fun insert(s: ScanEntity): Long
    @Query("DELETE FROM scans WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM scans") suspend fun clear()
}

@Dao
interface FileDao {
    @Query("SELECT * FROM voice_notes ORDER BY createdAt DESC") fun voiceNotes(): Flow<List<VoiceNoteEntity>>
    @Query("SELECT * FROM voice_notes") suspend fun allVoiceNotes(): List<VoiceNoteEntity>
    @Insert suspend fun insertVoice(v: VoiceNoteEntity): Long
    @Update suspend fun updateVoice(v: VoiceNoteEntity)
    @Query("DELETE FROM voice_notes WHERE id = :id") suspend fun deleteVoice(id: Long)
    @Query("SELECT * FROM documents ORDER BY createdAt DESC") fun documents(): Flow<List<DocumentEntity>>
    @Query("SELECT * FROM documents") suspend fun allDocuments(): List<DocumentEntity>
    @Insert suspend fun insertDocument(d: DocumentEntity): Long
    @Update suspend fun updateDocument(d: DocumentEntity)
    @Query("DELETE FROM documents WHERE id = :id") suspend fun deleteDocument(id: Long)
    @Query("DELETE FROM voice_notes") suspend fun clearVoice()
    @Query("DELETE FROM documents") suspend fun clearDocuments()
}
