package com.yourstudio.phonetoolkit.data

import android.content.Context
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Entity(tableName = "speed_results")
data class SpeedResultEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val downloadMbps: Double,
    val uploadMbps: Double,
    val pingMs: Double,
    val jitterMs: Double,
    /** "Wi-Fi", "Mobile data", "Ethernet"… */
    val network: String,
    /** Test server location code, e.g. "MAA". */
    val server: String,
    val bytesUsed: Long,
)

@Entity(tableName = "sound_sessions")
data class SoundSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val durationMs: Long,
    val averageDb: Double,
    val maxDb: Double,
    val minDb: Double,
    val label: String = "",
)

@Entity(tableName = "saved_colors")
data class SavedColorEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val argb: Int,
    val label: String = "",
    val at: Long,
)

@Entity(tableName = "ruler_measurements")
data class RulerMeasurementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mm: Double,
    val label: String = "",
    val at: Long,
)

@Dao
interface PhoneDao {
    @Query("SELECT * FROM speed_results ORDER BY at DESC") fun speedResults(): Flow<List<SpeedResultEntity>>
    @Insert suspend fun insertSpeed(r: SpeedResultEntity): Long
    @Query("DELETE FROM speed_results WHERE id = :id") suspend fun deleteSpeed(id: Long)

    @Query("SELECT * FROM sound_sessions ORDER BY at DESC") fun soundSessions(): Flow<List<SoundSessionEntity>>
    @Insert suspend fun insertSound(s: SoundSessionEntity): Long
    @Query("DELETE FROM sound_sessions WHERE id = :id") suspend fun deleteSound(id: Long)

    @Query("SELECT * FROM saved_colors ORDER BY at DESC") fun colors(): Flow<List<SavedColorEntity>>
    @Insert suspend fun insertColor(c: SavedColorEntity): Long
    @Query("DELETE FROM saved_colors WHERE id = :id") suspend fun deleteColor(id: Long)

    @Query("SELECT * FROM ruler_measurements ORDER BY at DESC") fun measurements(): Flow<List<RulerMeasurementEntity>>
    @Insert suspend fun insertMeasurement(m: RulerMeasurementEntity): Long
    @Query("DELETE FROM ruler_measurements WHERE id = :id") suspend fun deleteMeasurement(id: Long)
}

@Database(
    entities = [SpeedResultEntity::class, SoundSessionEntity::class, SavedColorEntity::class, RulerMeasurementEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class PhoneDatabase : RoomDatabase() {
    abstract fun dao(): PhoneDao
    companion object { const val NAME = "phone_toolkit.db" }
}

// ---------------------------------------------------------------- calibration values

private val Context.calibrationStore by preferencesDataStore("calibration")

data class Calibration(
    val levelFlatX: Double = 0.0,
    val levelFlatY: Double = 0.0,
    val levelEdge: Double = 0.0,
    /** Added to dBFS to get the approximate dB shown by the sound meter. */
    val soundOffset: Double = com.yourstudio.phonetoolkit.domain.SoundMath.DEFAULT_OFFSET,
    /** Multiplier on the display's reported DPI so the ruler matches reality. 1.0 = uncalibrated. */
    val rulerFactor: Double = 1.0,
) {
    val rulerCalibrated: Boolean get() = rulerFactor != 1.0
}

/** Per-device calibration for the level, sound meter and ruler, kept in DataStore. */
@Singleton
class CalibrationStore @Inject constructor(@ApplicationContext private val context: Context) {
    private object K {
        val flatX = doublePreferencesKey("level_flat_x")
        val flatY = doublePreferencesKey("level_flat_y")
        val edge = doublePreferencesKey("level_edge")
        val sound = doublePreferencesKey("sound_offset")
        val ruler = doublePreferencesKey("ruler_factor")
    }

    val calibration: Flow<Calibration> = context.calibrationStore.data
        .catch { emit(emptyPreferences()) }
        .map { p ->
            Calibration(
                levelFlatX = p[K.flatX] ?: 0.0,
                levelFlatY = p[K.flatY] ?: 0.0,
                levelEdge = p[K.edge] ?: 0.0,
                soundOffset = p[K.sound] ?: com.yourstudio.phonetoolkit.domain.SoundMath.DEFAULT_OFFSET,
                rulerFactor = p[K.ruler] ?: 1.0,
            )
        }

    suspend fun setLevelFlat(x: Double, y: Double) = context.calibrationStore.edit { it[K.flatX] = x; it[K.flatY] = y }
    suspend fun setLevelEdge(a: Double) = context.calibrationStore.edit { it[K.edge] = a }
    suspend fun resetLevel() = context.calibrationStore.edit { it.remove(K.flatX); it.remove(K.flatY); it.remove(K.edge) }
    suspend fun setSoundOffset(v: Double) = context.calibrationStore.edit { it[K.sound] = v }
    suspend fun setRulerFactor(v: Double) = context.calibrationStore.edit { it[K.ruler] = v }
    suspend fun clear() = context.calibrationStore.edit { it.clear() }
}
