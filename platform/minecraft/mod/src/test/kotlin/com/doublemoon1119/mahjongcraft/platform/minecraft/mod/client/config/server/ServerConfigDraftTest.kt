package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.server

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSetting
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSettingInput
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證伺服器設定草稿的變更、無效輸入與規則開關。 */
class ServerConfigDraftTest {
    /** 改過的值列入變更，改回來就不算。數值的寫法不同但值相同時也不算。 */
    @Test
    fun `changes compare values with the baseline`() {
        val draft = draft()
        assertFalse(draft.hasChanges)
        assertFalse(draft.differsFromDefaults)

        draft.set(ServerConfigSetting.INACTIVE_ROUND_LIMIT, "05")
        assertEquals(mapOf(ServerConfigSetting.INACTIVE_ROUND_LIMIT to "5"), draft.changes)
        assertTrue(draft.differsFromDefaults)

        draft.resetToDefaults()
        assertFalse(draft.hasChanges)
    }

    /** 輸入到一半的數值算是有變更，但不列入可以套用的變更。 */
    @Test
    fun `an invalid number is reported`() {
        val draft = draft()
        draft.set(ServerConfigSetting.INACTIVE_ROUND_LIMIT, "")

        assertEquals(ServerConfigSetting.INACTIVE_ROUND_LIMIT, draft.invalidSetting)
        assertTrue(draft.hasChanges)
        assertTrue(draft.changes.isEmpty())

        draft.set(ServerConfigSetting.INACTIVE_ROUND_LIMIT, "2")
        assertNull(draft.invalidSetting)
    }

    /** 兩項保留上限一起降低時只說明一次後果。 */
    @Test
    fun `the same warning is listed once`() {
        val draft = draft()
        draft.set(ServerConfigSetting.HISTORY_SQLITE_MAX_DISK_MIB, "1")
        draft.set(ServerConfigSetting.HISTORY_MAX_MATCHES, "1")
        assertEquals(1, draft.warningKeys.size)
        draft.set(ServerConfigSetting.HISTORY_ENABLED, "off")
        assertEquals(2, draft.warningKeys.size)
    }

    /** 只開放部分規則時依伺服器的順序列出，全部選取後回到不限制。沒有選取任何規則時不改變。 */
    @Test
    fun `selected rules replace the open rules`() {
        val draft = draft()
        assertEquals(setOf("a:1", "b:2", "c:3"), draft.openRules)
        draft.selectRules(setOf("c:3", "b:2"))
        assertEquals("b:2 c:3", draft.valueOf(ServerConfigSetting.RULES_SELECTABLE))
        draft.selectRules(emptySet())
        assertEquals(setOf("b:2", "c:3"), draft.openRules)
        assertFalse(draft.isEveryRuleOpen)
        draft.selectRules(setOf("a:1", "b:2", "c:3"))
        assertEquals("all", draft.valueOf(ServerConfigSetting.RULES_SELECTABLE))
        assertTrue(draft.isEveryRuleOpen)
        assertFalse(draft.hasChanges)
    }

    /** 改選部分規則時保留原本的順序與伺服器不認識的規則，新選取的規則排在後面。 */
    @Test
    fun `a partial selection keeps the order and unknown rules`() {
        val draft = draft(rules = "c:3 x:9 a:1")
        draft.selectRules(setOf("b:2", "c:3"))
        assertEquals("c:3 x:9 b:2", draft.valueOf(ServerConfigSetting.RULES_SELECTABLE))
    }

    /** 設定中有伺服器不認識的規則時，選取全部規則仍然回到不限制。 */
    @Test
    fun `selecting every rule removes the limit despite unknown rules`() {
        val draft = draft(rules = "a:1 x:9")
        draft.selectRules(setOf("a:1", "b:2", "c:3"))
        assertEquals("all", draft.valueOf(ServerConfigSetting.RULES_SELECTABLE))
    }

    /** 逐一列出全部規則時，之後新增的規則不會開放，所以不算全部開放。再次選取全部規則後改成不限制。 */
    @Test
    fun `listing every rule is not the same as no limit`() {
        val draft = draft(rules = "a:1 b:2 c:3")
        assertFalse(draft.isEveryRuleOpen)
        draft.selectRules(draft.openRules)
        assertTrue(draft.isEveryRuleOpen)
    }

    /** 數值輸入到一半時改成用不到它的政策，數值回到伺服器的值，不會擋住其他修改。完整的輸入保留。 */
    @Test
    fun `an unfinished value that is no longer used is dropped`() {
        val draft = draft()
        val timeout = ServerConfigSetting.DISCONNECTED_PLAYER_TIMEOUT
        draft.set(ServerConfigSetting.DISCONNECTED_PLAYER_POLICY, "leave_after_timeout")
        draft.set(timeout, "")
        assertEquals(timeout, draft.invalidSetting)
        draft.set(ServerConfigSetting.DISCONNECTED_PLAYER_POLICY, "keep_seat")
        assertNull(draft.invalidSetting)
        assertEquals(draft.baseline[timeout], draft.valueOf(timeout))

        draft.set(ServerConfigSetting.DISCONNECTED_PLAYER_POLICY, "leave_after_timeout")
        draft.set(timeout, "45")
        draft.set(ServerConfigSetting.DISCONNECTED_PLAYER_POLICY, "keep_seat")
        assertEquals("45", draft.valueOf(timeout))
    }

    /** 設定只列出伺服器不認識的規則時，與伺服器一樣視為全部開放，沒有改選時設定不變。 */
    @Test
    fun `only unknown rules open every rule`() {
        val draft = draft(rules = "x:9")
        assertTrue(draft.isEveryRuleOpen)
        assertEquals(setOf("a:1", "b:2", "c:3"), draft.openRules)
        assertFalse(draft.hasChanges)
        draft.selectRules(setOf("b:2"))
        assertEquals("x:9 b:2", draft.valueOf(ServerConfigSetting.RULES_SELECTABLE))
        assertEquals(setOf("b:2"), draft.openRules)
    }

    /** 加減數值停在調整量的倍數與範圍的兩端，接近最大值時不會溢位。 */
    @Test
    fun `number steps stop at multiples and limits`() {
        val row = assertNotNull(
            actual = (ServerConfigSetting.HISTORY_SQLITE_MAX_DISK_MIB.input as? ServerConfigSettingInput.Number)
                ?.let { ServerConfigRow.Number(ServerConfigSetting.HISTORY_SQLITE_MAX_DISK_MIB, it) },
        )
        assertEquals(64, row.next(current = 1, upward = true, shiftHeld = false))
        assertEquals(64, row.next(current = 100, upward = false, shiftHeld = false))
        assertEquals(1, row.next(current = 64, upward = false, shiftHeld = false))
        assertEquals(640, row.next(current = 512, upward = true, shiftHeld = true))
        assertEquals(row.input.range.last, row.next(current = row.input.range.last - 1, upward = true, shiftHeld = true))
    }

    /**
     * 建立預設設定的草稿。
     *
     * @param rules 開放的規則。
     * @return 伺服器有三條規則的草稿。
     */
    private fun draft(rules: String = "all") = ServerConfigDraft(
        baseline = ServerConfigSetting.valuesOf(MinecraftServerConfig()) + (ServerConfigSetting.RULES_SELECTABLE to rules),
        ruleModuleIds = listOf("a:1", "b:2", "c:3"),
    )
}
