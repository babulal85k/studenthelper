package com.studenthelper.app.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RegistryTests {
    @Test
    fun `supported languages includes all 14 required Indian languages`() {
        assertEquals(14, SupportedLanguage.entries.size)
        assertTrue(SupportedLanguage.URDU.isRtl)
        assertEquals(SupportedLanguage.HINDI, SupportedLanguage.fromCode("hi"))
        assertEquals(SupportedLanguage.ENGLISH, SupportedLanguage.fromCode("unknown"))
    }

    @Test
    fun `indian states registry includes central plus all 28 states and 8 union territories`() {
        assertEquals(37, IndianStatesRegistry.allRegions.size)
        assertEquals("IN", IndianStatesRegistry.CENTRAL.code)
        assertTrue(IndianStatesRegistry.allRegions.any { it.code == "CG" && !it.isUnionTerritory })
        assertTrue(IndianStatesRegistry.allRegions.any { it.code == "DL" && it.isUnionTerritory })
    }
}
