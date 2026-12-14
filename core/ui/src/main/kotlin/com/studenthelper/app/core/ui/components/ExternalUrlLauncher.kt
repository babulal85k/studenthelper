package com.studenthelper.app.core.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.net.URI

/**
 * Validates and safely launches external web URLs to prevent Intent redirection
 * (blocks file://, intent://, javascript:, content://, tel:, etc.) and crashes
 * on devices without a matching browser handler.
 */
object SafeExternalUrlLauncher {

    private val ALLOWED_SCHEMES = setOf("https", "http")

    /**
     * Pure JVM-testable URL validator returning a trimmed safe URL string, or null if disallowed.
     */
    fun validateExternalUrl(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = parsed.scheme?.lowercase() ?: return null
        if (scheme !in ALLOWED_SCHEMES) return null
        val host = parsed.host?.trim().orEmpty()
        if (host.isEmpty()) return null
        return trimmed
    }

    /**
     * Opens a validated HTTP(S) URL in the user's browser with safe exception handling.
     */
    fun openUrl(context: Context, rawUrl: String?) {
        val safeUrl = validateExternalUrl(rawUrl)
        if (safeUrl == null) {
            Toast.makeText(
                context,
                "Blocked invalid or unsupported link.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
            }
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(
                context,
                "No browser app available to open this link.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}
