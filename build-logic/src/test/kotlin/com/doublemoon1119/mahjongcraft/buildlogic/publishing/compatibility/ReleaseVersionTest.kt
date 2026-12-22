package com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 版本的順序與必須相容的上一個版本。 */
class ReleaseVersionTest {
    /** 正式版本在同號碼的開發中版本之後，開發中的版本在預覽版本之後。 */
    @Test
    fun `versions sort by number and then by stage`() {
        val expected = listOf("0.4.0", "0.5.0-beta.2", "0.5.0-beta.10", "0.5.0-SNAPSHOT", "0.5.0", "0.10.0", "1.0.0")

        assertEquals(expected, expected.reversed().map(::ReleaseVersion).sorted().map { it.text })
    }

    /** 主要版本為 0 時只與相同次要版本相容，之後與相同主要版本相容；預覽版本與目前的版本不能作為基準。 */
    @Test
    fun `the baseline is the newest earlier release that must stay compatible`() {
        fun baseline(current: String, vararg released: String) = compatibleBaseline(ReleaseVersion(current), released.map(::ReleaseVersion))?.text

        assertEquals("0.4.1", baseline("0.4.2-SNAPSHOT", "0.4.0", "0.4.1", "0.3.9"))
        assertEquals("0.4.0", baseline("0.4.1", "0.4.1", "0.4.0"))
        assertEquals("1.2.0", baseline("1.3.0-SNAPSHOT", "1.2.0", "0.9.0"))
        assertNull(baseline("0.5.0-SNAPSHOT", "0.4.1"))
        assertNull(baseline("2.0.0-SNAPSHOT", "1.2.0"))
        assertNull(baseline("0.5.0-SNAPSHOT", "0.5.0-beta.1"))
        assertNull(baseline("0.4.0", "0.4.0"))
    }
}
