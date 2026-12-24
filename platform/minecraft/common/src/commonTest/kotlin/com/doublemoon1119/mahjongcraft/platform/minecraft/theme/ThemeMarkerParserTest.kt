package com.doublemoon1119.mahjongcraft.platform.minecraft.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 主題標記的讀取。 */
class ThemeMarkerParserTest {
    /** 每個類別都能以標記文字讀出。 */
    @Test
    fun `every category is read from its marker name`() {
        ThemeCategory.entries.forEach { assertEquals(it, ThemeMarkerParser.parse("""{"type":"${it.markerName}"}""")) }
    }

    /** 不認得的欄位不影響讀取。 */
    @Test
    fun `unknown fields are ignored`() {
        assertEquals(ThemeCategory.INTERFACE, ThemeMarkerParser.parse("""{"type":"interface","author":"someone","version":2}"""))
    }

    /** 沒有寫類別、類別不是文字、類別不認得，或內容不是物件時拒絕。 */
    @Test
    fun `markers without a known type are rejected`() {
        listOf("{}", """{"type":1}""", """{"type":null}""", """{"type":["interface"]}""", """{"type":"Interface"}""", """{"type":"sound"}""", "[]", "{").forEach { marker ->
            assertFailsWith<IllegalArgumentException>(marker) { ThemeMarkerParser.parse(marker) }
        }
    }
}
