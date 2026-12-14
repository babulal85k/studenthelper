package com.studenthelper.app.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.studenthelper.app.core.model.AdPlacement
import com.studenthelper.app.core.model.AdPolicyEnforcer
import com.studenthelper.app.core.model.CentralAdConfig

/**
 * Policy-guarded native advertisement container.
 * - Strictly refuses to render on tool/scanner/PDF/export/vault placements.
 * - Always displays a clear "Sponsored · Advertisement" badge so ads are never disguised as official notices.
 */
@Composable
fun SponsoredNativeAdSlot(
    placement: AdPlacement,
    adConfig: CentralAdConfig,
    isDebugBuild: Boolean,
    productionAdUnitId: String?,
    recentImpressionTimestampsMs: List<Long>,
    modifier: Modifier = Modifier,
    adContent: @Composable (resolvedAdUnitId: String) -> Unit = { unitId ->
        Text(
            text = if (isDebugBuild) {
                "AdMob Test Native Slot ($unitId)"
            } else {
                "Sponsored Partner Placement"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
) {
    if (!AdPolicyEnforcer.canShowAd(placement, adConfig, recentImpressionTimestampsMs)) {
        return
    }
    val resolvedUnitId = AdPolicyEnforcer.resolveAdUnitId(
        isDebugBuild = isDebugBuild,
        productionAdUnitId = productionAdUnitId
    ) ?: return

    Card(
        modifier = modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.extraSmall
                ) {
                    Text(
                        text = "Sponsored · Advertisement",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = "Not an official government notice",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            adContent(resolvedUnitId)
        }
    }
}
