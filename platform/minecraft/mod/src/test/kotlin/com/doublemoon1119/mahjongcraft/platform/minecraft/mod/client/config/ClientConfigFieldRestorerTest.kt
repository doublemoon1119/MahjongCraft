package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 驗證從範本補上設定檔缺少的欄位時只加上缺少的那幾行。 */
class ClientConfigFieldRestorerTest {
    /** 段落裡缺少的欄位連同說明註解補在那個段落的末尾，下一段的說明註解之前。 */
    @Test
    fun `a missing field goes to the end of its section with its comment`() {
        val content = """
            |top = 1
            |
            |[first]
            |a = 1 # player note
            |
            |# Second section.
            |[second]
            |c = 3
            |
        """.trimMargin()

        val restored = restoreMissingClientConfigFields(content, TEMPLATE, FIELDS)

        assertEquals(
            expected = """
                |top = 1
                |
                |[first]
                |a = 1 # player note
                |
                |# About b.
                |b = 2
                |
                |# Second section.
                |[second]
                |c = 3
                |
            """.trimMargin(),
            actual = restored.content,
        )
        assertEquals(listOf("b"), restored.addedKeys)
    }

    /** 最上層缺少的欄位補在第一個段落（連同它的說明註解）之前。 */
    @Test
    fun `a missing top-level field goes before the first section`() {
        val content = TEMPLATE.replace("# About top.\ntop = 1\n\n", "")

        val restored = restoreMissingClientConfigFields(content, TEMPLATE, FIELDS)

        assertEquals(
            expected = """
                |# Header.
                |
                |# About top.
                |top = 1
                |
                |[first]
                |a = 1
                |
                |# About b.
                |b = 2
                |
                |# Second section.
                |[second]
                |c = 3
                |
            """.trimMargin(),
            actual = restored.content,
        )
    }

    /** 整個段落都缺少時，把範本中的整段連同說明註解補在檔案末尾。 */
    @Test
    fun `a missing section is appended whole with its comment`() {
        val content = "top = 9\n\n[first]\na = 1\nb = 2\n\n# Player note at the end\n"

        val restored = restoreMissingClientConfigFields(content, TEMPLATE, FIELDS)

        assertEquals(
            expected = "top = 9\n\n[first]\na = 1\nb = 2\n\n# Player note at the end\n\n# Second section.\n[second]\nc = 3\n",
            actual = restored.content,
        )
        assertEquals(listOf("c"), restored.addedKeys)
    }

    /** 檔案中已有同一個鍵（即使值寫錯）時不補，也不改動內容；換行字元沿用原檔。 */
    @Test
    fun `present keys and line endings are kept`() {
        val content = TEMPLATE.replace("b = 2", "b = oops").replace("\n", "\r\n")

        val restored = restoreMissingClientConfigFields(content, TEMPLATE, FIELDS)

        assertEquals(content, restored.content)
        assertEquals(emptyList(), restored.addedKeys)
    }

    /** 範本中沒有的受控欄位是程式錯誤，直接失敗。 */
    @Test
    fun `a field missing from the template fails`() {
        assertFailsWith<IllegalStateException> {
            restoreMissingClientConfigFields("top = 1\n", TEMPLATE, listOf(ControlledClientConfigField("unknown", section = null)))
        }
    }

    private companion object {
        /** 測試用範本：最上層一個欄位、兩個段落，其中一段帶說明註解。 */
        val TEMPLATE = """
            |# Header.
            |
            |# About top.
            |top = 1
            |
            |[first]
            |a = 1
            |
            |# About b.
            |b = 2
            |
            |# Second section.
            |[second]
            |c = 3
            |
        """.trimMargin()

        /** 測試用範本的受控欄位。 */
        val FIELDS = listOf(
            ControlledClientConfigField("top", section = null),
            ControlledClientConfigField("a", section = "first"),
            ControlledClientConfigField("b", section = "first"),
            ControlledClientConfigField("c", section = "second"),
        )
    }
}
