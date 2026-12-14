package com.studenthelper.app.core.network

import com.studenthelper.app.core.common.IoDispatcher
import com.studenthelper.app.core.model.GoogleDriveFolderRef
import com.studenthelper.app.core.model.GoogleDriveItem
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

class GoogleDriveUnauthorizedException(message: String) : IOException(message)

/**
 * Pure OkHttp client for Google Drive REST API v3.
 * Uses the privacy-scoped OAuth2 access token (drive.file scope) so only folders
 * and files created by StudentHelper are accessible.
 */
@Singleton
class GoogleDriveRestClient @Inject constructor(
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    suspend fun ensureRootFolder(
        accessToken: String,
        rootFolderName: String = DEFAULT_ROOT_FOLDER_NAME
    ): GoogleDriveFolderRef = withContext(ioDispatcher) {
        val escaped = escapeDriveQuery(rootFolderName)
        val query = "'root' in parents and mimeType = '${GoogleDriveItem.FOLDER_MIME_TYPE}' and name = '$escaped' and trashed = false"
        val url = DRIVE_FILES_URL.toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("fields", "files(id,name,mimeType)")
            .addQueryParameter("pageSize", "1")
            .build()

        val existing = parseFileList(
            executeJsonObject(
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()
            )
        ).firstOrNull()

        if (existing != null) {
            GoogleDriveFolderRef(id = existing.id, name = existing.name)
        } else {
            val created = createFolderInternal(
                accessToken = accessToken,
                parentFolderId = "root",
                folderName = rootFolderName
            )
            GoogleDriveFolderRef(id = created.id, name = created.name)
        }
    }

    suspend fun listItems(
        accessToken: String,
        folderId: String
    ): List<GoogleDriveItem> = withContext(ioDispatcher) {
        val escapedId = escapeDriveQuery(folderId)
        val query = "'$escapedId' in parents and trashed = false"
        val url = DRIVE_FILES_URL.toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("fields", "files($FILE_FIELDS)")
            .addQueryParameter("orderBy", "folder,modifiedTime desc")
            .addQueryParameter("pageSize", "100")
            .build()

        parseFileList(
            executeJsonObject(
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()
            )
        )
    }

    suspend fun createFolder(
        accessToken: String,
        parentFolderId: String,
        folderName: String
    ): GoogleDriveItem = withContext(ioDispatcher) {
        createFolderInternal(accessToken, parentFolderId, folderName)
    }

    private fun createFolderInternal(
        accessToken: String,
        parentFolderId: String,
        folderName: String
    ): GoogleDriveItem {
        val cleanName = folderName.trim().ifEmpty { "New Folder" }
        val payload = JSONObject()
            .put("name", cleanName)
            .put("mimeType", GoogleDriveItem.FOLDER_MIME_TYPE)
            .put("parents", JSONArray().put(parentFolderId))
            .toString()

        val url = DRIVE_FILES_URL.toHttpUrl().newBuilder()
            .addQueryParameter("fields", FILE_FIELDS)
            .build()

        return parseFileItem(
            executeJsonObject(
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $accessToken")
                    .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            )
        )
    }

    suspend fun uploadFile(
        accessToken: String,
        parentFolderId: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): GoogleDriveItem = withContext(ioDispatcher) {
        val boundary = "studenthelper_${UUID.randomUUID().toString().replace("-", "")}"
        val metadataJson = JSONObject()
            .put("name", fileName.trim().ifEmpty { "StudentHelper_${System.currentTimeMillis()}" })
            .put("mimeType", mimeType)
            .put("parents", JSONArray().put(parentFolderId))
            .toString()

        val bodyBytes = buildMultipartRelatedBody(
            boundary = boundary,
            metadataJson = metadataJson,
            mimeType = mimeType,
            fileBytes = bytes
        )

        val url = DRIVE_UPLOAD_URL.toHttpUrl().newBuilder()
            .addQueryParameter("uploadType", "multipart")
            .addQueryParameter("fields", FILE_FIELDS)
            .build()

        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .post(bodyBytes.toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
            .build()

        parseFileItem(executeJsonObject(request))
    }

    suspend fun renameItem(
        accessToken: String,
        fileId: String,
        newName: String
    ): GoogleDriveItem = withContext(ioDispatcher) {
        val cleanName = newName.trim()
        require(cleanName.isNotEmpty()) { "New name cannot be empty." }
        val payload = JSONObject().put("name", cleanName).toString()
        val url = "$DRIVE_FILES_URL/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("fields", FILE_FIELDS)
            .build()

        parseFileItem(
            executeJsonObject(
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $accessToken")
                    .patch(payload.toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            )
        )
    }

    suspend fun trashItem(
        accessToken: String,
        fileId: String
    ) = withContext(ioDispatcher) {
        val payload = JSONObject().put("trashed", true).toString()
        val url = "$DRIVE_FILES_URL/$fileId".toHttpUrl()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .patch(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (response.code == 401) {
                throw GoogleDriveUnauthorizedException("Google Drive session expired. Please reconnect.")
            }
            if (!response.isSuccessful) {
                throw IOException("Google Drive delete failed (${response.code}): ${response.body.string()}")
            }
        }
    }

    suspend fun downloadFile(
        accessToken: String,
        fileId: String
    ): ByteArray = withContext(ioDispatcher) {
        val url = "$DRIVE_FILES_URL/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("alt", "media")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (response.code == 401) {
                throw GoogleDriveUnauthorizedException("Google Drive session expired. Please reconnect.")
            }
            if (!response.isSuccessful) {
                throw IOException("Google Drive download failed (${response.code})")
            }
            response.body.bytes()
        }
    }

    internal fun buildMultipartRelatedBody(
        boundary: String,
        metadataJson: String,
        mimeType: String,
        fileBytes: ByteArray
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val header1 = "--$boundary\r\n" +
            "Content-Type: application/json; charset=UTF-8\r\n\r\n" +
            "$metadataJson\r\n"
        val header2 = "--$boundary\r\n" +
            "Content-Type: $mimeType\r\n\r\n"
        val footer = "\r\n--$boundary--"

        out.write(header1.toByteArray(Charsets.UTF_8))
        out.write(header2.toByteArray(Charsets.UTF_8))
        out.write(fileBytes)
        out.write(footer.toByteArray(Charsets.UTF_8))
        return out.toByteArray()
    }

    internal fun escapeDriveQuery(value: String): String =
        value.replace("\\", "\\\\").replace("'", "\\'")

    private fun executeJsonObject(request: Request): JSONObject {
        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body.string()
            if (response.code == 401) {
                throw GoogleDriveUnauthorizedException("Google Drive authorization expired. Please reconnect.")
            }
            if (!response.isSuccessful) {
                throw IOException("Google Drive request failed (${response.code}): ${rawBody.take(240)}")
            }
            return JSONObject(rawBody)
        }
    }

    private fun parseFileList(root: JSONObject): List<GoogleDriveItem> {
        val arr = root.optJSONArray("files") ?: return emptyList()
        val list = ArrayList<GoogleDriveItem>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            list.add(parseFileItem(obj))
        }
        return list
    }

    private fun parseFileItem(obj: JSONObject): GoogleDriveItem = GoogleDriveItem(
        id = obj.optString("id"),
        name = obj.optString("name", "Untitled"),
        mimeType = obj.optString("mimeType", "application/octet-stream"),
        sizeBytes = obj.optString("size").toLongOrNull() ?: 0L,
        modifiedTime = obj.optString("modifiedTime").takeIf { it.isNotBlank() },
        webViewLink = obj.optString("webViewLink").takeIf { it.isNotBlank() }
    )

    companion object {
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
        const val DEFAULT_ROOT_FOLDER_NAME = "StudentHelper"
        private const val DRIVE_FILES_URL = "https://www.googleapis.com/drive/v3/files"
        private const val DRIVE_UPLOAD_URL = "https://www.googleapis.com/upload/drive/v3/files"
        private const val FILE_FIELDS = "id,name,mimeType,size,modifiedTime,webViewLink"
        private val JSON_MEDIA_TYPE = "application/json; charset=UTF-8".toMediaType()
    }
}
