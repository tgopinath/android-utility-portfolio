package com.yourstudio.calculatorhub.data

import com.yourstudio.calculatorhub.domain.TariffSlab
import com.yourstudio.shared.commonui.AppDataEraser
import java.math.BigDecimal
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

data class TariffProfile(val id: Long, val name: String, val slabs: List<TariffSlab>, val fixedCharge: BigDecimal, val dutyPercent: BigDecimal)

object SlabCodec {
    fun encode(slabs: List<TariffSlab>) = slabs.joinToString(";") { (it.upTo?.toPlainString() ?: "-") + ":" + it.rate.toPlainString() }
    fun decode(s: String): List<TariffSlab> = s.split(";").filter { it.isNotBlank() }.map {
        val (u, r) = it.split(":")
        TariffSlab(if (u == "-") null else BigDecimal(u), BigDecimal(r))
    }
}

@Singleton
class CalculatorHubRepository @Inject constructor(private val db: CalculatorHubDatabase) {
    val ageProfiles = db.ageProfiles().all()
    /** Returns false when the same name + date of birth is already saved. */
    suspend fun saveAgeProfile(name: String, dob: LocalDate): Boolean =
        db.ageProfiles().insert(AgeProfileEntity(name = name.trim(), dob = dob.toString(), createdAt = System.currentTimeMillis())) != -1L
    suspend fun deleteAgeProfile(id: Long) = db.ageProfiles().delete(id)

    val bmiRecords = db.bmi().all()
    suspend fun saveBmi(heightCm: Double, weightKg: Double, bmi: Double) =
        db.bmi().insert(BmiRecordEntity(measuredAt = System.currentTimeMillis(), heightCm = heightCm, weightKg = weightKg, bmi = bmi))
    suspend fun deleteBmi(id: Long) = db.bmi().delete(id)

    val tariffs = db.tariffs().all()
    fun toProfile(e: TariffProfileEntity) = TariffProfile(e.id, e.name, SlabCodec.decode(e.slabs), BigDecimal(e.fixedCharge), BigDecimal(e.dutyPercent))
    /** Saving under an existing name updates that profile instead of duplicating it. */
    suspend fun saveTariff(name: String, slabs: List<TariffSlab>, fixed: BigDecimal, duty: BigDecimal) {
        val existing = db.tariffs().byName(name.trim())
        db.tariffs().upsert(TariffProfileEntity(existing?.id ?: 0, name.trim(), SlabCodec.encode(slabs), fixed.toPlainString(), duty.toPlainString(), System.currentTimeMillis()))
    }
    suspend fun deleteTariff(id: Long) = db.tariffs().delete(id)
}

@Singleton
class CalculatorHubEraser @Inject constructor(private val db: CalculatorHubDatabase) : AppDataEraser {
    override suspend fun eraseAll() {
        db.ageProfiles().clear(); db.bmi().clear(); db.tariffs().clear()
        db.currency().clearRates(); db.currency().clearMeta()
    }
}
