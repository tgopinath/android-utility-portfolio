package com.yourstudio.homeassistant.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

// Dates are ISO strings (yyyy-MM-dd), times "HH:mm", instants epoch millis.

@Entity(tableName = "water_logs", indices = [Index("date")])
data class WaterLogEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val at: Long, val date: String, val ml: Int)

@Entity(tableName = "medicines")
data class MedicineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Free text the user types, e.g. "1 tablet after food". The app never suggests a dose. */
    val dosage: String,
    /** "08:00,20:00" */
    val times: String,
    /** "1,3,5" (ISO day numbers); blank = every day. */
    val days: String = "",
    val startDate: String,
    val endDate: String? = null,
    val remind: Boolean = true,
    val notes: String = "",
)

@Entity(
    tableName = "dose_logs",
    indices = [Index(value = ["medicineId", "date", "time"], unique = true)],
    foreignKeys = [ForeignKey(entity = MedicineEntity::class, parentColumns = ["id"], childColumns = ["medicineId"], onDelete = ForeignKey.CASCADE)],
)
data class DoseLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val medicineId: Long,
    val date: String,
    val time: String,
    /** "Taken" or "Skipped" (DoseStatus names). Missed doses are not stored: they're simply unmarked. */
    val status: String,
    val at: Long,
)

@Entity(tableName = "recipes")
data class RecipeEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val servings: Double, val notes: String = "", val updatedAt: Long)

@Entity(
    tableName = "recipe_ingredients",
    indices = [Index("recipeId")],
    foreignKeys = [ForeignKey(entity = RecipeEntity::class, parentColumns = ["id"], childColumns = ["recipeId"], onDelete = ForeignKey.CASCADE)],
)
data class RecipeIngredientEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recipeId: Long,
    val position: Int,
    val name: String,
    /** Null for "to taste". */
    val amount: Double?,
    val unit: String,
)

@Entity(tableName = "inventory_items")
data class InventoryItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: String,
    val quantity: Int = 1,
    val purchaseDate: String? = null,
    val location: String = "",
    /** Serial number, invoice number or a note pointing to the warranty. */
    val warrantyRef: String = "",
    val notes: String = "",
    val createdAt: Long,
)

@Entity(tableName = "plants")
data class PlantEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val everyDays: Int,
    val remind: Boolean = true,
    val remindAt: String = "09:00",
    val notes: String = "",
    val createdAt: Long,
)

@Entity(
    tableName = "plant_waterings",
    indices = [Index(value = ["plantId", "date"], unique = true)],
    foreignKeys = [ForeignKey(entity = PlantEntity::class, parentColumns = ["id"], childColumns = ["plantId"], onDelete = ForeignKey.CASCADE)],
)
data class PlantWateringEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val plantId: Long, val date: String, val at: Long)


@Entity(tableName = "laundry_timers")
data class LaundryTimerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val drying: Boolean,
    val durationMs: Long,
    val remainingMs: Long,
    /** Wall-clock end while running; null while paused or stopped. */
    val endsAtWall: Long? = null,
    val finished: Boolean = false,
    val createdAt: Long,
)

@Entity(tableName = "parking")
data class ParkingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val savedAt: Long,
    val lat: Double? = null,
    val lng: Double? = null,
    val accuracyM: Float? = null,
    /** Typed place / street / mall name (manual entry). */
    val place: String = "",
    val floor: String = "",
    val slot: String = "",
    val notes: String = "",
    /** Paid-parking end time, for the "time's nearly up" reminder. */
    val meterEndsAt: Long? = null,
    /** Set when the user taps "I've left"; null = currently parked here. */
    val endedAt: Long? = null,
)

@Entity(tableName = "warranties")
data class WarrantyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val product: String,
    val brand: String = "",
    val purchaseDate: String,
    val months: Int,
    /** File name inside the app's private receipts folder. */
    val receiptFile: String? = null,
    val receiptMime: String? = null,
    val remind: Boolean = true,
    val daysBefore: Int = 30,
    val notes: String = "",
    val createdAt: Long,
)

@Entity(tableName = "returns")
data class ReturnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val product: String,
    val store: String = "",
    val purchaseDate: String,
    val deadline: String,
    val orderNumber: String = "",
    /** ReturnStatus name. */
    val status: String = "Pending",
    val remind: Boolean = true,
    val daysBefore: Int = 2,
    val notes: String = "",
    val createdAt: Long,
)

@Dao
interface HomeDao {
    // water
    @Insert suspend fun addWater(e: WaterLogEntity): Long
    @Query("DELETE FROM water_logs WHERE id = :id") suspend fun deleteWater(id: Long)
    @Query("SELECT * FROM water_logs WHERE date = :date ORDER BY at DESC") fun waterOn(date: String): Flow<List<WaterLogEntity>>
    @Query("SELECT * FROM water_logs WHERE date = :date") suspend fun waterLogsOn(date: String): List<WaterLogEntity>
    @Query("SELECT COALESCE(SUM(ml), 0) FROM water_logs WHERE date = :date") suspend fun waterTotal(date: String): Int
    @Query("SELECT date, SUM(ml) AS total FROM water_logs WHERE date >= :from GROUP BY date") fun waterTotals(from: String): Flow<List<DayTotal>>

    // medicines
    @Upsert suspend fun upsertMedicine(m: MedicineEntity): Long
    @Query("SELECT * FROM medicines WHERE id = :id") suspend fun medicine(id: Long): MedicineEntity?
    @Query("SELECT * FROM medicines ORDER BY name COLLATE NOCASE") fun medicines(): Flow<List<MedicineEntity>>
    @Query("SELECT * FROM medicines") suspend fun allMedicines(): List<MedicineEntity>
    @Query("DELETE FROM medicines WHERE id = :id") suspend fun deleteMedicine(id: Long)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun logDose(d: DoseLogEntity)
    @Query("DELETE FROM dose_logs WHERE medicineId = :medicineId AND date = :date AND time = :time") suspend fun clearDose(medicineId: Long, date: String, time: String)
    @Query("SELECT * FROM dose_logs WHERE date >= :from") fun doseLogs(from: String): Flow<List<DoseLogEntity>>
    @Query("SELECT * FROM dose_logs WHERE medicineId = :medicineId AND date = :date AND time = :time") suspend fun dose(medicineId: Long, date: String, time: String): DoseLogEntity?

    // recipes
    @Upsert suspend fun upsertRecipe(r: RecipeEntity): Long
    @Insert suspend fun insertIngredients(list: List<RecipeIngredientEntity>)
    @Query("DELETE FROM recipe_ingredients WHERE recipeId = :recipeId") suspend fun clearIngredients(recipeId: Long)
    @Query("SELECT * FROM recipes ORDER BY updatedAt DESC") fun recipes(): Flow<List<RecipeEntity>>
    @Query("SELECT * FROM recipe_ingredients WHERE recipeId = :recipeId ORDER BY position") suspend fun ingredients(recipeId: Long): List<RecipeIngredientEntity>
    @Query("DELETE FROM recipes WHERE id = :id") suspend fun deleteRecipe(id: Long)

    @Transaction
    suspend fun saveRecipe(r: RecipeEntity, items: List<RecipeIngredientEntity>): Long {
        val id = upsertRecipe(r).let { if (r.id != 0L) r.id else it }
        clearIngredients(id)
        insertIngredients(items.mapIndexed { i, x -> x.copy(id = 0, recipeId = id, position = i) })
        return id
    }

    // inventory
    @Upsert suspend fun upsertItem(i: InventoryItemEntity): Long
    @Query("SELECT * FROM inventory_items ORDER BY name COLLATE NOCASE") fun items(): Flow<List<InventoryItemEntity>>
    @Query("DELETE FROM inventory_items WHERE id = :id") suspend fun deleteItem(id: Long)

    // plants
    @Upsert suspend fun upsertPlant(p: PlantEntity): Long
    @Query("SELECT * FROM plants WHERE id = :id") suspend fun plant(id: Long): PlantEntity?
    @Query("SELECT * FROM plants ORDER BY name COLLATE NOCASE") fun plants(): Flow<List<PlantEntity>>
    @Query("SELECT * FROM plants") suspend fun allPlants(): List<PlantEntity>
    @Query("DELETE FROM plants WHERE id = :id") suspend fun deletePlant(id: Long)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun water(w: PlantWateringEntity)
    @Query("DELETE FROM plant_waterings WHERE plantId = :plantId AND date = :date") suspend fun unwater(plantId: Long, date: String)
    @Query("SELECT * FROM plant_waterings ORDER BY date DESC") fun waterings(): Flow<List<PlantWateringEntity>>
    @Query("SELECT MAX(date) FROM plant_waterings WHERE plantId = :plantId") suspend fun lastWatered(plantId: Long): String?

    // laundry
    @Upsert suspend fun upsertTimer(t: LaundryTimerEntity): Long
    @Query("SELECT * FROM laundry_timers WHERE id = :id") suspend fun timer(id: Long): LaundryTimerEntity?
    @Query("SELECT * FROM laundry_timers ORDER BY createdAt") fun timers(): Flow<List<LaundryTimerEntity>>
    @Query("SELECT * FROM laundry_timers WHERE endsAtWall IS NOT NULL") suspend fun runningTimers(): List<LaundryTimerEntity>
    @Query("SELECT * FROM laundry_timers") suspend fun allTimers(): List<LaundryTimerEntity>
    @Query("DELETE FROM laundry_timers WHERE id = :id") suspend fun deleteTimer(id: Long)

    // parking
    @Upsert suspend fun upsertParking(p: ParkingEntity): Long
    @Query("SELECT * FROM parking WHERE id = :id") suspend fun parking(id: Long): ParkingEntity?
    @Query("SELECT * FROM parking ORDER BY savedAt DESC") fun parkings(): Flow<List<ParkingEntity>>
    @Query("SELECT * FROM parking WHERE endedAt IS NULL AND meterEndsAt IS NOT NULL") suspend fun activeMeters(): List<ParkingEntity>
    @Query("DELETE FROM parking WHERE id = :id") suspend fun deleteParking(id: Long)

    // warranties
    @Upsert suspend fun upsertWarranty(w: WarrantyEntity): Long
    @Query("SELECT * FROM warranties WHERE id = :id") suspend fun warranty(id: Long): WarrantyEntity?
    @Query("SELECT * FROM warranties") fun warranties(): Flow<List<WarrantyEntity>>
    @Query("SELECT * FROM warranties") suspend fun allWarranties(): List<WarrantyEntity>
    @Query("DELETE FROM warranties WHERE id = :id") suspend fun deleteWarranty(id: Long)

    // returns
    @Upsert suspend fun upsertReturn(r: ReturnEntity): Long
    @Query("SELECT * FROM returns WHERE id = :id") suspend fun returnItem(id: Long): ReturnEntity?
    @Query("SELECT * FROM returns ORDER BY deadline") fun returns(): Flow<List<ReturnEntity>>
    @Query("SELECT * FROM returns") suspend fun allReturns(): List<ReturnEntity>
    @Query("DELETE FROM returns WHERE id = :id") suspend fun deleteReturn(id: Long)
}

data class DayTotal(val date: String, val total: Int)

@Database(
    entities = [
        WaterLogEntity::class, MedicineEntity::class, DoseLogEntity::class, RecipeEntity::class, RecipeIngredientEntity::class,
        InventoryItemEntity::class, PlantEntity::class, PlantWateringEntity::class, LaundryTimerEntity::class, ParkingEntity::class,
        WarrantyEntity::class, ReturnEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class HomeDatabase : RoomDatabase() {
    abstract fun dao(): HomeDao
    companion object { const val NAME = "home.db" }
}
