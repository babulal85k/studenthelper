package com.studenthelper.app.core.common

import java.text.DateFormat
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object LocaleFormatter {
    val INDIA_TIME_ZONE: TimeZone = TimeZone.getTimeZone("Asia/Kolkata")

    fun localeForLanguageTag(tag: String): Locale {
        val clean = tag.trim().ifEmpty { "en" }
        val base = Locale.forLanguageTag(clean)
        return if (base.country.isEmpty()) {
            Locale.Builder().setLanguage(base.language.ifEmpty { "en" }).setRegion("IN").build()
        } else {
            base
        }
    }

    /**
     * Formats an ISO-8601 date string (yyyy-MM-dd) using locale-aware medium formatting.
     * Numeric storage rules/thresholds remain exact ASCII/numeric values.
     */
    fun formatIsoDate(
        isoDate: String?,
        languageTag: String,
        notSpecifiedFallback: String = "Not specified"
    ): String {
        if (isoDate.isNullOrBlank()) return notSpecifiedFallback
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

    fun formatDateTime(epochMs: Long, languageTag: String): String {
        val locale = localeForLanguageTag(languageTag)
        return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale)
            .apply { timeZone = INDIA_TIME_ZONE }
            .format(Date(epochMs))
    }

    fun formatCount(value: Int, languageTag: String): String =
        NumberFormat.getIntegerInstance(localeForLanguageTag(languageTag)).format(value)

    fun formatDecimal(value: Double, decimals: Int = 1, languageTag: String): String {
        val fmt = NumberFormat.getNumberInstance(localeForLanguageTag(languageTag)).apply {
            minimumFractionDigits = decimals
            maximumFractionDigits = decimals
        }
        return fmt.format(value)
    }

    fun formatPercentage(fraction: Float, languageTag: String): String =
        NumberFormat.getPercentInstance(localeForLanguageTag(languageTag)).format(fraction)
}
