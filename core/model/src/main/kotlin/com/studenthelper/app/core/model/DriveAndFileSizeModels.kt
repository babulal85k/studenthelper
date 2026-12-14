package com.studenthelper.app.core.model

import java.util.Locale
import kotlin.math.roundToLong

enum class FileSizeUnit(val label: String, val bytesPerUnit: Long) {
    KB("KB", 1024L),
    MB("MB", 1024L * 1024L)
}

object FileSizeConverter {

    /**
     * Parses a user-entered numeric string (e.g. "50" KB, "0.5" MB, "1.25" MB) into exact bytes.
     * Returns null when empty or invalid/non-positive.
     */
    fun parseToBytes(rawInput: String, unit: FileSizeUnit): Long? {
        val value = rawInput.trim().toDoubleOrNull() ?: return null
        if (!value.isFinite() || value <= 0.0) return null
        val bytes = (value * unit.bytesPerUnit).roundToLong()
        return bytes.takeIf { it > 0L }
    }

    /**
     * Parses user input into whole kilobytes (minimum 1 KB when valid).
     */
    fun parseToKilobytes(rawInput: String, unit: FileSizeUnit): Int? {
        val bytes = parseToBytes(rawInput, unit) ?: return null
        return ((bytes + 1023L) / 1024L).toInt().coerceAtLeast(1)
    }

    /**
     * Converts a byte count into a human-friendly KB or MB display label.
     */
    fun formatBytes(sizeBytes: Long): String {
        val safe = sizeBytes.coerceAtLeast(0L)
        return if (safe >= 1024L * 1024L) {
            String.format(Locale.US, "%.2f MB", safe / (1024.0 * 1024.0))
        } else {
            String.format(Locale.US, "%.1f KB", safe / 1024.0)
        }
    }

    /**
     * Converts a size value string when toggling between KB and MB units.
     */
    fun convertInputBetweenUnits(rawInput: String, from: FileSizeUnit, to: FileSizeUnit): String {
        if (from == to) return rawInput
        val bytes = parseToBytes(rawInput, from) ?: return ""
        return when (to) {
            FileSizeUnit.KB -> ((bytes + 512L) / 1024L).coerceAtLeast(1L).toString()
            FileSizeUnit.MB -> {
                val mb = bytes.toDouble() / (1024.0 * 1024.0)
                String.format(Locale.US, "%.2f", mb).trimEnd('0').trimEnd('.')
            }
        }
    }

    /**
     * Ensures a user-renamed file keeps a safe filename and preserves the expected extension.
     */
    fun normalizeFileName(rawName: String, defaultExtension: String): String {
        val cleaned = rawName.trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim('.')
        val ext = defaultExtension.trim().trimStart('.').lowercase(Locale.US)
        if (cleaned.isEmpty()) {
            return "StudentHelper_${System.currentTimeMillis()}.$ext"
        }
        return if (ext.isNotEmpty() && !cleaned.lowercase(Locale.US).endsWith(".$ext")) {
            "$cleaned.$ext"
        } else {
            cleaned
        }
    }
}

data class GoogleDriveItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long = 0L,
    val modifiedTime: String? = null,
    val webViewLink: String? = null
) {
    val isFolder: Boolean get() = mimeType == FOLDER_MIME_TYPE
    val isImage: Boolean get() = mimeType.startsWith("image/", ignoreCase = true)
    val isPdf: Boolean get() = mimeType.equals("application/pdf", ignoreCase = true)

    companion object {
        const val FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"
    }
}

data class GoogleDriveFolderRef(
    val id: String,
    val name: String
)
