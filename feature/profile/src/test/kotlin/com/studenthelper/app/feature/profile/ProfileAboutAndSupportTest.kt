package com.studenthelper.app.feature.profile

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import org.junit.Test

class ProfileAboutAndSupportTest {

    @Test
    fun `buildDiagnosticsSummary includes version, build code, and language without sensitive data`() {
        val summary = buildDiagnosticsSummary(
            metadata = AppBuildMetadata(versionName = "1.0.0", versionCode = 7L),
            languageCode = "hi"
        )

        assertThat(summary).contains("StudentHelper v1.0.0 (7)")
        assertThat(summary).contains("Language: hi")
        assertThat(summary).doesNotContain(DEVELOPER_SUPPORT_EMAIL)
    }

    @Test
    fun `readAppBuildMetadata falls back safely when package lookup fails`() {
        val ctx = mockk<Context>()
        val pm = mockk<PackageManager>()
        every { ctx.packageName } returns "com.studenthelper.app"
        every { ctx.packageManager } returns pm
        every { pm.getPackageInfo("com.studenthelper.app", 0) } throws PackageManager.NameNotFoundException()

        val metadata = readAppBuildMetadata(ctx)

        assertThat(metadata.versionName).isEqualTo("1.0.0")
        assertThat(metadata.versionCode).isEqualTo(1L)
    }

    @Test
    fun `readAppBuildMetadata reads versionName from PackageInfo when available`() {
        val ctx = mockk<Context>()
        val pm = mockk<PackageManager>()
        val info = PackageInfo().apply {
            versionName = "2.4.1"
            @Suppress("DEPRECATION")
            versionCode = 24
        }
        every { ctx.packageName } returns "com.studenthelper.app"
        every { ctx.packageManager } returns pm
        every { pm.getPackageInfo("com.studenthelper.app", 0) } returns info

        val metadata = readAppBuildMetadata(ctx)

        assertThat(metadata.versionName).isEqualTo("2.4.1")
        assertThat(DEVELOPER_SUPPORT_EMAIL).isEqualTo("madhukarbabulal5@gmail.com")
    }

    @Test
    fun `buildPrivacyPolicyPlainText formats sections and includes contact email`() {
        val text = buildPrivacyPolicyPlainText(
            title = "Privacy Policy",
            updatedLine = "Effective: December 14, 2026",
            sections = listOf(
                "1. Zero Data Collection" to "100% offline",
                "5. Contact" to "Email: $DEVELOPER_SUPPORT_EMAIL"
            )
        )

        assertThat(PRIVACY_POLICY_SECTIONS).hasSize(5)
        assertThat(text).contains("StudentHelper — Privacy Policy")
        assertThat(text).contains("1. Zero Data Collection")
        assertThat(text).contains(DEVELOPER_SUPPORT_EMAIL)
    }
}
