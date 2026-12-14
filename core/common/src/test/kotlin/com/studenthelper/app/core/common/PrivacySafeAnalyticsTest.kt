package com.studenthelper.app.core.common

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacySafeAnalyticsTest {

    @Test
    fun `allows anonymous feature navigation events and rejects document or PII telemetry`() {
        assertTrue(
            PrivacySafeAnalyticsSanitizer.isSafeEvent(
                "jobs_feed_opened",
                mapOf("state" to "CG", "language" to "hi")
            )
        )
        assertFalse(
            PrivacySafeAnalyticsSanitizer.isSafeEvent(
                "vault_document_saved",
                mapOf("category" to "PHOTOGRAPH")
            )
        )
        assertFalse(
            PrivacySafeAnalyticsSanitizer.isSafeEvent(
                "search_query",
                mapOf("q" to "1234 5678 9012")
            )
        )
        assertFalse(
            PrivacySafeAnalyticsSanitizer.isSafeEvent(
                "profile_action",
                mapOf("email" to "student@example.com")
            )
        )
    }
}
