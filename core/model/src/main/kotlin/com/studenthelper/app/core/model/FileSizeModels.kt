package com.studenthelper.app.core.model

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.roundToLong

@Serializable
enum class FileSizeUnit(val label: String) {
    KB("KB"),
    MB("MB")
}

object FileSizeConverter {

    const val BYTES_PER_KB = 1024L
    const val BYTES_PER_MB = 1024L * 1024L

    fun parseToBytes(rawValue: String, unit: FileSizeUnit): Long? {
        val parsed = rawValue.trim().toDoubleOrNull() ?: return null
        if (parsed <= 0.0 || !parsed.isFinite()) return null
        return when (unit) {
            FileSizeUnit.KB -> (parsed * BYTES_PER_KB).roundToLong().coerceAtLeast(1L)
            FileSizeUnit.MB -> (parsed * BYTES_PER_MB).roundToLong().coerceAtLeast(1L)
        }
    }

    fun toBytes(rawValue: String, unit: FileSizeUnit): Long? = parseToBytes(rawValue, unit)

    fun parseToKilobytes(rawValue: String, unit: FileSizeUnit): Int? {
        val bytes = parseToBytes(rawValue, unit) ?: return null
        return ((bytes + BYTES_PER_KB - 1L) / BYTES_PER_KB).toInt().coerceAtLeast(1)
    }

    fun toKilobytes(rawValue: String, unit: FileSizeUnit): Int? = parseToKilobytes(rawValue, unit)

    fun convertInputBetweenUnits(rawValue: String, from: FileSizeUnit, to: FileSizeUnit): String {
        if (from == to) return rawValue.trim()
        val parsed = rawValue.trim().toDoubleOrNull() ?: return rawValue.trim()
        if (parsed <= 0.0 || !parsed.isFinite()) return rawValue.trim()
        val converted = when {
            from == FileSizeUnit.KB && to == FileSizeUnit.MB -> parsed / 1024.0
            from == FileSizeUnit.MB && to == FileSizeUnit.KB -> parsed * 1024.0
            else -> parsed
        }
        return if (converted % 1.0 == 0.0) {
            converted.roundToLong().toString()
        } else {
            String.format(Locale.US, "%.2f", converted).trimEnd('0').trimEnd('.')
        }
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= BYTES_PER_MB -> String.format(Locale.US, "%.2f MB", safe.toDouble() / BYTES_PER_MB)
            safe >= BYTES_PER_KB -> String.format(Locale.US, "%.1f KB", safe.toDouble() / BYTES_PER_KB)
            else -> "$safe B"
        }
    }

    fun normalizeFileName(
        rawName: String,
        defaultExtension: String,
        defaultPrefix: String = "StudentHelper_Doc"
    ): String {
        val cleaned = rawName.trim()
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .replace(Regex("""\s+"""), "_")
            .trim('_')
            .take(80)
        val base = cleaned.ifBlank { "${defaultPrefix}_${System.currentTimeMillis()}" }
        val ext = defaultExtension.trim().trimStart('.').lowercase(Locale.US)
        return if (ext.isBlank()) base
        else if (base.lowercase(Locale.US).endsWith(".$ext")) base
        else "$base.$ext"
    }
}
