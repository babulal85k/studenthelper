package com.studenthelper.app.core.network

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class GoogleDriveRestClientTest {

    private val client = GoogleDriveRestClient(Dispatchers.Unconfined)

    @Test
    fun buildMultipartRelatedBodyFormatsMetadataAndBinaryPayload() {
        val boundary = "testboundary123"
        val metadata = """{"name":"Photo.jpg","parents":["folder1"]}"""
        val fileBytes = byteArrayOf(0x01, 0x02, 0x03, 0x04)

        val body = client.buildMultipartRelatedBody(
            boundary = boundary,
            metadataJson = metadata,
            mimeType = "image/jpeg",
            fileBytes = fileBytes
        )
        val text = body.toString(Charsets.UTF_8)

        assertThat(text).startsWith("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n")
        assertThat(text).contains(metadata)
        assertThat(text).contains("\r\n--$boundary\r\nContent-Type: image/jpeg\r\n\r\n")
        assertThat(text).endsWith("\r\n--$boundary--")
    }

    @Test
    fun escapeDriveQueryEscapesSingleQuotesAndBackslashes() {
        assertThat(client.escapeDriveQuery("Rahul's Docs\\2026"))
            .isEqualTo("Rahul\\'s Docs\\\\2026")
    }
}
