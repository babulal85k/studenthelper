package com.studenthelper.app.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LocaleFormatterTest {
    @Test
    fun `formatIsoDate handles blank and valid dates`() {
        assertThat(LocaleFormatter.formatIsoDate(null, "en")).isEqualTo("Not specified")
        assertThat(LocaleFormatter.formatIsoDate(null, "hi", "उपलब्ध नहीं")).isEqualTo("उपलब्ध नहीं")
        assertThat(LocaleFormatter.formatIsoDate("2026-12-12", "en")).contains("2026")
    }

    @Test
    fun `formatCount formats integer cleanly across locales`() {
        val en = LocaleFormatter.formatCount(12500, "en")
        assertThat(en).contains("12")
        val hi = LocaleFormatter.formatCount(12500, "hi")
        assertThat(hi).isNotEmpty()
    }

    @Test
    fun `formatDateTime, formatDecimal, and formatPercentage support all 14 language tags`() {
        val tags = listOf("en", "hi", "hne", "mr", "gu", "pa", "bn", "or", "as", "ur", "ta", "te", "kn", "ml")
        for (tag in tags) {
            val dt = LocaleFormatter.formatDateTime(1734150000000L, tag)
            val dec = LocaleFormatter.formatDecimal(35.5, 1, tag)
            val pct = LocaleFormatter.formatPercentage(0.75f, tag)
            assertThat(dt).isNotEmpty()
            assertThat(dec).isNotEmpty()
            assertThat(pct).isNotEmpty()
            assertThat(LocaleFormatter.localeForLanguageTag(tag).language).isNotEmpty()
        }
    }
}
