package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftConfigCommandKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSetting
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSettingInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import net.minecraft.network.chat.Component

/** 伺服器設定的名稱。 */
internal val ServerConfigSetting.nameText: Component
    get() = Component.translatable(nameKey)

/**
 * 伺服器設定一個值的顯示文字。
 *
 * @param value 標準的值。
 * @return 開關與選項為名稱，其他為值本身。
 */
internal fun ServerConfigSetting.valueText(value: String): Component = when (val input = input) {
    ServerConfigSettingInput.Toggle -> clientBooleanText(value == ServerConfigSettingInput.Toggle.ON)
    is ServerConfigSettingInput.Choice -> input.options[value]?.let(Component::translatable) ?: Component.literal(value)
    is ServerConfigSettingInput.Number -> Component.literal(value)
    ServerConfigSettingInput.Rules -> if (value == ServerConfigSettingInput.Rules.ALL) {
        Component.translatable(MinecraftConfigCommandKeys.RULES_SELECTABLE_ALL)
    } else {
        Component.literal(ServerConfigSettingInput.Rules.idsOf(value).joinToString(", "))
    }
}

/**
 * 一項伺服器設定在指令中可以輸入的值與它們的名稱。
 *
 * @param ruleModuleIds 可以開放的規則模組 ID。
 * @param ruleNames 規則的名稱。
 * @return 依顯示順序排列的值。整數沒有選項，為空。
 */
internal fun ServerConfigSetting.commandOptions(ruleModuleIds: List<String>, ruleNames: RuleModuleDisplayNameRegistry): Map<String, Component> = when (val input = input) {
    ServerConfigSettingInput.Toggle -> listOf(ServerConfigSettingInput.Toggle.ON, ServerConfigSettingInput.Toggle.OFF).associateWith(::valueText)
    is ServerConfigSettingInput.Choice -> input.options.keys.associateWith(::valueText)
    is ServerConfigSettingInput.Number -> emptyMap()
    ServerConfigSettingInput.Rules -> mapOf(ServerConfigSettingInput.Rules.ALL to valueText(ServerConfigSettingInput.Rules.ALL)) + ruleModuleIds.associateWith(ruleNames::nameText)
}

/**
 * 列出一項伺服器設定在指令中可以輸入的值。
 *
 * @param ruleModuleIds 可以開放的規則模組 ID。
 * @param ruleNames 規則的名稱。
 * @return 整數為範圍。選項為指令文字，括號內是名稱。
 */
internal fun ServerConfigSetting.acceptedValuesText(ruleModuleIds: List<String>, ruleNames: RuleModuleDisplayNameRegistry): Component {
    (input as? ServerConfigSettingInput.Number)?.let { return Component.literal("${it.range.first}–${it.range.last}") }
    return commandOptions(ruleModuleIds, ruleNames).entries.foldIndexed(Component.empty()) { index, text, (value, name) ->
        if (index > 0) text.append(", ")
        text.append(value).append(" (").append(name).append(")")
    }
}
