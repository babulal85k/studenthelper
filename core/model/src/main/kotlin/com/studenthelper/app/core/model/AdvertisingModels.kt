package com.studenthelper.app.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class AdPlacement(val placementKey: String, val isBlockedToolOrExportSurface: Boolean) {
    HOME_FEED_NATIVE("HOME_FEED_NATIVE", false),
    JOBS_FEED_NATIVE("JOBS_FEED_NATIVE", false),
    NEWS_FEED_NATIVE("NEWS_FEED_NATIVE", false),
    PHOTO_STUDIO("PHOTO_STUDIO", true),
    DOCUMENT_SCANNER("DOCUMENT_SCANNER", true),
    PDF_WORKSTATION("PDF_WORKSTATION", true),
    FILE_EXPORT("FILE_EXPORT", true),
    DOCUMENT_VAULT("DOCUMENT_VAULT", true)
}

@Serializable
data class AdPlacementConfig(
    val placementKey: String,
    val enabled: Boolean = false,
    val testMode: Boolean = true,
    val frequencyCapPerHour: Int = 4
)

@Serializable
data class CentralAdConfig(
    val platform: String = "ANDROID",
    val globalEnabled: Boolean = false,
    val testMode: Boolean = true,
    val activeCampaigns: Int = 0,
    val placements: List<AdPlacementConfig> = emptyList()
)

/**
 * Enforces ExamSaathi's non-negotiable advertising rules:
 * 1. Never show ads on Photo/Signature Studio, Document Scanner, PDF Workstation, Vault, or File Export.
 * 2. Never use production AdMob unit IDs in debug builds, and never use Google test IDs in release builds.
 * 3. Enforce per-hour frequency caps and central kill-switch.
 */
object AdPolicyEnforcer {
    const val GOOGLE_TEST_NATIVE_AD_UNIT_ID = "ca-app-pub-3940256099942544/2247696110"
    private const val GOOGLE_TEST_PUBLISHER_PREFIX = "ca-app-pub-3940256099942544/"
    private const val ONE_HOUR_MS = 60L * 60L * 1000L

    fun resolveAdUnitId(
        isDebugBuild: Boolean,
        productionAdUnitId: String?,
        testAdUnitId: String = GOOGLE_TEST_NATIVE_AD_UNIT_ID
    ): String? {
        if (isDebugBuild) {
            // Never allow a production AdMob ID in debug/testing builds
            return testAdUnitId.takeIf { it.startsWith(GOOGLE_TEST_PUBLISHER_PREFIX) }
                ?: GOOGLE_TEST_NATIVE_AD_UNIT_ID
        }
        // Release build: reject null, blank, or Google test publisher IDs
        val prod = productionAdUnitId?.trim() ?: return null
        if (prod.isEmpty() || prod.startsWith(GOOGLE_TEST_PUBLISHER_PREFIX)) {
            return null
        }
        return prod
    }

    fun canShowAd(
        placement: AdPlacement,
        config: CentralAdConfig,
        recentImpressionTimestampsMs: List<Long>,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (placement.isBlockedToolOrExportSurface) return false
        if (!config.globalEnabled) return false

        val placementCfg = config.placements.firstOrNull {
            it.placementKey.equals(placement.placementKey, ignoreCase = true)
        } ?: return false

        if (!placementCfg.enabled) return false

        val cap = placementCfg.frequencyCapPerHour.coerceAtLeast(1)
        val windowStart = nowEpochMs - ONE_HOUR_MS
        val impressionsInLastHour = recentImpressionTimestampsMs.count { it in windowStart..nowEpochMs }
        return impressionsInLastHour < cap
    }
}
