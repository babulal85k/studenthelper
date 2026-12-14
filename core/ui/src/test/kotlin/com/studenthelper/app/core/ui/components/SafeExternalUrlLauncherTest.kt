package com.studenthelper.app.core.ui.components

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class SafeExternalUrlLauncherTest {

    @Test
    fun allowsValidHttpsAndHttpUrls() {
        assertThat(SafeExternalUrlLauncher.validateExternalUrl("https://ssc.gov.in/notice.pdf"))
            .isEqualTo("https://ssc.gov.in/notice.pdf")
        assertThat(SafeExternalUrlLauncher.validateExternalUrl("  http://upsc.gov.in/exams  "))
            .isEqualTo("http://upsc.gov.in/exams")
    }

    @Test
    fun rejectsDangerousAndMalformedSchemes() {
        assertThat(SafeExternalUrlLauncher.validateExternalUrl("javascript:alert(1)")).isNull()
        assertThat(SafeExternalUrlLauncher.validateExternalUrl("file:///etc/passwd")).isNull()
        assertThat(SafeExternalUrlLauncher.validateExternalUrl("intent://scan/#Intent;scheme=zxing;end")).isNull()
        assertThat(SafeExternalUrlLauncher.validateExternalUrl("content://com.studenthelper.app.fileprovider/doc")).isNull()
        assertThat(SafeExternalUrlLauncher.validateExternalUrl("tel:+911234567890")).isNull()
        assertThat(SafeExternalUrlLauncher.validateExternalUrl("https://")).isNull()
        assertThat(SafeExternalUrlLauncher.validateExternalUrl("")).isNull()
        assertThat(SafeExternalUrlLauncher.validateExternalUrl(null)).isNull()
    }
}
