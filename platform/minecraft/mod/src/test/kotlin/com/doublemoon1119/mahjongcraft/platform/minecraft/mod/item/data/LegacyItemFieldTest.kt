package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.item.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** [readOrMigrateLegacyField] 何時轉換舊標籤。 */
class LegacyItemFieldTest {
    /** 自己的欄位有值時不讀舊標籤，也不轉換。 */
    @Test
    fun `own value wins without reading the old tag`() {
        val migrated = mutableListOf<String>()

        val value = readOrMigrateLegacyField(current = "p1", legacy = { error("The old tag is read") }, migrate = migrated::add)

        assertEquals("p1", value)
        assertEquals(emptyList(), migrated)
    }

    /** 只有舊標籤時轉換一次並回傳它的值。 */
    @Test
    fun `old tag is migrated when the own value is missing`() {
        val migrated = mutableListOf<String>()

        val value = readOrMigrateLegacyField(current = null, legacy = { "m5" }, migrate = migrated::add)

        assertEquals("m5", value)
        assertEquals(listOf("m5"), migrated)
    }

    /** 兩者都沒有時為 null，不轉換。 */
    @Test
    fun `nothing stored reads as null`() {
        val migrated = mutableListOf<String>()

        assertNull(readOrMigrateLegacyField<String>(current = null, legacy = { null }, migrate = migrated::add))
        assertEquals(emptyList(), migrated)
    }
}
