package com.yourstudio.shared.analytics

import android.content.Context
import android.os.Bundle
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Product analytics. Events carry tool ids and screen names only — never user input,
 * amounts, names, notes or file contents.
 */
interface Analytics {
    fun screen(name: String)
    fun toolOpened(toolId: String)
    fun event(name: String, params: Map<String, String> = emptyMap())
    fun setCollectionEnabled(enabled: Boolean)
}

interface CrashReporter {
    fun record(throwable: Throwable)
    fun setCollectionEnabled(enabled: Boolean)
}

/**
 * Firebase-backed implementation. Without google-services.json Firebase is not
 * initialised, and every call becomes a no-op instead of crashing.
 */
@Singleton
class FirebaseTelemetry @Inject constructor(@ApplicationContext private val context: Context) : Analytics, CrashReporter {

    private val available: Boolean by lazy { FirebaseApp.getApps(context).isNotEmpty() }
    private val analytics by lazy { if (available) FirebaseAnalytics.getInstance(context) else null }
    private val crashlytics by lazy { if (available) FirebaseCrashlytics.getInstance() else null }

    override fun screen(name: String) = log(FirebaseAnalytics.Event.SCREEN_VIEW, mapOf(FirebaseAnalytics.Param.SCREEN_NAME to name))
    override fun toolOpened(toolId: String) = log("tool_open", mapOf("tool_id" to toolId))
    override fun event(name: String, params: Map<String, String>) = log(name, params)

    override fun setCollectionEnabled(enabled: Boolean) {
        analytics?.setAnalyticsCollectionEnabled(enabled)
        crashlytics?.isCrashlyticsCollectionEnabled = enabled
    }

    override fun record(throwable: Throwable) { crashlytics?.recordException(throwable) }

    private fun log(name: String, params: Map<String, String>) {
        val a = analytics ?: return
        a.logEvent(name, Bundle().apply { params.forEach { (k, v) -> putString(k, v.take(100)) } })
    }

    val isConfigured get() = available
}
