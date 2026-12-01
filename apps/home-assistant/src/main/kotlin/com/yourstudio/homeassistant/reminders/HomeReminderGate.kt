package com.yourstudio.homeassistant.reminders

import com.yourstudio.homeassistant.data.DoseLogEntity
import com.yourstudio.homeassistant.data.HomeDatabase
import com.yourstudio.homeassistant.data.MedicineEntity
import com.yourstudio.homeassistant.data.ParkingEntity
import com.yourstudio.homeassistant.data.PlantEntity
import com.yourstudio.homeassistant.data.PlantWateringEntity
import com.yourstudio.homeassistant.data.ReturnEntity
import com.yourstudio.homeassistant.data.WarrantyEntity
import com.yourstudio.homeassistant.data.WaterSettings
import com.yourstudio.homeassistant.data.WaterSettingsStore
import com.yourstudio.homeassistant.domain.DoseStatus
import com.yourstudio.homeassistant.domain.MedicineMath
import com.yourstudio.homeassistant.domain.MedicineSchedule
import com.yourstudio.homeassistant.domain.PlantMath
import com.yourstudio.homeassistant.domain.ReturnMath
import com.yourstudio.homeassistant.domain.ReturnStatus
import com.yourstudio.homeassistant.domain.WarrantyMath
import com.yourstudio.homeassistant.domain.WaterMath
import com.yourstudio.shared.notifications.Recurrence
import com.yourstudio.shared.notifications.ReminderGate
import com.yourstudio.shared.notifications.ReminderScheduler
import com.yourstudio.shared.notifications.ReminderSpec
import com.yourstudio.shared.preferences.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Every notification in the app except laundry timers goes through the shared WorkManager
 * scheduler. Timing is best-effort (Android may delay work by a few minutes in battery
 * saving); laundry timers use exact alarms instead.
 *
 * Keys: water-HHmm · med-<id>-HHmm · plant-<id> · warranty-<id> · return-<id> · park-<id>
 */
@Singleton
class HomeReminderGate @Inject constructor(
    private val db: HomeDatabase,
    private val water: WaterSettingsStore,
    private val prefs: UserPreferencesRepository,
    private val scheduler: ReminderScheduler,
) : ReminderGate {

    private val dao get() = db.dao()

    override suspend fun shouldFire(key: String): Boolean {
        if (!prefs.preferences.first().notificationsEnabled) return false
        val now = LocalDateTime.now(); val today = now.toLocalDate()
        val parts = key.split('-')
        return when (parts[0]) {
            "water" -> {
                val s = water.current()
                val slot = parts.getOrNull(1)?.let(::parseSlot) ?: return false
                s.remind && slot in WaterMath.reminderTimes(s.from, s.to, s.everyMinutes) &&
                    (!s.quietWhenDone || dao.waterTotal(today.toString()) < s.targetMl)
            }
            "med" -> {
                val m = parts.getOrNull(1)?.toLongOrNull()?.let { dao.medicine(it) } ?: return false
                val t = parts.getOrNull(2)?.let(::parseSlot) ?: return false
                // Already marked taken or skipped in the app: no need to remind.
                m.remind && t in MedicineMath.decodeTimes(m.times) && MedicineMath.isActiveOn(schedule(m), today) &&
                    dao.dose(m.id, today.toString(), slot(t)) == null
            }
            "plant" -> {
                val p = parts.getOrNull(1)?.toLongOrNull()?.let { dao.plant(it) } ?: return false
                p.remind && !PlantMath.next(dao.lastWatered(p.id)?.let(LocalDate::parse), p.everyDays, today).isAfter(today)
            }
            "warranty" -> parts.getOrNull(1)?.toLongOrNull()?.let { dao.warranty(it) }?.remind == true
            "return" -> {
                val r = parts.getOrNull(1)?.toLongOrNull()?.let { dao.returnItem(it) } ?: return false
                r.remind && r.status == ReturnStatus.Pending.name && !LocalDate.parse(r.deadline).isBefore(today)
            }
            "park" -> parts.getOrNull(1)?.toLongOrNull()?.let { dao.parking(it) }?.let { it.endedAt == null && it.meterEndsAt != null } == true
            else -> false
        }
    }

    override suspend fun activeReminders(): List<ReminderSpec> {
        if (!prefs.preferences.first().notificationsEnabled) return emptyList()
        val now = LocalDateTime.now()
        return waterSpecs(water.current()) +
            dao.allMedicines().flatMap(::medSpecs) +
            dao.allPlants().mapNotNull { p -> plantSpec(p, dao.lastWatered(p.id)?.let(LocalDate::parse)) } +
            dao.allWarranties().mapNotNull { warrantySpec(it, now) } +
            dao.allReturns().mapNotNull { returnSpec(it, now.toLocalDate()) } +
            dao.activeMeters().mapNotNull { parkingSpec(it, now) }
    }

    /** "Done" on a medicine reminder marks that dose taken; on a plant reminder, marks it watered today. */
    override suspend fun onDone(key: String) {
        val parts = key.split('-')
        when (parts[0]) {
            "med" -> {
                val id = parts.getOrNull(1)?.toLongOrNull() ?: return
                val t = parts.getOrNull(2)?.let(::parseSlot) ?: return
                val now = LocalDateTime.now()
                // The notification fires at the dose time, so a tap before that time of day belongs to yesterday's dose.
                val date = if (now.toLocalTime().isBefore(t)) now.toLocalDate().minusDays(1) else now.toLocalDate()
                dao.logDose(DoseLogEntity(medicineId = id, date = date.toString(), time = slot(t), status = DoseStatus.Taken.name, at = System.currentTimeMillis()))
            }
            "plant" -> {
                val p = parts.getOrNull(1)?.toLongOrNull()?.let { dao.plant(it) } ?: return
                dao.water(PlantWateringEntity(plantId = p.id, date = LocalDate.now().toString(), at = System.currentTimeMillis()))
                syncPlant(p)
            }
        }
    }

    // ---- per-feature (re)scheduling, called after saves and deletes

    suspend fun syncWater() {
        allWaterSlots().forEach { scheduler.cancel(waterKey(it)) }
        if (enabled()) waterSpecs(water.current()).forEach { scheduler.schedule(it) }
    }

    /** Cancels the old dose times of [previous] (if the times changed) and schedules [m]'s; pass m = null on delete. */
    suspend fun syncMedicine(previous: MedicineEntity?, m: MedicineEntity?) {
        previous?.let { p -> MedicineMath.decodeTimes(p.times).forEach { scheduler.cancel(medKey(p.id, it)) } }
        if (m != null && enabled()) medSpecs(m).forEach { scheduler.schedule(it) }
    }

    suspend fun syncPlant(p: PlantEntity) {
        scheduler.cancel(plantKey(p.id))
        if (enabled()) plantSpec(p, dao.lastWatered(p.id)?.let(LocalDate::parse))?.let { scheduler.schedule(it) }
    }
    fun cancelPlant(id: Long) = scheduler.cancel(plantKey(id))

    suspend fun syncWarranty(w: WarrantyEntity) {
        scheduler.cancel(warrantyKey(w.id))
        if (enabled()) warrantySpec(w, LocalDateTime.now())?.let { scheduler.schedule(it) }
    }
    fun cancelWarranty(id: Long) = scheduler.cancel(warrantyKey(id))

    suspend fun syncReturn(r: ReturnEntity) {
        scheduler.cancel(returnKey(r.id))
        if (enabled()) returnSpec(r, LocalDate.now())?.let { scheduler.schedule(it) }
    }
    fun cancelReturn(id: Long) = scheduler.cancel(returnKey(id))

    suspend fun syncParking(p: ParkingEntity) {
        scheduler.cancel(parkKey(p.id))
        if (enabled()) parkingSpec(p, LocalDateTime.now())?.let { scheduler.schedule(it) }
    }
    fun cancelParking(id: Long) = scheduler.cancel(parkKey(id))

    /** Settings → notifications switched on again, or after a restore. */
    suspend fun rescheduleAll() = activeReminders().forEach { scheduler.schedule(it) }

    private suspend fun enabled() = prefs.preferences.first().notificationsEnabled

    companion object {
        private val HHMM = DateTimeFormatter.ofPattern("HHmm")
        fun slot(t: LocalTime): String = "%02d:%02d".format(t.hour, t.minute)
        private fun parseSlot(s: String): LocalTime? = runCatching { LocalTime.parse(s, HHMM) }.getOrNull()

        fun waterKey(t: LocalTime) = "water-" + t.format(HHMM)
        fun medKey(id: Long, t: LocalTime) = "med-$id-" + t.format(HHMM)
        fun plantKey(id: Long) = "plant-$id"
        fun warrantyKey(id: Long) = "warranty-$id"
        fun returnKey(id: Long) = "return-$id"
        fun parkKey(id: Long) = "park-$id"

        /** Every slot a water reminder could ever use (15-minute grid), so old ones can be cancelled. */
        fun allWaterSlots(): List<LocalTime> = (0 until 24 * 60 step 15).map { LocalTime.of(it / 60, it % 60) }

        fun schedule(m: MedicineEntity) = MedicineSchedule(
            MedicineMath.decodeTimes(m.times), MedicineMath.decodeDays(m.days), LocalDate.parse(m.startDate), m.endDate?.let(LocalDate::parse),
        )

        fun waterSpecs(s: WaterSettings, today: LocalDate = LocalDate.now()): List<ReminderSpec> =
            if (!s.remind) emptyList() else WaterMath.reminderTimes(s.from, s.to, s.everyMinutes).map { t ->
                ReminderSpec(waterKey(t), "Time for some water", "Tap to log a drink. Today's goal: ${WaterMath.formatMl(s.targetMl)}.",
                    today.atTime(t), Recurrence.Daily, route = "tool/water")
            }

        fun medSpecs(m: MedicineEntity, today: LocalDate = LocalDate.now()): List<ReminderSpec> {
            if (!m.remind) return emptyList()
            val s = schedule(m)
            if (s.endDate != null && s.endDate.isBefore(today)) return emptyList()
            val recurrence = if (s.days.isEmpty()) Recurrence.Daily else Recurrence.Weekly(s.days)
            return s.times.map { t ->
                ReminderSpec(medKey(m.id, t), "Time for ${m.name}", m.dosage.ifBlank { "Scheduled for ${slot(t)}" },
                    s.startDate.atTime(t), recurrence, route = "tool/medicine", actions = true)
            }
        }

        /** Daily from the due date until it's watered (watering reschedules it). */
        fun plantSpec(p: PlantEntity, lastWatered: LocalDate?, today: LocalDate = LocalDate.now()): ReminderSpec? {
            if (!p.remind) return null
            val at = runCatching { LocalTime.parse(p.remindAt) }.getOrDefault(LocalTime.of(9, 0))
            return ReminderSpec(plantKey(p.id), "Water ${p.name}", "Every ${p.everyDays} day${if (p.everyDays == 1) "" else "s"}. Tap Done once it's watered.",
                PlantMath.next(lastWatered, p.everyDays, today).atTime(at), Recurrence.Daily, route = "tool/plants", actions = true)
        }

        fun warrantySpec(w: WarrantyEntity, now: LocalDateTime): ReminderSpec? {
            if (!w.remind) return null
            val expiry = WarrantyMath.expiry(LocalDate.parse(w.purchaseDate), w.months)
            val at = WarrantyMath.reminderAt(expiry, w.daysBefore, now) ?: return null
            val title = listOf(w.brand, w.product).filter { it.isNotBlank() }.joinToString(" ")
            return ReminderSpec(warrantyKey(w.id), "Warranty ending: $title",
                "Expires ${expiry.format(DateTimeFormatter.ofPattern("d MMM yyyy"))}. Check it now if anything needs repair.", at, route = "tool/warranty")
        }

        fun returnSpec(r: ReturnEntity, today: LocalDate): ReminderSpec? {
            if (!r.remind || r.status != ReturnStatus.Pending.name) return null
            val deadline = LocalDate.parse(r.deadline)
            if (deadline.isBefore(today)) return null
            return ReminderSpec(returnKey(r.id), "Return ${r.product}?",
                "Last day: ${deadline.format(DateTimeFormatter.ofPattern("EEE d MMM"))}" + if (r.store.isNotBlank()) " · ${r.store}" else "",
                ReturnMath.reminderStart(deadline, r.daysBefore), Recurrence.Daily, route = "tool/returns")
        }

        /** 10 minutes before paid parking ends (or right away if that's sooner). */
        fun parkingSpec(p: ParkingEntity, now: LocalDateTime): ReminderSpec? {
            val ends = p.meterEndsAt ?: return null
            if (p.endedAt != null) return null
            val zone = ZoneId.systemDefault()
            val endTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(ends), zone)
            if (!endTime.isAfter(now)) return null
            val at = endTime.minusMinutes(10).let { if (it.isAfter(now)) it else now.plusSeconds(5) }
            val where = listOf(p.floor.takeIf { it.isNotBlank() }?.let { "Floor $it" }, p.slot.takeIf { it.isNotBlank() }?.let { "Slot $it" }).filterNotNull().joinToString(", ")
            return ReminderSpec(parkKey(p.id), "Parking time is nearly up",
                "Ends at ${endTime.toLocalTime().format(DateTimeFormatter.ofPattern("h:mm a"))}" + if (where.isNotBlank()) " · $where" else "", at, route = "tool/parking")
        }
    }
}
