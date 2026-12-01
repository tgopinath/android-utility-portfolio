package com.yourstudio.shared.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdsConfigTest {
    @Test fun blankIdsDisableAds() = assertFalse(AdsConfig.fromBuildConfig("", "", "", "").enabled)

    @Test fun partialConfigOnlyEnablesConfiguredFormats() {
        val c = AdsConfig.fromBuildConfig("banner-id", "", "", "")
        assertTrue(c.enabled)
        assertEquals("banner-id", c.bannerUnitId)
        assertNull(c.interstitialUnitId)
    }

    @Test fun testIdsAreGooglesPublishedOnes() = assertTrue(AdsConfig.Test.bannerUnitId!!.startsWith("ca-app-pub-3940256099942544/"))
}
