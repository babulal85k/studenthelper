package com.studenthelper.app.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class SupportedLanguage(
    val code: String,
    val englishName: String,
    val nativeName: String,
    val scriptLabel: String,
    val isRtl: Boolean = false
) {
    ENGLISH("en", "English", "English", "Latin"),
    HINDI("hi", "Hindi", "हिन्दी", "Devanagari"),
    CHHATTISGARHI("hne", "Chhattisgarhi", "छत्तीसगढ़ी", "Devanagari"),
    MARATHI("mr", "Marathi", "मराठी", "Devanagari"),
    GUJARATI("gu", "Gujarati", "ગુજરાતી", "Gujarati"),
    PUNJABI("pa", "Punjabi", "ਪੰਜਾਬੀ", "Gurmukhi"),
    BENGALI("bn", "Bengali", "বাংলা", "Bengali"),
    ODIA("or", "Odia", "ଓଡ଼ିଆ", "Odia"),
    ASSAMESE("as", "Assamese", "অসমীয়া", "Assamese"),
    URDU("ur", "Urdu", "اردو", "Arabic", isRtl = true),
    TAMIL("ta", "Tamil", "தமிழ்", "Tamil"),
    TELUGU("te", "Telugu", "తెలుగు", "Telugu"),
    KANNADA("kn", "Kannada", "ಕನ್ನಡ", "Kannada"),
    MALAYALAM("ml", "Malayalam", "മലയാളം", "Malayalam");

    /** Stable BCP 47 tag for Android LocaleList / localeConfig resolution. */
    val bcp47Tag: String get() = code

    companion object {
        fun fromCode(code: String?): SupportedLanguage =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) } ?: ENGLISH
    }
}
