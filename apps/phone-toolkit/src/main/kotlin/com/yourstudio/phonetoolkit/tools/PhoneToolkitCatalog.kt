package com.yourstudio.phonetoolkit.tools

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Architecture
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.runtime.Composable
import com.yourstudio.shared.commonui.ToolContentProvider
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.tool.ToolCategory
import com.yourstudio.shared.core.tool.ToolDefinition

object PhoneToolkitTools {
    val Network = ToolCategory("network", "Network")
    val Device = ToolCategory("device", "Device")
    val Sensors = ToolCategory("sensors", "Sensors")
    val Camera = ToolCategory("camera", "Camera & screen")
    val categories = listOf(Network, Device, Sensors, Camera)

    val all = listOf(
        ToolDefinition("speedtest", "Internet Speed Test", "Download, upload and ping on a real speed-test server", Network, Icons.Outlined.NetworkCheck,
            keywords = listOf("speed", "internet", "bandwidth", "mbps", "ping", "broadband", "net speed"), featured = true),
        ToolDefinition("wifi", "Wi-Fi Analyzer", "Nearby networks, signal strength and channels", Network, Icons.Outlined.Wifi,
            keywords = listOf("wifi", "wi-fi", "wlan", "router", "signal", "channel", "dbm")),
        ToolDefinition("datausage", "Data Usage Tracker", "Mobile data and Wi-Fi used per day and month", Network, Icons.Outlined.DataUsage,
            keywords = listOf("data", "mobile data", "usage", "gb", "plan", "internet usage")),
        ToolDefinition("battery", "Battery Monitor", "Level, charging, temperature and health status", Device, Icons.Outlined.BatteryChargingFull,
            keywords = listOf("battery", "charge", "charging", "temperature", "health", "mah"), featured = true),
        ToolDefinition("storage", "Storage Analyzer", "Free space and what's using it", Device, Icons.Outlined.SdStorage,
            keywords = listOf("storage", "space", "memory full", "disk", "gb", "cleanup")),
        ToolDefinition("screentime", "Screen Time Tracker", "Daily and weekly time in each app", Device, Icons.Outlined.HourglassBottom,
            keywords = listOf("screen time", "app usage", "digital wellbeing", "phone addiction", "time spent")),
        ToolDefinition("deviceinfo", "Device Information", "Model, Android version, processor, RAM and screen", Device, Icons.Outlined.Info,
            keywords = listOf("device", "phone info", "specs", "ram", "cpu", "model", "android version", "about phone")),
        ToolDefinition("flashlight", "Flashlight", "Torch with brightness, strobe and SOS", Camera, Icons.Outlined.FlashlightOn,
            keywords = listOf("torch", "flash", "light", "led", "sos", "strobe"), featured = true),
        ToolDefinition("magnifier", "Magnifying Glass", "Enlarge small text with the camera", Camera, Icons.Outlined.ZoomIn,
            keywords = listOf("magnify", "zoom", "small text", "reading", "loupe", "lens")),
        ToolDefinition("colorpicker", "Color Picker", "Pick colours from the camera or a photo", Camera, Icons.Outlined.Colorize,
            keywords = listOf("colour", "color", "hex", "rgb", "palette", "eyedropper", "paint")),
        ToolDefinition("ruler", "Screen Ruler", "Measure small things placed on the screen", Camera, Icons.Outlined.Straighten,
            keywords = listOf("ruler", "measure", "scale", "cm", "inch", "length")),
        ToolDefinition("level", "Level Meter", "Spirit level and angle finder", Sensors, Icons.Outlined.WaterDrop,
            keywords = listOf("level", "spirit level", "bubble", "angle", "tilt", "inclinometer")),
        ToolDefinition("metal", "Metal Detector", "Find iron, steel and magnets with the magnetic sensor", Sensors, Icons.Outlined.Sensors,
            keywords = listOf("metal", "detector", "magnet", "magnetometer", "iron", "steel", "stud finder", "µt", "emf")),
        ToolDefinition("camerameasure", "Camera Measure", "Measure lengths, areas and heights through the camera, with AR where supported", Camera, Icons.Outlined.ViewInAr,
            keywords = listOf("ar", "measure", "tape measure", "distance", "height", "area", "camera ruler", "length", "room size")),
        ToolDefinition("protractor", "Protractor", "Measure angles on the screen", Camera, Icons.Outlined.Architecture,
            keywords = listOf("protractor", "angle", "degree", "measure angle", "geometry")),
        ToolDefinition("compass", "Compass", "Direction and magnetic heading", Sensors, Icons.Outlined.Explore,
            keywords = listOf("compass", "direction", "north", "heading", "vastu")),
        ToolDefinition("soundmeter", "Sound Meter", "Approximate loudness in decibels", Sensors, Icons.Outlined.GraphicEq,
            keywords = listOf("sound", "noise", "decibel", "db", "loud", "volume meter")),
        ToolDefinition("vibration", "Vibration Tester", "Check the vibration motor and try patterns", Sensors, Icons.Outlined.Vibration,
            keywords = listOf("vibrate", "vibration", "haptic", "motor", "buzz")),
    )
}

object PhoneToolkitContent : ToolContentProvider {
    @Composable
    override fun Content(toolId: String, host: ToolHost) {
        when (toolId) {
            "speedtest" -> SpeedTestScreen(host)
            "wifi" -> WifiAnalyzerScreen(host)
            "datausage" -> DataUsageScreen(host)
            "battery" -> BatteryScreen(host)
            "storage" -> StorageScreen(host)
            "screentime" -> ScreenTimeScreen(host)
            "deviceinfo" -> DeviceInfoScreen(host)
            "flashlight" -> FlashlightScreen(host)
            "magnifier" -> MagnifierScreen(host)
            "colorpicker" -> ColorPickerScreen(host)
            "ruler" -> RulerScreen(host)
            "level" -> LevelScreen(host)
            "compass" -> CompassScreen(host)
            "metal" -> MetalDetectorScreen(host)
            "protractor" -> ProtractorScreen(host)
            "camerameasure" -> CameraMeasureScreen(host)
            "soundmeter" -> SoundMeterScreen(host)
            "vibration" -> VibrationScreen(host)
        }
    }
}
