package com.studenthelper.app.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class SupportedLanguage(
    val code: String,
    val englishName: String,
    val nativeName: String,
    val isRtl: Boolean = false
) {
    ENGLISH("en", "English", "English"),
    HINDI("hi", "Hindi", "हिन्दी"),
    CHHATTISGARHI("hne", "Chhattisgarhi", "छत्तीसगढ़ी"),
    MARATHI("mr", "Marathi", "मराठी"),
    GUJARATI("gu", "Gujarati", "ગુજરાતી"),
    PUNJABI("pa", "Punjabi", "ਪੰਜਾਬੀ"),
    BENGALI("bn", "Bengali", "বাংলা"),
    ODIA("or", "Odia", "ଓଡ଼ିଆ"),
    ASSAMESE("as", "Assamese", "অসমীয়া"),
    URDU("ur", "Urdu", "اردو", isRtl = true),
    TAMIL("ta", "Tamil", "தமிழ்"),
    TELUGU("te", "Telugu", "తెలుగు"),
    KANNADA("kn", "Kannada", "ಕನ್ನಡ"),
    MALAYALAM("ml", "Malayalam", "മലയാളം");

    companion object {
        fun fromCode(code: String?): SupportedLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ENGLISH
    }
}
