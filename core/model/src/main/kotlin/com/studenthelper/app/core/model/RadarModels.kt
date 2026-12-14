package com.studenthelper.app.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class RadarStatusBadge {
    DISCOVERED,
    VERIFIED,
    PUBLISHED
}

@Serializable
data class LiveRadarItem(
    val id: String,
    val title: String,
    val authorityCode: String,
    val authorityName: String,
    val stateCodes: List<String> = emptyList(),
    val statusBadge: RadarStatusBadge = RadarStatusBadge.DISCOVERED,
    val isOfficiallyVerified: Boolean = false,
    val category: String = "VACANCY",
    val officialUrl: String? = null,
    val vacancyCount: Int? = null,
    val closingDateIso: String? = null,
    val timestampIso: String = "",
    val note: String? = null
)

@Serializable
data class StateRadarActivity(
    val stateCode: String,
    val verifiedRecruitments: Int = 0,
    val discoveredNotices: Int = 0
)

@Serializable
data class LiveRadarFeed(
    val generatedAtIso: String = "",
    val stateFilter: String? = null,
    val latestDiscoveredNotices: List<LiveRadarItem> = emptyList(),
    val latestVerifiedRecruitments: List<LiveRadarItem> = emptyList(),
    val latestPublishedVacancies: List<LiveRadarItem> = emptyList(),
    val closingSoonApplications: List<LiveRadarItem> = emptyList(),
    val latestResults: List<LiveRadarItem> = emptyList(),
    val latestAdmitCards: List<LiveRadarItem> = emptyList(),
    val recentAnswerKeys: List<LiveRadarItem> = emptyList(),
    val examPostponements: List<LiveRadarItem> = emptyList(),
    val importantCorrections: List<LiveRadarItem> = emptyList(),
    val stateActivity: List<StateRadarActivity> = emptyList()
)
