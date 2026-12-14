package com.studenthelper.app.core.common

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

object LocaleFormatter {
    val INDIA_TIME_ZONE: TimeZone = TimeZone.getTimeZone("Asia/Kolkata")

    fun localeForLanguageTag(tag: String): Locale {
        val clean = tag.trim().ifEmpty { "en" }
        return Locale.Builder().setLanguage(clean).setRegion("IN").build()
    }

    /**
     * Formats an ISO-8601 date string (yyyy-MM-dd) using locale-aware medium formatting.
     * Numeric eligibility rules/thresholds themselves must remain exact ASCII/numeric values.
     */
    fun formatIsoDate(isoDate: String?, languageTag: String): String {
        if (isoDate.isNullOrBlank()) return "Not specified"
        return runCatching {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = INDIA_TIME_ZONE
                isLenient = false
            }
            val parsed = parser.parse(isoDate.take(10)) ?: return isoDate
            val formatter = SimpleDateFormat("dd MMM yyyy", localeForLanguageTag(languageTag)).apply {
                timeZone = INDIA_TIME_ZONE
            }
            formatter.format(parsed)
        }.getOrDefault(isoDate)
    }

    fun formatCount(value: Int, languageTag: String): String =
        NumberFormat.getIntegerInstance(localeForLanguageTag(languageTag)).format(value)
}
