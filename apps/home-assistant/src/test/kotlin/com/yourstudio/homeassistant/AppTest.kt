package com.yourstudio.homeassistant

import android.app.AlarmManager
import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.yourstudio.homeassistant.data.DoseLogEntity
import com.yourstudio.homeassistant.data.HomeDatabase
import com.yourstudio.homeassistant.data.HomeEraser
import com.yourstudio.homeassistant.data.InventoryItemEntity
import com.yourstudio.homeassistant.data.LaundryTimerEntity
import com.yourstudio.homeassistant.data.MedicineEntity
import com.yourstudio.homeassistant.data.ParkingEntity
import com.yourstudio.homeassistant.data.PlantEntity
import com.yourstudio.homeassistant.data.ReceiptStore
import com.yourstudio.homeassistant.data.RecipeEntity
import com.yourstudio.homeassistant.data.RecipeIngredientEntity
import com.yourstudio.homeassistant.data.ReturnEntity
import com.yourstudio.homeassistant.data.WarrantyEntity
import com.yourstudio.homeassistant.data.WaterLogEntity
import com.yourstudio.homeassistant.data.WaterSettings
import com.yourstudio.homeassistant.data.WaterSettingsStore
import com.yourstudio.homeassistant.domain.DoseStatus
import com.yourstudio.homeassistant.reminders.HomeReminderGate
import com.yourstudio.homeassistant.reminders.LaundryAlarms
import com.yourstudio.homeassistant.tools.CookingConverterScreen
import com.yourstudio.homeassistant.tools.HomeTools
import com.yourstudio.homeassistant.tools.doseRows
import com.yourstudio.homeassistant.tools.inventoryText
import com.yourstudio.homeassistant.tools.parkingShareText
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.tool.ToolDefinition
import com.yourstudio.shared.core.tool.ToolSearch
import com.yourstudio.shared.designsystem.theme.PortfolioTheme
import com.yourstudio.shared.notifications.Recurrence
import com.yourstudio.shared.notifications.ReminderScheduler
import com.yourstudio.shared.preferences.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

private class Host(override val tool: ToolDefinition) : ToolHost {
    val copied = mutableListOf<String>()
    override val restoredPayload: String? = null
    override fun saveToHistory(summary: String, detail: String, payload: String, announce: Boolean) {}
    override fun copy(label: String, text: String) { copied += text }
    override fun share(text: String, subject: String?) {}
    override fun toast(message: String) {}
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: HomeDatabase
    private lateinit var prefs: UserPreferencesRepository
    private lateinit var water: WaterSettingsStore
    private lateinit var scheduler: ReminderScheduler
    private lateinit var gate: HomeReminderGate
    private val today = LocalDate.now()

    @Before fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
        db = Room.inMemoryDatabaseBuilder(context, HomeDatabase::class.java).allowMainThreadQueries().build()
        prefs = UserPreferencesRepository(PreferenceDataStoreFactory.create { File(context.filesDir, "prefs-${UUID.randomUUID()}.preferences_pb") })
        water = WaterSettingsStore(context)
        runBlocking { water.clear() }
        scheduler = ReminderScheduler(context)
        gate = HomeReminderGate(db, water, prefs, scheduler)
    }

    @After fun tearDown() = db.close()

    private fun state(key: String): WorkInfo.State? =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(ReminderScheduler.workName(key)).get().firstOrNull()?.state

    // ---------------------------------------------------------------- catalogue

    @Test fun catalogueHasTenUniqueToolsAndSearchFindsThem() {
        assertEquals(10, HomeTools.all.map { it.id }.toSet().size)
        assertEquals("cooking", ToolSearch.search(HomeTools.all, "cups to grams").first().id)
        assertEquals("parking", ToolSearch.search(HomeTools.all, "where did i park").first().id)
        assertEquals("medicine", ToolSearch.search(HomeTools.all, "pill").first().id)
        assertEquals("laundry", ToolSearch.search(HomeTools.all, "washing machine").first().id)
        assertEquals("returns", ToolSearch.search(HomeTools.all, "refund").first().id)
    }

    // ---------------------------------------------------------------- reminders

    @Test fun medicineRemindersScheduleFireAndMarkTaken() = runBlocking {
        val id = db.dao().upsertMedicine(MedicineEntity(name = "Vitamin D", dosage = "1 tablet", times = "08:00,20:00", startDate = today.toString()))
        val m = db.dao().medicine(id)!!
        gate.syncMedicine(null, m)
        val k8 = HomeReminderGate.medKey(id, LocalTime.of(8, 0)); val k20 = HomeReminderGate.medKey(id, LocalTime.of(20, 0))
        assertEquals(WorkInfo.State.ENQUEUED, state(k8)); assertEquals(WorkInfo.State.ENQUEUED, state(k20))
        assertTrue(gate.shouldFire(k8))
        assertFalse(gate.shouldFire(HomeReminderGate.medKey(id, LocalTime.of(9, 0)))) // not one of its times

        gate.onDone(k8)
        val logged = db.dao().doseLogs(today.minusDays(1).toString()).first().single()
        assertEquals(DoseStatus.Taken.name, logged.status); assertEquals("08:00", logged.time)

        // Changing the times cancels the old reminders.
        val edited = m.copy(times = "09:00")
        db.dao().upsertMedicine(edited); gate.syncMedicine(m, edited)
        assertEquals(WorkInfo.State.CANCELLED, state(k20))
        assertEquals(WorkInfo.State.ENQUEUED, state(HomeReminderGate.medKey(id, LocalTime.of(9, 0))))

        // A finished course doesn't remind.
        assertTrue(HomeReminderGate.medSpecs(m.copy(endDate = today.minusDays(1).toString())).isEmpty())
        val weekly = HomeReminderGate.medSpecs(m.copy(days = "1,3"))
        assertTrue(weekly.all { it.recurrence is Recurrence.Weekly && it.actions })
    }

    @Test fun deletingAMedicineDeletesItsHistory() = runBlocking {
        val id = db.dao().upsertMedicine(MedicineEntity(name = "A", dosage = "", times = "08:00", startDate = today.toString()))
        db.dao().logDose(DoseLogEntity(medicineId = id, date = today.toString(), time = "08:00", status = "Taken", at = 1))
        db.dao().deleteMedicine(id)
        assertTrue(db.dao().doseLogs("2000-01-01").first().isEmpty())
    }

    @Test fun doseRowsCombineScheduleAndLogs() {
        val m = MedicineEntity(id = 3, name = "B", dosage = "", times = "08:00,20:00", startDate = "2026-11-01")
        val logs = listOf(DoseLogEntity(medicineId = 3, date = "2026-11-27", time = "08:00", status = "Skipped", at = 1))
        val rows = doseRows(listOf(m), logs, LocalDate.parse("2026-11-27"), LocalDateTime.parse("2026-11-27T20:30"))
        assertEquals(listOf(DoseStatus.Skipped, DoseStatus.Due), rows.map { it.status })
        assertTrue(doseRows(listOf(m), emptyList(), LocalDate.parse("2026-10-31"), LocalDateTime.parse("2026-11-27T20:30")).isEmpty()) // before start
    }

    @Test fun waterRemindersFollowSettingsAndStopAtGoal() = runBlocking {
        water.save(WaterSettings(targetMl = 1000, remind = true, from = LocalTime.of(9, 0), to = LocalTime.of(11, 0), everyMinutes = 60))
        gate.syncWater()
        val k9 = HomeReminderGate.waterKey(LocalTime.of(9, 0))
        assertEquals(WorkInfo.State.ENQUEUED, state(k9))
        assertEquals(WorkInfo.State.ENQUEUED, state(HomeReminderGate.waterKey(LocalTime.of(11, 0))))
        assertNull(state(HomeReminderGate.waterKey(LocalTime.of(12, 0))))
        assertTrue(gate.shouldFire(k9))
        db.dao().addWater(WaterLogEntity(at = 1, date = today.toString(), ml = 1000))
        assertFalse(gate.shouldFire(k9)) // goal reached

        water.save(water.current().copy(remind = false)); gate.syncWater()
        assertEquals(WorkInfo.State.CANCELLED, state(k9))
    }

    @Test fun plantReminderUntilWatered() = runBlocking {
        val id = db.dao().upsertPlant(PlantEntity(name = "Tulsi", everyDays = 2, createdAt = 1))
        val key = HomeReminderGate.plantKey(id)
        assertTrue(gate.shouldFire(key)) // never watered: due today
        gate.onDone(key) // "Done" on the notification = watered
        assertEquals(today.toString(), db.dao().lastWatered(id))
        assertFalse(gate.shouldFire(key))
        assertEquals(today.plusDays(2), HomeReminderGate.plantSpec(db.dao().plant(id)!!, today)!!.start.toLocalDate())
        assertEquals(WorkInfo.State.ENQUEUED, state(key))
    }

    @Test fun returnAndWarrantyAndParkingSpecs() = runBlocking {
        val deadline = today.plusDays(5)
        val r = ReturnEntity(id = 7, product = "Shoes", store = "Shop", purchaseDate = today.toString(), deadline = deadline.toString(), daysBefore = 2, createdAt = 1)
        val spec = HomeReminderGate.returnSpec(r, today)!!
        assertEquals(deadline.minusDays(2).atTime(9, 0), spec.start); assertEquals(Recurrence.Daily, spec.recurrence)
        assertNull(HomeReminderGate.returnSpec(r.copy(status = "Refunded"), today))
        assertNull(HomeReminderGate.returnSpec(r, deadline.plusDays(1)))
        val rid = db.dao().upsertReturn(r.copy(id = 0))
        assertTrue(gate.shouldFire(HomeReminderGate.returnKey(rid)))
        db.dao().upsertReturn(db.dao().returnItem(rid)!!.copy(status = "Kept"))
        assertFalse(gate.shouldFire(HomeReminderGate.returnKey(rid)))

        val w = WarrantyEntity(id = 2, product = "Fridge", brand = "Cool", purchaseDate = today.minusMonths(11).toString(), months = 12, daysBefore = 7, createdAt = 1)
        val ws = HomeReminderGate.warrantySpec(w, LocalDateTime.now())!!
        assertEquals(today.minusMonths(11).plusMonths(12).minusDays(7).atTime(9, 0), ws.start)
        assertTrue(ws.title.contains("Cool Fridge"))
        assertNull(HomeReminderGate.warrantySpec(w.copy(purchaseDate = today.minusYears(2).toString()), LocalDateTime.now()))

        val now = LocalDateTime.of(2026, 11, 27, 10, 0)
        val ends = now.plusMinutes(60).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val p = ParkingEntity(id = 4, savedAt = 0, floor = "B2", slot = "41", meterEndsAt = ends)
        assertEquals(now.plusMinutes(50), HomeReminderGate.parkingSpec(p, now)!!.start)
        assertTrue(HomeReminderGate.parkingSpec(p, now)!!.text.contains("Floor B2, Slot 41"))
        assertNull(HomeReminderGate.parkingSpec(p.copy(endedAt = 1), now))
        assertNull(HomeReminderGate.parkingSpec(p, now.plusHours(2)))
    }

    @Test fun notificationsSwitchedOffSilencesEverything() = runBlocking {
        val id = db.dao().upsertPlant(PlantEntity(name = "Fern", everyDays = 1, createdAt = 1))
        prefs.setNotificationsEnabled(false)
        assertFalse(gate.shouldFire(HomeReminderGate.plantKey(id)))
        assertTrue(gate.activeReminders().isEmpty())
    }

    // ---------------------------------------------------------------- laundry alarms

    @Test fun laundryTimersUseExactAlarmsAndSurviveReboot() = runBlocking {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val alarms = LaundryAlarms(context, db)
        val am = context.getSystemService(AlarmManager::class.java)
        val id = db.dao().upsertTimer(LaundryTimerEntity(label = "Towels", drying = false, durationMs = 60_000, remainingMs = 60_000, endsAtWall = System.currentTimeMillis() + 60_000, createdAt = 1))
        db.dao().upsertTimer(LaundryTimerEntity(label = "Paused", drying = true, durationMs = 60_000, remainingMs = 30_000, createdAt = 2))
        alarms.rescheduleAll()
        assertEquals(1, shadowOf(am).scheduledAlarms.size) // only the running one
        alarms.cancel(id)
        assertTrue(shadowOf(am).scheduledAlarms.isEmpty())
    }

    // ---------------------------------------------------------------- data

    @Test fun recipeSavesIngredientsInOrderAndReplacesThem() = runBlocking {
        val id = db.dao().saveRecipe(RecipeEntity(name = "Dosa batter", servings = 4.0, updatedAt = 1), listOf(
            RecipeIngredientEntity(recipeId = 0, position = 9, name = "Rice", amount = 3.0, unit = "cup"),
            RecipeIngredientEntity(recipeId = 0, position = 9, name = "Urad dal", amount = 1.0, unit = "cup"),
            RecipeIngredientEntity(recipeId = 0, position = 9, name = "Salt", amount = null, unit = ""),
        ))
        assertEquals(listOf("Rice", "Urad dal", "Salt"), db.dao().ingredients(id).map { it.name })
        db.dao().saveRecipe(RecipeEntity(id = id, name = "Dosa batter", servings = 4.0, updatedAt = 2), listOf(RecipeIngredientEntity(recipeId = 0, position = 0, name = "Rice", amount = 2.0, unit = "cup")))
        assertEquals(1, db.dao().ingredients(id).size)
    }

    @Test fun eraserCancelsRemindersAndDeletesEverything() = runBlocking {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val receipts = ReceiptStore(context)
        receipts.file("r.jpg").writeText("x")
        val alarms = LaundryAlarms(context, db)
        val pid = db.dao().upsertPlant(PlantEntity(name = "Rose", everyDays = 1, createdAt = 1))
        gate.syncPlant(db.dao().plant(pid)!!)
        val tid = db.dao().upsertTimer(LaundryTimerEntity(label = "W", drying = false, durationMs = 60_000, remainingMs = 60_000, endsAtWall = System.currentTimeMillis() + 60_000, createdAt = 1))
        alarms.schedule(tid, System.currentTimeMillis() + 60_000)
        water.save(WaterSettings(targetMl = 3000))
        db.dao().upsertItem(InventoryItemEntity(name = "TV", category = "Electronics", createdAt = 1))

        HomeEraser(db, water, receipts, scheduler, alarms).eraseAll()

        assertEquals(WorkInfo.State.CANCELLED, state(HomeReminderGate.plantKey(pid)))
        assertTrue(shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.isEmpty())
        assertTrue(db.dao().items().first().isEmpty() && db.dao().allPlants().isEmpty())
        assertEquals(2000, water.current().targetMl)
        assertFalse(receipts.file("r.jpg").exists())
    }

    @Test fun shareTexts() {
        val text = inventoryText(listOf(
            InventoryItemEntity(name = "TV", category = "Electronics", location = "Hall", warrantyRef = "SN1", createdAt = 1),
            InventoryItemEntity(name = "Chair", category = "Furniture", quantity = 4, location = "Hall", createdAt = 1),
            InventoryItemEntity(name = "Drill", category = "Tools", createdAt = 1),
        ))
        assertTrue(text.contains("Hall\n• TV (Electronics) · ref SN1\n• Chair ×4 (Furniture)"))
        assertTrue(text.contains("No location\n• Drill (Tools)"))
        val p = parkingShareText(ParkingEntity(savedAt = 0, lat = 13.0827, lng = 80.2707, place = "Phoenix Mall", floor = "P2", slot = "C14"))
        assertTrue(p.contains("Phoenix Mall · Floor P2 · Slot C14") && p.contains("https://maps.google.com/?q=13.082700,80.270700"))
    }

    // ---------------------------------------------------------------- UI

    @Test fun cookingConverterShowsWeightOfACupAndOvenTemps() {
        val host = Host(HomeTools.all.first { it.id == "cooking" })
        compose.setContent { PortfolioTheme { CookingConverterScreen(host) } }
        compose.onNodeWithText("125.392 g").performScrollTo().assertExists() // 1 US cup of all-purpose flour
        compose.onNodeWithText("Oven temperature").performScrollTo().performClick()
        compose.onNodeWithText("356 °F").performScrollTo().assertExists()
        compose.onNodeWithText("≈ 4").performScrollTo().assertExists()
    }

    @Test fun parkingSpecUsesKeyThatGateUnderstands() = runBlocking {
        val id = db.dao().upsertParking(ParkingEntity(savedAt = System.currentTimeMillis(), place = "Office", meterEndsAt = System.currentTimeMillis() + 3_600_000))
        assertTrue(gate.shouldFire(HomeReminderGate.parkKey(id)))
        gate.syncParking(db.dao().parking(id)!!)
        assertEquals(WorkInfo.State.ENQUEUED, state(HomeReminderGate.parkKey(id)))
        db.dao().upsertParking(db.dao().parking(id)!!.copy(endedAt = System.currentTimeMillis()))
        assertFalse(gate.shouldFire(HomeReminderGate.parkKey(id)))
        assertNotNull(db.dao().parking(id))
    }
}
