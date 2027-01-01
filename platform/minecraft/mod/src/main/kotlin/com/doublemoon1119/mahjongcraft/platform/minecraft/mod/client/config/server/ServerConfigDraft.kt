package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.server

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.DisconnectedPlayerPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSetting
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSettingInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.configValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.SelectableRules

/**
 * 還沒套用的伺服器設定。
 *
 * @property baseline 伺服器送來的值，每項設定都有。
 * @property ruleModuleIds 伺服器可以開放的規則模組 ID。
 */
class ServerConfigDraft internal constructor(
    val baseline: Map<ServerConfigSetting, String>,
    val ruleModuleIds: List<String>,
) {
    /** 每項設定目前輸入的文字。數值輸入到一半時可能不是可以接受的值。 */
    private val texts = baseline.toMutableMap()

    /** 輸入的文字不是可以接受的值的設定。全部可以接受時為 null。 */
    val invalidSetting: ServerConfigSetting?
        get() = texts.keys.firstOrNull { valueOf(it) == null }

    /** 改過的設定與新的值，不含無法接受的輸入。 */
    val changes: Map<ServerConfigSetting, String>
        get() = texts.keys.mapNotNull { setting -> valueOf(setting)?.takeIf { it != baseline[setting] }?.let { setting to it } }.toMap()

    /** 是否有還沒套用的輸入，包含無法接受的輸入。 */
    val hasChanges: Boolean
        get() = invalidSetting != null || changes.isNotEmpty()

    /** 輸入是否與預設的設定不同。 */
    val differsFromDefaults: Boolean
        get() = texts.keys.any { valueOf(it) != defaults[it] }

    /** 套用前要確認的後果，翻譯鍵不重複。 */
    val warningKeys: List<String>
        get() = changes.mapNotNull { (setting, value) -> setting.warningKey(before = baseline.getValue(setting), after = value) }.distinct()

    /** 取得 [setting] 目前輸入的文字。 */
    fun textOf(setting: ServerConfigSetting): String = texts.getValue(setting)

    /** 取得 [setting] 目前輸入的值。無法接受時為 null。 */
    fun valueOf(setting: ServerConfigSetting): String? = setting.input.parse(textOf(setting))

    /** 是否開放全部規則，之後新增的規則也會開放。逐一列出全部規則時為 false。 */
    val isEveryRuleOpen: Boolean
        get() = configuredRules().none(ruleModuleIds::contains)

    /** 判斷 [setting] 是否因為其他設定而沒有作用。 */
    fun isUnused(setting: ServerConfigSetting): Boolean = setting == ServerConfigSetting.DISCONNECTED_PLAYER_TIMEOUT &&
        valueOf(ServerConfigSetting.DISCONNECTED_PLAYER_POLICY) != DisconnectedPlayerPolicy.LEAVE_AFTER_TIMEOUT.configValue

    /**
     * 改變一項設定的輸入。因此變成沒有作用的設定如果輸入到一半，回到伺服器的值。
     *
     * @param setting 設定。
     * @param text 新的文字。
     */
    fun set(setting: ServerConfigSetting, text: String) {
        texts[setting] = text
        texts.keys.filter { isUnused(it) && valueOf(it) == null }.forEach { texts[it] = baseline.getValue(it) }
    }

    /** 全部改成預設值。 */
    fun resetToDefaults() {
        texts.putAll(defaults)
    }

    /** 草稿中開放的規則，判斷方式與伺服器相同：沒有列出任何伺服器認識的規則時，全部開放。 */
    val openRules: Set<String>
        get() = SelectableRules.resolve(configured = configuredRules(), selectable = ruleModuleIds).openRuleModuleIds.toSet()

    /**
     * 改成只開放選取的規則。
     *
     * - 選取全部規則時保存為不限制，之後新增的規則也會開放。
     * - 其他情況保留原本的順序與伺服器不認識的規則，新選取的規則排在後面。
     *
     * @param selected 要開放的規則模組 ID。沒有選取任何規則時不改變。
     */
    fun selectRules(selected: Set<String>) {
        if (selected.isEmpty()) return
        val configured = configuredRules()
        val rules = when {
            selected.containsAll(ruleModuleIds) -> emptyList()
            selected == openRules -> return
            else -> configured.filter { it in selected || it !in ruleModuleIds } + ruleModuleIds.filter { it in selected && it !in configured }
        }
        texts[ServerConfigSetting.RULES_SELECTABLE] = ServerConfigSettingInput.Rules.of(rules)
    }

    /** 草稿中列出的規則。不限制時為空。 */
    private fun configuredRules(): List<String> = ServerConfigSettingInput.Rules.idsOf(textOf(ServerConfigSetting.RULES_SELECTABLE))

    private companion object {
        /** 預設的設定。 */
        val defaults: Map<ServerConfigSetting, String> = ServerConfigSetting.valuesOf(MinecraftServerConfig())
    }
}
