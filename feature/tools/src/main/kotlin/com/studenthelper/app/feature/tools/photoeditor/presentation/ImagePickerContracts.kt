package com.studenthelper.app.feature.tools.photoeditor.presentation

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract

data class PickedDocumentResult(
    val uri: Uri,
    val intentFlags: Int
)

/**
 * Custom OpenDocument contract that preserves the returned [Intent.getFlags] so callers
 * only request persistable URI permissions when the provider explicitly granted
 * [Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION].
 */
class OpenImageDocumentContract : ActivityResultContract<Array<String>, PickedDocumentResult?>() {

    override fun createIntent(context: Context, input: Array<String>): Intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            if (input.isNotEmpty()) {
                putExtra(Intent.EXTRA_MIME_TYPES, input)
            }
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }

    override fun parseResult(resultCode: Int, intent: Intent?): PickedDocumentResult? {
        if (resultCode != Activity.RESULT_OK || intent == null) return null
        val uri = intent.data ?: return null
        return PickedDocumentResult(uri = uri, intentFlags = intent.flags)
    }

    companion object {
        val SUPPORTED_IMAGE_MIMES = arrayOf(
            "image/jpeg",
            "image/png",
            "image/webp",
            "image/*"
        )

        /**
         * Safely takes persistable read permission ONLY when the returned intent carries
         * [Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION], avoiding crashes on providers that
         * only grant temporary URI permissions.
         */
        fun retainPersistableReadPermissionIfGranted(
            context: Context,
            result: PickedDocumentResult
        ) {
            val hasPersistableFlag =
                (result.intentFlags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0
            if (!hasPersistableFlag) return
            val readFlags = result.intentFlags and Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (readFlags == 0) return
            runCatching {
                context.contentResolver.takePersistableUriPermission(result.uri, readFlags)
            }
        }
    }
}
