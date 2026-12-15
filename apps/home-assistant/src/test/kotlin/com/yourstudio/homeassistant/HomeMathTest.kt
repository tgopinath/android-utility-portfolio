package com.yourstudio.homeassistant

import com.yourstudio.homeassistant.domain.CookUnit
import com.yourstudio.homeassistant.domain.CookingMath
import com.yourstudio.homeassistant.domain.DoseStatus
import com.yourstudio.homeassistant.domain.InventoryMath
import com.yourstudio.homeassistant.domain.LaundryMath
import com.yourstudio.homeassistant.domain.MeasureSystem
import com.yourstudio.homeassistant.domain.MedicineMath
import com.yourstudio.homeassistant.domain.MedicineSchedule
import com.yourstudio.homeassistant.domain.Num
import com.yourstudio.homeassistant.domain.ParkingMath
import com.yourstudio.homeassistant.domain.PlantMath
import com.yourstudio.homeassistant.domain.RecipeMath
import com.yourstudio.homeassistant.domain.ReturnMath
import com.yourstudio.homeassistant.domain.ReturnStatus
import com.yourstudio.homeassistant.domain.TempMath
import com.yourstudio.homeassistant.domain.TempUnit
import com.yourstudio.homeassistant.domain.WarrantyMath
import com.yourstudio.homeassistant.domain.WarrantyState
import com.yourstudio.homeassistant.domain.WaterMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

class HomeMathTest {
    private fun d(s: String): LocalDate = LocalDate.parse(s)
    private fun t(s: String): LocalTime = LocalTime.parse(s)

    @Test fun numberFormattingAndParsing() {
        assertEquals("1.5", Num.format(1.5, 2, Locale.US))
        assertEquals("2", Num.format(2.0001, 2, Locale.US))
        assertEquals("1,25", Num.format(1.25, 2, Locale.GERMANY))
        assertEquals(1.5, Num.parse("1,5")!!, 1e-9)
        assertNull(Num.parse("abc")); assertNull(Num.parse(" "))
    }

    // ---- water
    @Test fun waterProgressAndSlots() {
        assertEquals(0.5f, WaterMath.progress(1000, 2000), 1e-6f)
        assertEquals(1f, WaterMath.progress(3000, 2000), 1e-6f)
        assertEquals(0f, WaterMath.progress(500, 0), 1e-6f)
        assertEquals(listOf("09:00", "11:00", "13:00", "15:00", "17:00", "19:00", "21:00").map { t(it) }, WaterMath.reminderTimes(t("09:00"), t("21:00"), 120))
        assertEquals(listOf(t("22:00"), t("23:30")), WaterMath.reminderTimes(t("22:00"), t("23:59"), 90)) // no wrap past midnight
        assertTrue(WaterMath.reminderTimes(t("21:00"), t("09:00"), 60).isEmpty())
        assertTrue(WaterMath.reminderTimes(t("09:00"), t("10:00"), 5).isEmpty()) // too frequent
        assertEquals("1.5 L", WaterMath.formatMl(1500).replace(',', '.'))
        assertEquals("250 ml", WaterMath.formatMl(250))
        assertEquals(setOf(d("2026-11-01")), WaterMath.goalDays(mapOf(d("2026-11-01") to 2000, d("2026-11-02") to 1999), 2000))
    }

    // ---- medicine
    @Test fun medicineEncodingAndActiveDays() {
        val times = listOf(t("20:00"), t("08:00"), t("08:00"))
        assertEquals("08:00,20:00", MedicineMath.encodeTimes(times))
        assertEquals(listOf(t("08:00"), t("20:00")), MedicineMath.decodeTimes("20:00, 08:00,bad"))
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), MedicineMath.decodeDays(MedicineMath.encodeDays(setOf(DayOfWeek.FRIDAY, DayOfWeek.MONDAY))))
        val s = MedicineSchedule(listOf(t("08:00")), setOf(DayOfWeek.MONDAY), d("2026-11-02"), d("2026-11-30"))
        assertTrue(MedicineMath.isActiveOn(s, d("2026-11-09"))) // Monday in range
        assertFalse(MedicineMath.isActiveOn(s, d("2026-11-10"))) // Tuesday
        assertFalse(MedicineMath.isActiveOn(s, d("2026-10-26"))) // Monday before start
        assertFalse(MedicineMath.isActiveOn(s, d("2026-12-07"))) // Monday after end
        assertEquals(listOf(t("08:00")), MedicineMath.dosesOn(s.copy(days = emptySet()), d("2026-11-10")))
    }

    @Test fun doseStatusAndAdherence() {
        val at = LocalDateTime.parse("2026-11-27T08:00")
        assertEquals(DoseStatus.Upcoming, MedicineMath.status(at, null, at.minusMinutes(1)))
        assertEquals(DoseStatus.Due, MedicineMath.status(at, null, at.plusMinutes(59)))
        assertEquals(DoseStatus.Missed, MedicineMath.status(at, null, at.plusMinutes(60)))
        assertEquals(DoseStatus.Taken, MedicineMath.status(at, DoseStatus.Taken, at.plusDays(2)))
        assertEquals(DoseStatus.Skipped, MedicineMath.status(at, DoseStatus.Skipped, at.minusHours(1)))
        assertEquals(50, MedicineMath.adherence(listOf(DoseStatus.Taken, DoseStatus.Missed, DoseStatus.Upcoming, DoseStatus.Due)))
        assertEquals(33, MedicineMath.adherence(listOf(DoseStatus.Taken, DoseStatus.Missed, DoseStatus.Skipped)))
        assertNull(MedicineMath.adherence(listOf(DoseStatus.Upcoming)))
    }

    // ---- cooking
    @Test fun sameKindConversions() {
        assertEquals(1000.0, CookingMath.convert(1.0, CookUnit.KG, CookUnit.G, MeasureSystem.US)!!, 1e-9)
        assertEquals(3.0, CookingMath.convert(1.0, CookUnit.TBSP, CookUnit.TSP, MeasureSystem.US)!!, 1e-9)
        assertEquals(16.0, CookingMath.convert(1.0, CookUnit.CUP, CookUnit.TBSP, MeasureSystem.US)!!, 1e-9)
        assertEquals(236.5882365, CookingMath.convert(1.0, CookUnit.CUP, CookUnit.ML, MeasureSystem.US)!!, 1e-9)
        assertEquals(250.0, CookingMath.convert(1.0, CookUnit.CUP, CookUnit.ML, MeasureSystem.Metric)!!, 1e-9)
        assertEquals(453.59237, CookingMath.convert(1.0, CookUnit.LB, CookUnit.G, MeasureSystem.US)!!, 1e-9)
        assertEquals(8.0, CookingMath.convert(1.0, CookUnit.CUP, CookUnit.FLOZ, MeasureSystem.US)!!, 1e-9)
    }

    @Test fun weightToVolumeNeedsAnIngredient() {
        assertNull(CookingMath.convert(1.0, CookUnit.CUP, CookUnit.G, MeasureSystem.US))
        val flour = CookingMath.ingredients.first { it.name.startsWith("All-purpose") }.gramsPerMl
        val sugar = CookingMath.ingredients.first { it.name == "Granulated sugar" }.gramsPerMl
        val flourCup = CookingMath.convert(1.0, CookUnit.CUP, CookUnit.G, MeasureSystem.US, flour)!!
        val sugarCup = CookingMath.convert(1.0, CookUnit.CUP, CookUnit.G, MeasureSystem.US, sugar)!!
        assertEquals(125.0, flourCup, 3.0) // commonly quoted ~120–130 g
        assertEquals(200.0, sugarCup, 3.0)
        assertTrue(sugarCup > flourCup * 1.4) // same cup, very different weights
        assertEquals(1.0, CookingMath.convert(flourCup, CookUnit.G, CookUnit.CUP, MeasureSystem.US, flour)!!, 1e-9) // round trip
        assertEquals(1000.0, CookingMath.convert(1.0, CookUnit.L, CookUnit.G, MeasureSystem.US, 1.0)!!, 1e-9)
    }

    @Test fun ovenTemperatures() {
        val (c, f, gas) = TempMath.all(180.0, TempUnit.C)!!
        assertEquals(180.0, c, 1e-9); assertEquals(356.0, f, 1e-9); assertEquals(4.0, gas!!, 1e-9)
        assertEquals(204.4, TempMath.all(6.0, TempUnit.GAS)!!.first, 0.1) // gas 6 = 400 °F
        assertEquals(0.5, TempMath.nearestGas(250.0)!!, 1e-9)
        assertNull(TempMath.nearestGas(100.0))
        assertNull(TempMath.all(3.5, TempUnit.GAS)) // not a gas mark
        assertEquals(-40.0, TempMath.all(-40.0, TempUnit.F)!!.first, 1e-9)
        assertEquals("¼", TempMath.gasLabel(0.25))
    }

    // ---- recipes
    @Test fun recipeScalingAndFormatting() {
        assertEquals(1.5, RecipeMath.factor(4.0, 6.0)!!, 1e-9)
        assertNull(RecipeMath.factor(0.0, 6.0)); assertNull(RecipeMath.factor(4.0, 0.0))
        assertEquals("1½", RecipeMath.formatAmount(1.5))
        assertEquals("⅓", RecipeMath.formatAmount(1.0 / 3))
        assertEquals("2¾", RecipeMath.formatAmount(2.75))
        assertEquals("3", RecipeMath.formatAmount(2.99))
        assertEquals("1.4", RecipeMath.formatAmount(1.4).replace(',', '.'))
        assertEquals("12.5", RecipeMath.formatAmount(12.5).replace(',', '.'))
        assertEquals("375", RecipeMath.formatAmount(375.0))
        assertTrue(RecipeMath.needsRounding(1.5, "eggs"))
        assertFalse(RecipeMath.needsRounding(1.5, "cup"))
        assertFalse(RecipeMath.needsRounding(2.0, "pcs"))
    }

    // ---- inventory
    @Test fun inventorySearchAndFilters() {
        val tv = InventoryMath.Searchable("Television", "Electronics", "Living room", "Wall mounted", "SN-1234")
        assertTrue(InventoryMath.matches(tv, "", null, null))
        assertTrue(InventoryMath.matches(tv, "living tele", null, null)) // every word must match somewhere
        assertTrue(InventoryMath.matches(tv, "sn-12", "electronics", "Living Room"))
        assertFalse(InventoryMath.matches(tv, "fridge", null, null))
        assertFalse(InventoryMath.matches(tv, "", "Kitchen", null))
        assertFalse(InventoryMath.matches(tv, "", null, "Bedroom"))
    }

    // ---- plants
    @Test fun plantSchedule() {
        val today = d("2026-11-27")
        assertEquals(today, PlantMath.next(null, 3, today))
        assertEquals(d("2026-11-30"), PlantMath.next(today, 3, today))
        assertEquals(-2, PlantMath.daysUntil(d("2026-11-25"), today))
        assertEquals("Overdue by 2 days", PlantMath.label(-2)); assertEquals("Water today", PlantMath.label(0)); assertEquals("In 4 days", PlantMath.label(4))
        assertEquals(3.0, PlantMath.averageInterval(listOf(d("2026-11-21"), d("2026-11-24"), d("2026-11-27")))!!, 1e-9)
        assertNull(PlantMath.averageInterval(listOf(today)))
    }

    // ---- laundry
    @Test fun laundryTimes() {
        assertEquals(5_000, LaundryMath.remaining(10_000, 0, 5_000))
        assertEquals(0, LaundryMath.remaining(10_000, 0, 20_000))
        assertEquals(7_000, LaundryMath.remaining(null, 7_000, 99_999))
        assertEquals("1:30:00", LaundryMath.format(90 * 60_000L))
        assertEquals("00:01", LaundryMath.format(1)) // never shows 0 while time remains
        assertEquals(0.25f, LaundryMath.progress(4_000, 3_000), 1e-6f)
        assertTrue(LaundryMath.presets.any { it.drying } && LaundryMath.presets.any { !it.drying })
    }

    // ---- parking
    @Test fun parkingFormatting() {
        assertEquals("Just now", ParkingMath.elapsed(0, 30_000))
        assertEquals("45 min", ParkingMath.elapsed(0, 45 * 60_000L))
        assertEquals("2 h 5 min", ParkingMath.elapsed(0, 125 * 60_000L))
        assertEquals("1 d 3 h", ParkingMath.elapsed(0, 27 * 3_600_000L))
        assertEquals("13.082700, 80.270700", ParkingMath.coords(13.0827, 80.2707))
        assertEquals("geo:13.082700,80.270700?q=13.082700,80.270700(Parked%20car)", ParkingMath.geoUri(13.0827, 80.2707))
    }

    // ---- warranty & returns
    @Test fun warrantyDates() {
        val today = d("2026-11-27")
        assertEquals(d("2027-02-28"), WarrantyMath.expiry(d("2027-01-31"), 1)) // short month clamps
        assertEquals(d("2028-11-27"), WarrantyMath.expiry(d("2026-11-27"), 24))
        assertEquals(WarrantyState.Expired, WarrantyMath.state(d("2026-11-26"), today))
        assertEquals(WarrantyState.ExpiringSoon, WarrantyMath.state(d("2026-12-27"), today))
        assertEquals(WarrantyState.Active, WarrantyMath.state(d("2026-12-28"), today))
        assertEquals("2 years", WarrantyMath.durationLabel(24)); assertEquals("18 months", WarrantyMath.durationLabel(18)); assertEquals("1 month", WarrantyMath.durationLabel(1))
        assertEquals("Expires today", WarrantyMath.daysLeftLabel(today, today))
        assertEquals("Expired 1 day ago", WarrantyMath.daysLeftLabel(today.minusDays(1), today))
        assertEquals(LocalDateTime.parse("2026-12-01T09:00"), WarrantyMath.reminderAt(d("2026-12-31"), 30, today.atStartOfDay()))
        assertNull(WarrantyMath.reminderAt(d("2026-12-01"), 30, today.atStartOfDay())) // already past
    }

    @Test fun returnDeadlines() {
        val today = d("2026-11-27")
        assertEquals(d("2026-12-04"), ReturnMath.deadline(today, 7))
        assertEquals("1 day left", ReturnMath.label(d("2026-11-28"), today, ReturnStatus.Pending))
        assertEquals("Last day to return", ReturnMath.label(today, today, ReturnStatus.Pending))
        assertEquals("Return window closed", ReturnMath.label(d("2026-11-26"), today, ReturnStatus.Pending))
        assertEquals("Refunded", ReturnMath.label(d("2026-11-26"), today, ReturnStatus.Refunded))
        assertEquals(LocalDateTime.parse("2026-12-02T09:00"), ReturnMath.reminderStart(d("2026-12-04"), 2))
    }
}

class WaterGoalTest {
    @org.junit.Test fun goalFromWeightActivityAndHeat() {
        val w = com.yourstudio.homeassistant.domain.WaterMath
        org.junit.Assert.assertEquals(2450, w.suggestedGoal(70.0, 0, false))      // 70 × 35
        org.junit.Assert.assertEquals(3450, w.suggestedGoal(70.0, 60, false))     // + 2 × 500
        org.junit.Assert.assertEquals(3950, w.suggestedGoal(70.0, 60, true))      // + 500 heat
        org.junit.Assert.assertEquals(1500, w.suggestedGoal(30.0, 0, false))      // floor
        org.junit.Assert.assertEquals(5000, w.suggestedGoal(150.0, 90, true))     // ceiling
        org.junit.Assert.assertEquals(2100, w.suggestedGoal(60.0, 0, false))
    }
}
