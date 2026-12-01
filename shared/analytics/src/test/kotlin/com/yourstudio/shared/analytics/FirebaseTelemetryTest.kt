package com.yourstudio.shared.analytics

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FirebaseTelemetryTest {
    @Test fun withoutGoogleServicesJsonEverythingIsANoOp() {
        val t = FirebaseTelemetry(ApplicationProvider.getApplicationContext())
        assertFalse(t.isConfigured)
        // None of these may throw when Firebase isn't set up.
        t.screen("home"); t.toolOpened("emi"); t.event("x", mapOf("a" to "b"))
        t.setCollectionEnabled(false); t.record(RuntimeException("test"))
    }
}
