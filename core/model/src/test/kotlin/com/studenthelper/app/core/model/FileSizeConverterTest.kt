package com.studenthelper.app.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class FileSizeConverterTest {

    @Test
    fun parseToBytesHandlesKbAndDecimalMb() {
        assertEquals(50L * 1024L, FileSizeConverter.parseToBytes("50", FileSizeUnit.KB))
        assertEquals(512L * 1024L, FileSizeConverter.parseToBytes("0.5", FileSizeUnit.MB))
        assertEquals(2L * 1024L * 1024L, FileSizeConverter.parseToBytes("2", FileSizeUnit.MB))
        assertNull(FileSizeConverter.parseToBytes("", FileSizeUnit.KB))
        assertNull(FileSizeConverter.parseToBytes("-5", FileSizeUnit.MB))
    }

    @Test
    fun convertInputBetweenUnitsPreservesLogicalSize() {
        assertEquals("0.5", FileSizeConverter.convertInputBetweenUnits("512", FileSizeUnit.KB, FileSizeUnit.MB))
        assertEquals("1536", FileSizeConverter.convertInputBetweenUnits("1.5", FileSizeUnit.MB, FileSizeUnit.KB))
    }

    @Test
    fun formatBytesDisplaysKbUnderOneMbAndMbAtOrAbove() {
        assertEquals("250.0 KB", FileSizeConverter.formatBytes(250L * 1024L))
        assertEquals("1.50 MB", FileSizeConverter.formatBytes(1536L * 1024L))
    }

    @Test
    fun normalizeFileNameSanitizesAndPreservesExtension() {
        assertEquals("SSC_Photo.jpg", FileSizeConverter.normalizeFileName("SSC/Photo", "jpg"))
        assertEquals("Marksheet.pdf", FileSizeConverter.normalizeFileName("Marksheet.pdf", "pdf"))
        assertEquals("Admit_Card.pdf", FileSizeConverter.normalizeFileName("Admit_Card", ".PDF"))
    }
}
