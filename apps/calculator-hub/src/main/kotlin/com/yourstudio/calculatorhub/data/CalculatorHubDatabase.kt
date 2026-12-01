package com.yourstudio.calculatorhub.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "age_profiles", indices = [Index(value = ["name", "dob"], unique = true)])
data class AgeProfileEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, /** ISO yyyy-MM-dd */ val dob: String, val createdAt: Long)

@Entity(tableName = "bmi_records", indices = [Index("measuredAt")])
data class BmiRecordEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val measuredAt: Long, val heightCm: Double, val weightKg: Double, val bmi: Double)

/** Slabs are stored as "upTo:rate;upTo:rate;-:rate" (− = open-ended). */
@Entity(tableName = "tariff_profiles", indices = [Index(value = ["name"], unique = true)])
data class TariffProfileEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val slabs: String, val fixedCharge: String, val dutyPercent: String, val updatedAt: Long)

/** Last successful exchange-rate download. Rates are units of [code] per one unit of the provider's base. */
@Entity(tableName = "currency_rates")
data class CurrencyRateEntity(@PrimaryKey val code: String, val name: String, val perBase: String)

@Entity(tableName = "currency_meta")
data class CurrencyMetaEntity(@PrimaryKey val id: Int = 0, val provider: String, val base: String, /** Date the provider published the rates. */ val rateDate: String, val fetchedAt: Long)

@Dao
interface AgeProfileDao {
    @Query("SELECT * FROM age_profiles ORDER BY name COLLATE NOCASE") fun all(): Flow<List<AgeProfileEntity>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(e: AgeProfileEntity): Long
    @Query("DELETE FROM age_profiles WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM age_profiles") suspend fun clear()
}

@Dao
interface BmiDao {
    @Query("SELECT * FROM bmi_records ORDER BY measuredAt DESC") fun all(): Flow<List<BmiRecordEntity>>
    @Insert suspend fun insert(e: BmiRecordEntity): Long
    @Query("DELETE FROM bmi_records WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM bmi_records") suspend fun clear()
}

@Dao
interface TariffDao {
    @Query("SELECT * FROM tariff_profiles ORDER BY name COLLATE NOCASE") fun all(): Flow<List<TariffProfileEntity>>
    @Query("SELECT * FROM tariff_profiles WHERE name = :name") suspend fun byName(name: String): TariffProfileEntity?
    @Upsert suspend fun upsert(e: TariffProfileEntity)
    @Query("DELETE FROM tariff_profiles WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM tariff_profiles") suspend fun clear()
}

@Dao
interface CurrencyDao {
    @Query("SELECT * FROM currency_rates ORDER BY code") fun rates(): Flow<List<CurrencyRateEntity>>
    @Query("SELECT * FROM currency_meta WHERE id = 0") fun meta(): Flow<CurrencyMetaEntity?>
    @Query("DELETE FROM currency_rates") suspend fun clearRates()
    @Insert suspend fun insertRates(rates: List<CurrencyRateEntity>)
    @Upsert suspend fun upsertMeta(meta: CurrencyMetaEntity)
    @Query("DELETE FROM currency_meta") suspend fun clearMeta()

    /** Replaces the cached table in one transaction, so a failed download never leaves half a table. */
    @Transaction
    suspend fun replace(rates: List<CurrencyRateEntity>, meta: CurrencyMetaEntity) { clearRates(); insertRates(rates); upsertMeta(meta) }
}

/** Version 1. Bump + add a Migration for every schema change; never destructive. */
@Database(
    entities = [AgeProfileEntity::class, BmiRecordEntity::class, TariffProfileEntity::class, CurrencyRateEntity::class, CurrencyMetaEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class CalculatorHubDatabase : RoomDatabase() {
    abstract fun ageProfiles(): AgeProfileDao
    abstract fun bmi(): BmiDao
    abstract fun tariffs(): TariffDao
    abstract fun currency(): CurrencyDao

    companion object { const val NAME = "calculator_hub.db" }
}
