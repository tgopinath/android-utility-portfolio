package com.yourstudio.lifeorganizer.data

import androidx.room.Database
import androidx.room.RoomDatabase

/** Version 1. Every schema change: bump the version and add a Migration. Never destructive. */
@Database(
    entities = [
        NoteEntity::class, StickyNoteEntity::class, TaskEntity::class, HabitEntity::class, HabitCheckEntity::class,
        PlannerBlockEntity::class, PlannerGoalEntity::class, PlannerCategoryEntity::class, ReminderEntity::class,
        ShoppingListEntity::class, ShoppingItemEntity::class, GroceryItemEntity::class, GroceryStapleEntity::class,
        GroceryCategoryEntity::class, ClipEntity::class, ScanEntity::class, VoiceNoteEntity::class, DocumentEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class LifeDatabase : RoomDatabase() {
    abstract fun notes(): NoteDao
    abstract fun sticky(): StickyDao
    abstract fun tasks(): TaskDao
    abstract fun habits(): HabitDao
    abstract fun planner(): PlannerDao
    abstract fun reminders(): ReminderDao
    abstract fun shopping(): ShoppingDao
    abstract fun grocery(): GroceryDao
    abstract fun clips(): ClipDao
    abstract fun scans(): ScanDao
    abstract fun files(): FileDao

    companion object { const val NAME = "life_organizer.db" }
}
