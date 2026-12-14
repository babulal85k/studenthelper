package com.studenthelper.app.core.common

/**
 * Ensures zero personal documents, vault metadata, OCR text, or identity numbers
 * ever enter analytics or advertising telemetry.
 */
object PrivacySafeAnalyticsSanitizer {

    private val forbiddenTokens = listOf(
        "document",
        "vault",
        "certificate",
        "ocr",
        "aadhaar",
        "pan",
        "base64",
        "imagebytes",
        "pdfbytes",
        "filename",
        "dob",
        "email",
        "phone",
        "password",
        "token"
    )

    private val aadhaarRegex = Regex("\\b\\d{4}\\s?\\d{4}\\s?\\d{4}\\b")
    private val panRegex = Regex("\\b[A-Z]{5}\\d{4}[A-Z]\\b")

    fun isSafeEvent(eventName: String, properties: Map<String, String> = emptyMap()): Boolean {
        val lowerEvent = eventName.trim().lowercase()
        if (lowerEvent.isEmpty() || forbiddenTokens.any { lowerEvent.contains(it) }) {
            return false
        }
        for ((key, value) in properties) {
            val lowerKey = key.lowercase()
            if (forbiddenTokens.any { lowerKey.contains(it) }) return false
            if (value.length > 200) return false
            if (aadhaarRegex.containsMatchIn(value) || panRegex.containsMatchIn(value)) return false
        }
        return true
    }
}
