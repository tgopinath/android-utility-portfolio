package com.yourstudio.homeassistant

import com.yourstudio.homeassistant.data.HealthConnectWater
import com.yourstudio.homeassistant.data.WaterLogEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HealthConnectWaterTest {
    @Test fun drinkBecomesHydrationRecord() {
        val at = Instant.parse("2026-12-16T04:30:00Z")
        val r = HealthConnectWater.record(WaterLogEntity(id = 42, at = at.toEpochMilli(), date = "2026-12-16", ml = 250), ZoneId.of("Asia/Kolkata"))
        assertEquals(250.0, r.volume.inMilliliters, 1e-9)
        assertEquals(at, r.startTime)
        assertEquals(at.plusSeconds(60), r.endTime)
        assertEquals(ZoneOffset.ofHoursMinutes(5, 30), r.startZoneOffset)
        assertEquals("water-42", r.metadata.clientRecordId)
        assertEquals(1L, r.metadata.clientRecordVersion)
    }
}
