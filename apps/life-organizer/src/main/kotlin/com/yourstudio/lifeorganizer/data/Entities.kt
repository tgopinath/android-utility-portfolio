package com.yourstudio.lifeorganizer.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Body uses the light markup described in domain/RichText.kt (**bold**, _italic_, # heading, - list, [ ] task). */
@Entity(tableName = "notes", indices = [Index("updatedAt")])
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String,
    val category: String = "",
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "sticky_notes")
data class StickyNoteEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val text: String, val color: Int, val pinned: Boolean = false, val updatedAt: Long)

@Entity(tableName = "tasks", indices = [Index("done"), Index("dueDate")])
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val notes: String = "",
    /** 0 low, 1 medium, 2 high */
    val priority: Int = 1,
    /** ISO date, or null for no due date */
    val dueDate: String? = null,
    val category: String = "",
    val done: Boolean = false,
    val completedAt: Long? = null,
    val createdAt: Long,
)

@Entity(tableName = "habits")
data class HabitEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val createdOn: String, val archived: Boolean = false)

@Entity(
    tableName = "habit_checks",
    primaryKeys = ["habitId", "date"],
    foreignKeys = [ForeignKey(entity = HabitEntity::class, parentColumns = ["id"], childColumns = ["habitId"], onDelete = ForeignKey.CASCADE)],
)
data class HabitCheckEntity(val habitId: Long, val date: String)

@Entity(tableName = "planner_blocks", indices = [Index("date")])
data class PlannerBlockEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    /** HH:mm */ val start: String,
    val end: String,
    val title: String,
    val category: String,
    val done: Boolean = false,
)

@Entity(tableName = "planner_goals", indices = [Index("date")])
data class PlannerGoalEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val date: String, val text: String, val done: Boolean = false)

@Entity(tableName = "planner_categories")
data class PlannerCategoryEntity(@PrimaryKey val name: String)

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val notes: String = "",
    /** ISO local date-time of the first occurrence */
    val startAt: String,
    /** Recurrence.encode() */
    val recurrence: String,
    val done: Boolean = false,
    val createdAt: Long,
)

@Entity(tableName = "shopping_lists")
data class ShoppingListEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val createdAt: Long)

@Entity(
    tableName = "shopping_items",
    indices = [Index("listId")],
    foreignKeys = [ForeignKey(entity = ShoppingListEntity::class, parentColumns = ["id"], childColumns = ["listId"], onDelete = ForeignKey.CASCADE)],
)
data class ShoppingItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val listId: Long,
    val name: String,
    val quantity: String = "1",
    /** Estimated price per unit, plain decimal string, or empty */
    val unitPrice: String = "",
    val purchased: Boolean = false,
)

@Entity(tableName = "grocery_items", indices = [Index("category")])
data class GroceryItemEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val category: String, val checked: Boolean = false)

/** "Frequently purchased" items for one-tap adding. */
@Entity(tableName = "grocery_staples")
data class GroceryStapleEntity(@PrimaryKey val name: String, val category: String, val timesAdded: Int = 1)

@Entity(tableName = "grocery_categories")
data class GroceryCategoryEntity(@PrimaryKey val name: String, val position: Int)

@Entity(tableName = "clips", indices = [Index(value = ["text"], unique = true)])
data class ClipEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val text: String, val favorite: Boolean = false, val createdAt: Long)

@Entity(tableName = "scans", indices = [Index("createdAt")])
data class ScanEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val rawValue: String, val kind: String, val format: String, val createdAt: Long)

@Entity(tableName = "voice_notes")
data class VoiceNoteEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val fileName: String, val durationMs: Long, val createdAt: Long)

@Entity(tableName = "documents")
data class DocumentEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val fileName: String, val pages: Int, val createdAt: Long)
