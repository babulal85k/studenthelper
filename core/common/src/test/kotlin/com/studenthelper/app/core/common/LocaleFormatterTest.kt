package com.studenthelper.app.core.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LocaleFormatterTest {
    @Test
    fun `formatIsoDate handles blank and valid dates`() {
        assertThat(LocaleFormatter.formatIsoDate(null, "en")).isEqualTo("Not specified")
        assertThat(LocaleFormatter.formatIsoDate("2026-12-12", "en")).contains("2026")
    }

    @Test
    fun `formatCount formats integer cleanly`() {
        val formatted = LocaleFormatter.formatCount(12500, "en")
        assertThat(formatted).contains("12")
    }
}
