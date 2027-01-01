package com.doublemoon1119.mahjongcraft.platform.minecraft.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 驗證只替換設定檔中的值，其他內容保持原樣。 */
class ServerConfigTomlEditorTest {
    /** 受測的編輯器。 */
    private val editor = ServerConfigTomlEditor(MinecraftServerConfigTomlCodec())

    /** 註解、空白、順序與 Windows 換行都不變。 */
    @Test
    fun `comments and line endings are kept`() {
        val content = "# head [table]\r\n[history] # section\r\n# enabled = false\r\n  enabled  =  true   # why = \"x\"\r\n\r\n[table]\r\nbreak-policy = \"deny_while_occupied\"\r\n"

        val updated = editor.replace(
            content = content,
            changes = mapOf(ServerConfigSetting.HISTORY_ENABLED to "off", ServerConfigSetting.TABLE_BREAK_POLICY to "allow_and_terminate"),
        )

        assertEquals(content.replace("=  true", "=  false").replace("deny_while_occupied", "allow_and_terminate"), updated)
    }

    /** 沒有寫出的欄位加在它的表格最後，不落到下一個表格。 */
    @Test
    fun `a missing field is added to the end of its section`() {
        val content = "[history]\nenabled = true # keep\n# note\n\n[history.sqlite]\nmax-disk-mib = 64\n"

        assertEquals(
            expected = "[history]\nenabled = true # keep\nmax-matches = 10\n# note\n\n[history.sqlite]\nmax-disk-mib = 64\n",
            actual = editor.replace(content, mapOf(ServerConfigSetting.HISTORY_MAX_MATCHES to "10")),
        )
    }

    /** 沒有的表格加在檔案最後。 */
    @Test
    fun `a missing section is appended`() {
        assertEquals(
            expected = "[history]\nenabled = true\n\n[ai-player]\nmissing-policy = \"continue_match\"\n",
            actual = editor.replace("[history]\nenabled = true", mapOf(ServerConfigSetting.MISSING_AI_PLAYER_POLICY to "continue_match")),
        )
    }

    /** 跨行並夾著註解的清單整個換掉，字串裡的符號不算註解或結尾。 */
    @Test
    fun `a list over several lines is replaced as a whole`() {
        val content = "[rules]\nselectable = [\n  \"a:b\", # first ]\n  \"c:#]d\",\n] # end\n\n[table]\norphaned-policy = \"remove_all\"\n"

        assertEquals(
            expected = "[rules]\nselectable = [\"a:b\", \"e:f\"] # end\n\n[table]\norphaned-policy = \"remove_all\"\n",
            actual = editor.replace(content, mapOf(ServerConfigSetting.RULES_SELECTABLE to "a:b e:f")),
        )
        assertEquals(
            expected = "[rules]\nselectable = [] # end\n\n[table]\norphaned-policy = \"remove_all\"\n",
            actual = editor.replace(content, mapOf(ServerConfigSetting.RULES_SELECTABLE to "all")),
        )
    }

    /** 無法解碼的檔案不修改。 */
    @Test
    fun `an invalid file is refused`() {
        assertFailsWith<InvalidMinecraftServerConfigException> {
            editor.replace("[table]\nbreak-policy = \"unknown\"\n", mapOf(ServerConfigSetting.HISTORY_ENABLED to "off"))
        }
    }
}
