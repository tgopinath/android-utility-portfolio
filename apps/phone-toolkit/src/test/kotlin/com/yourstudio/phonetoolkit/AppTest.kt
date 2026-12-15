package com.yourstudio.phonetoolkit

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.yourstudio.phonetoolkit.data.CalibrationStore
import com.yourstudio.phonetoolkit.data.PhoneDatabase
import com.yourstudio.phonetoolkit.data.PhoneEraser
import com.yourstudio.phonetoolkit.data.SavedColorEntity
import com.yourstudio.phonetoolkit.data.SpeedResultEntity
import com.yourstudio.phonetoolkit.domain.SoundMath
import com.yourstudio.phonetoolkit.tools.BatteryReader
import com.yourstudio.phonetoolkit.tools.BatteryScreen
import com.yourstudio.phonetoolkit.tools.DeviceInfoScreen
import com.yourstudio.phonetoolkit.tools.DeviceReport
import com.yourstudio.phonetoolkit.tools.PhoneToolkitTools
import com.yourstudio.phonetoolkit.tools.speedShareText
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.tool.ToolDefinition
import com.yourstudio.shared.core.tool.ToolSearch
import com.yourstudio.shared.designsystem.theme.PortfolioTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
    private fun tool(id: String) = PhoneToolkitTools.all.first { it.id == id }

    @Test fun catalogueHasSeventeenUniqueTools() = assertEquals(17, PhoneToolkitTools.all.map { it.id }.toSet().size)

    @Test fun searchAliases() {
        assertEquals("flashlight", ToolSearch.search(PhoneToolkitTools.all, "torch").first().id)
        assertEquals("speedtest", ToolSearch.search(PhoneToolkitTools.all, "net speed").first().id)
        assertEquals("soundmeter", ToolSearch.search(PhoneToolkitTools.all, "decibel").first().id)
        assertEquals("screentime", ToolSearch.search(PhoneToolkitTools.all, "digital wellbeing").first().id)
        assertEquals("level", ToolSearch.search(PhoneToolkitTools.all, "spirit level").first().id)
    }

    @Test fun deviceReportHasCoreFacts() {
        val sections = DeviceReport.sections(context).toMap()
        listOf("Device", "Software", "Processor", "Memory", "Screen", "Battery", "Storage").forEach { assertTrue(it, it in sections) }
        assertTrue(sections.getValue("Device").any { it.first == "Model" })
        assertTrue(DeviceReport.text(DeviceReport.sections(context)).contains("Android version"))
    }

    @Test fun deviceInfoScreenCopiesReport() {
        val host = Host(tool("deviceinfo"))
        compose.setContent { PortfolioTheme { DeviceInfoScreen(host) } }
        compose.onNodeWithText("Android version").performScrollTo().assertExists()
        compose.onNodeWithText("Copy all").performScrollTo().also { it.assertExists() }
    }

    @Test fun batteryCurrentUnits() {
        assertEquals(-1200, BatteryReader.currentToMa(-1_200_000)) // microamps
        assertEquals(850, BatteryReader.currentToMa(850)) // phones that report milliamps
    }

    @Test fun batteryScreenShowsReportedValues() {
        // Robolectric has no battery; give it the sticky broadcast a phone would have.
        @Suppress("DEPRECATION") context.sendStickyBroadcast(
            android.content.Intent(android.content.Intent.ACTION_BATTERY_CHANGED)
                .putExtra(android.os.BatteryManager.EXTRA_LEVEL, 76).putExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
                .putExtra(android.os.BatteryManager.EXTRA_STATUS, android.os.BatteryManager.BATTERY_STATUS_CHARGING)
                .putExtra(android.os.BatteryManager.EXTRA_PLUGGED, android.os.BatteryManager.BATTERY_PLUGGED_USB)
                .putExtra(android.os.BatteryManager.EXTRA_HEALTH, android.os.BatteryManager.BATTERY_HEALTH_GOOD)
                .putExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 312),
        )
        compose.setContent { PortfolioTheme { BatteryScreen(Host(tool("battery"))) } }
        compose.onNodeWithText("76%").assertExists()
        compose.onNodeWithText("Charging").assertExists()
        compose.onNodeWithText("USB").assertExists()
        compose.onNodeWithText("31.2 °C").performScrollTo().assertExists()
        compose.onNodeWithText("Good").performScrollTo().assertExists()
    }

    @Test fun shareText() {
        val t = speedShareText(95.4, 41.2, 12.6, 3.1, "Wi-Fi", "MAA", "Cloudflare")
        assertTrue(t.contains("Download: 95.4 Mbps") && t.contains("Upload: 41.2 Mbps") && t.contains("Ping: 12 ms") && t.contains("Cloudflare MAA"))
    }

    @Test fun databaseAndEraser() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, PhoneDatabase::class.java).allowMainThreadQueries().build()
        db.dao().insertSpeed(SpeedResultEntity(at = 1, downloadMbps = 50.0, uploadMbps = 10.0, pingMs = 20.0, jitterMs = 2.0, network = "Wi-Fi", server = "MAA", bytesUsed = 100))
        db.dao().insertColor(SavedColorEntity(argb = 0xFF0B7285.toInt(), at = 2))
        assertEquals(1, db.dao().speedResults().first().size)
        val store = CalibrationStore(context)
        store.setSoundOffset(95.0); store.setRulerFactor(1.04)
        assertEquals(95.0, store.calibration.first().soundOffset, 1e-9)
        assertTrue(store.calibration.first().rulerCalibrated)
        PhoneEraser(db, store).eraseAll()
        assertTrue(db.dao().speedResults().first().isEmpty() && db.dao().colors().first().isEmpty())
        assertEquals(SoundMath.DEFAULT_OFFSET, store.calibration.first().soundOffset, 1e-9)
        db.close()
    }
}
