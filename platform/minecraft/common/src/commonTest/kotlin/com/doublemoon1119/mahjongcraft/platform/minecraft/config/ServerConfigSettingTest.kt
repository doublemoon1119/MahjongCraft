package com.doublemoon1119.mahjongcraft.platform.minecraft.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** 驗證指令與設定畫面使用的伺服器設定清單。 */
class ServerConfigSettingTest {
    /** 設定檔的每個欄位都有一項，順序相同。 */
    @Test
    fun `every field of the config file is listed in order`() {
        var section = ""
        val fields = MinecraftServerConfigTomlCodec().encode(MinecraftServerConfig()).lines().mapNotNull { line ->
            if (line.trim().startsWith("[")) section = line.trim().trim('[', ']')
            line.substringBefore("=", missingDelimiterValue = "").trim().takeIf { it.isNotEmpty() }?.let { "$section.$it" }
        }

        assertEquals(fields, ServerConfigSetting.entries.map { it.id })
    }

    /** 每項目前的值都是可以輸入的值，轉換後不變。 */
    @Test
    fun `current values are accepted unchanged`() {
        ServerConfigSetting.valuesOf(MinecraftServerConfig()).forEach { (setting, value) ->
            assertEquals(value, setting.input.parse(value), setting.id)
        }
    }

    /** 設定檔重複列出規則時，讀出的值仍可原樣送回，不會被當成過期。 */
    @Test
    fun `repeated rules are read once`() {
        val value = ServerConfigSetting.RULES_SELECTABLE.read(MinecraftServerConfig(selectableRuleModuleIds = listOf("a:b", "c:d", "a:b")))

        assertEquals("a:b c:d", value)
        assertEquals(value, ServerConfigSetting.RULES_SELECTABLE.input.parse(value))
    }

    /** 設定檔中不可能是規則 ID 的文字不會出現在值裡，只有這種文字時等於全部開放。 */
    @Test
    fun `text that cannot be a rule is skipped`() {
        val setting = ServerConfigSetting.RULES_SELECTABLE

        assertEquals("a:b", setting.read(MinecraftServerConfig(selectableRuleModuleIds = listOf("old rule", "a:b"))))
        assertEquals("all", setting.read(MinecraftServerConfig(selectableRuleModuleIds = listOf("old rule"))))
    }

    /** 輸入不分大小寫與前後空白，不接受範圍外與不認識的值。 */
    @Test
    fun `inputs are normalized and invalid values are refused`() {
        assertEquals("on", ServerConfigSetting.HISTORY_ENABLED.input.parse(" TRUE "))
        assertNull(ServerConfigSetting.HISTORY_ENABLED.input.parse("yes"))
        assertEquals("keep_seat", ServerConfigSetting.DISCONNECTED_PLAYER_POLICY.input.parse("Keep_Seat"))
        assertNull(ServerConfigSetting.DISCONNECTED_PLAYER_POLICY.input.parse("keep"))
        assertEquals("7", ServerConfigSetting.INACTIVE_ROUND_LIMIT.input.parse("007"))
        assertNull(ServerConfigSetting.INACTIVE_ROUND_LIMIT.input.parse("11"))
        assertNull(ServerConfigSetting.INACTIVE_ROUND_LIMIT.input.parse(""))
        assertEquals("a:b c:d", ServerConfigSetting.RULES_SELECTABLE.input.parse("a:b, c:d a:b"))
        assertEquals("all", ServerConfigSetting.RULES_SELECTABLE.input.parse("ALL"))
        assertNull(ServerConfigSetting.RULES_SELECTABLE.input.parse("all a:b"))
        assertNull(ServerConfigSetting.RULES_SELECTABLE.input.parse(" "))
    }

    /** 只有停止記錄、不再保留中止的對局與降低保留上限需要確認。0 代表不限制，從 0 改成任何上限都算降低。 */
    @Test
    fun `only losing history needs a confirmation`() {
        assertNotNull(ServerConfigSetting.HISTORY_ENABLED.warningKey(before = "on", after = "off"))
        assertNull(ServerConfigSetting.HISTORY_ENABLED.warningKey(before = "off", after = "on"))
        assertNotNull(ServerConfigSetting.HISTORY_INCLUDE_INTERRUPTED_MATCHES.warningKey(before = "on", after = "off"))
        assertNull(ServerConfigSetting.HISTORY_INCLUDE_INTERRUPTED_MATCHES.warningKey(before = "off", after = "on"))
        listOf(ServerConfigSetting.HISTORY_MAX_MATCHES, ServerConfigSetting.HISTORY_RETENTION_DAYS).forEach { setting ->
            assertNotNull(setting.warningKey(before = "0", after = "500"))
            assertNotNull(setting.warningKey(before = "500", after = "499"))
            assertNull(setting.warningKey(before = "500", after = "0"))
            assertNull(setting.warningKey(before = "500", after = "501"))
        }
        assertNotNull(ServerConfigSetting.HISTORY_SQLITE_MAX_DISK_MIB.warningKey(before = "512", after = "256"))
        assertNull(ServerConfigSetting.STATISTICS_ENABLED.warningKey(before = "on", after = "off"))
    }

    /** 依指令文字尋找設定，不分大小寫。 */
    @Test
    fun `settings are found by their id`() {
        assertEquals(ServerConfigSetting.HISTORY_SQLITE_MAX_DISK_MIB, ServerConfigSetting.find("History.Sqlite.max-disk-mib"))
        assertNull(ServerConfigSetting.find("history"))
    }
}
