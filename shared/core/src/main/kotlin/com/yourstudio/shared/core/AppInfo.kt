package com.yourstudio.shared.core

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.yourstudio.shared.core.tool.ToolCategory
import com.yourstudio.shared.core.tool.ToolDefinition

/** Identity and catalogue of one app in the portfolio. Each app provides one via Hilt. */
@Immutable
data class AppInfo(
    val appName: String,
    val tagline: String,
    val logo: ImageVector,
    /** Brand accent used for the logo tile and onboarding art; UI chrome uses shared tokens. */
    val brandColor: Color,
    val categories: List<ToolCategory>,
    val tools: List<ToolDefinition>,
    val onboardingPoints: List<String>,
    val privacyPolicyUrl: String?,
    val contactEmail: String?,
    val packageName: String,
    val versionName: String,
    /** False for apps without reminders/timers: hides the notification setting. */
    val usesNotifications: Boolean = false,
    /** Libraries this app adds on top of [OpenSourceNotice.COMMON]; listed in Settings → Privacy. */
    val openSourceNotices: List<OpenSourceNotice> = emptyList(),
) {
    fun tool(id: String): ToolDefinition? = tools.firstOrNull { it.id == id }
}

/** Attribution for a bundled open-source library, as its licence requires. */
@Immutable
data class OpenSourceNotice(val name: String, val copyright: String, val licence: String, val url: String) {
    companion object {
        const val APACHE_2 = "Apache License 2.0"

        /** Used by every app in the portfolio. */
        val COMMON = listOf(
            OpenSourceNotice("AndroidX and Jetpack Compose", "Copyright The Android Open Source Project", APACHE_2, "https://developer.android.com/jetpack/androidx"),
            OpenSourceNotice("Kotlin and kotlinx.coroutines", "Copyright JetBrains s.r.o. and Kotlin contributors", APACHE_2, "https://github.com/Kotlin/kotlinx.coroutines"),
            OpenSourceNotice("Dagger and Hilt", "Copyright The Dagger Authors", APACHE_2, "https://github.com/google/dagger"),
        )

        val ZXING = OpenSourceNotice("ZXing", "Copyright ZXing authors", APACHE_2, "https://github.com/zxing/zxing")
    }
}
