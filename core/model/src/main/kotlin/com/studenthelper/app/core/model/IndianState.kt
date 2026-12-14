package com.studenthelper.app.core.model

import kotlinx.serialization.Serializable

@Serializable
data class IndianState(
    val code: String,
    val name: String,
    val isUnionTerritory: Boolean = false
)

object IndianStatesRegistry {
    val CENTRAL = IndianState(code = "IN", name = "Central Government (All India)")

    val allRegions: List<IndianState> = listOf(
        CENTRAL,
        IndianState("AP", "Andhra Pradesh"),
        IndianState("AR", "Arunachal Pradesh"),
        IndianState("AS", "Assam"),
        IndianState("BR", "Bihar"),
        IndianState("CG", "Chhattisgarh"),
        IndianState("GA", "Goa"),
        IndianState("GJ", "Gujarat"),
        IndianState("HR", "Haryana"),
        IndianState("HP", "Himachal Pradesh"),
        IndianState("JH", "Jharkhand"),
        IndianState("KA", "Karnataka"),
        IndianState("KL", "Kerala"),
        IndianState("MP", "Madhya Pradesh"),
        IndianState("MH", "Maharashtra"),
        IndianState("MN", "Manipur"),
        IndianState("ML", "Meghalaya"),
        IndianState("MZ", "Mizoram"),
        IndianState("NL", "Nagaland"),
        IndianState("OD", "Odisha"),
        IndianState("PB", "Punjab"),
        IndianState("RJ", "Rajasthan"),
        IndianState("SK", "Sikkim"),
        IndianState("TN", "Tamil Nadu"),
        IndianState("TS", "Telangana"),
        IndianState("TR", "Tripura"),
        IndianState("UP", "Uttar Pradesh"),
        IndianState("UK", "Uttarakhand"),
        IndianState("WB", "West Bengal"),
        IndianState("AN", "Andaman and Nicobar Islands", isUnionTerritory = true),
        IndianState("CH", "Chandigarh", isUnionTerritory = true),
        IndianState("DN", "Dadra and Nagar Haveli and Daman and Diu", isUnionTerritory = true),
        IndianState("DL", "Delhi (NCT)", isUnionTerritory = true),
        IndianState("JK", "Jammu and Kashmir", isUnionTerritory = true),
        IndianState("LA", "Ladakh", isUnionTerritory = true),
        IndianState("LD", "Lakshadweep", isUnionTerritory = true),
        IndianState("PY", "Puducherry", isUnionTerritory = true)
    )
}
