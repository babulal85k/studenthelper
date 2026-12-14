package com.studenthelper.app.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdPolicyEnforcerTest {

    private val enabledConfig = CentralAdConfig(
        platform = "ANDROID",
        globalEnabled = true,
        testMode = true,
        placements = AdPlacement.entries.map {
            AdPlacementConfig(it.placementKey, enabled = true, testMode = true, frequencyCapPerHour = 2)
        }
    )

    @Test
    fun `never allows ads on photo studio, scanner, pdf workstation, vault, or file export`() {
        assertFalse(AdPolicyEnforcer.canShowAd(AdPlacement.PHOTO_STUDIO, enabledConfig, emptyList()))
        assertFalse(AdPolicyEnforcer.canShowAd(AdPlacement.DOCUMENT_SCANNER, enabledConfig, emptyList()))
        assertFalse(AdPolicyEnforcer.canShowAd(AdPlacement.PDF_WORKSTATION, enabledConfig, emptyList()))
        assertFalse(AdPolicyEnforcer.canShowAd(AdPlacement.FILE_EXPORT, enabledConfig, emptyList()))
        assertFalse(AdPolicyEnforcer.canShowAd(AdPlacement.DOCUMENT_VAULT, enabledConfig, emptyList()))
    }

    @Test
    fun `enforces frequency cap per hour on approved feed placements`() {
        val now = 10_000_000L
        assertTrue(
            AdPolicyEnforcer.canShowAd(
                AdPlacement.JOBS_FEED_NATIVE,
                enabledConfig,
                listOf(now - 60_000L),
                nowEpochMs = now
            )
        )
        assertFalse(
            AdPolicyEnforcer.canShowAd(
                AdPlacement.JOBS_FEED_NATIVE,
                enabledConfig,
                listOf(now - 60_000L, now - 120_000L),
                nowEpochMs = now
            )
        )
        // Old impression > 1 hour ago does not count against current cap
        assertTrue(
            AdPolicyEnforcer.canShowAd(
                AdPlacement.JOBS_FEED_NATIVE,
                enabledConfig,
                listOf(now - 4_000_000L, now - 60_000L),
                nowEpochMs = now
            )
        )
    }

    @Test
    fun `never uses production AdMob ID in debug builds and rejects test IDs in release builds`() {
        val debugId = AdPolicyEnforcer.resolveAdUnitId(
            isDebugBuild = true,
            productionAdUnitId = "ca-app-pub-1111111111111111/2222222222"
        )
        assertEquals(AdPolicyEnforcer.GOOGLE_TEST_NATIVE_AD_UNIT_ID, debugId)

        val releaseWithTestId = AdPolicyEnforcer.resolveAdUnitId(
            isDebugBuild = false,
            productionAdUnitId = AdPolicyEnforcer.GOOGLE_TEST_NATIVE_AD_UNIT_ID
        )
        assertNull(releaseWithTestId)

        val releaseWithProdId = AdPolicyEnforcer.resolveAdUnitId(
            isDebugBuild = false,
            productionAdUnitId = "ca-app-pub-1111111111111111/2222222222"
        )
        assertEquals("ca-app-pub-1111111111111111/2222222222", releaseWithProdId)
    }
}
