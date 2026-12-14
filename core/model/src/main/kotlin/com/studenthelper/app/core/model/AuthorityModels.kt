package com.studenthelper.app.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class AuthorityCategory(val displayName: String) {
    RRB("Railway Recruitment Boards (RRB)"),
    SSC("Staff Selection Commission (SSC)"),
    UPSC("Union Public Service Commission (UPSC)"),
    BANKING("Banking & Insurance"),
    DEFENCE("Defence & Paramilitary"),
    STATE_PSC("State Public Service Commissions"),
    STATE_BOARD("State Recruitment Boards"),
    POLICE("Police & Home Guard"),
    TEACHING("Teaching & TET"),
    PSU("Public Sector Undertakings (PSU)"),
    APPRENTICESHIP("Apprenticeships"),
    OTHER("Other Government Employment")
}

@Serializable
data class RecruitmentAuthority(
    val id: String,
    val code: String,
    val name: String,
    val category: AuthorityCategory,
    val stateCode: String = "IN",
    val officialWebsiteUrl: String
)
