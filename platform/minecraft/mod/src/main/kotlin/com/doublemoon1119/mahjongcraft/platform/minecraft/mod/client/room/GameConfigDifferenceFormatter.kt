package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.gameConfigPresentationText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.nameText
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigVariantResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent

/**
 * 建立房間設定頁與未套用變更確認畫面共用的本地化差異清單。
 *
 * 先列玩法變更，再列兩邊都有值且內容不同的顯示欄位。識別欄位由玩法決定，不另外列出。
 *
 * 規則不同時依序列出：
 * - 規則變更。
 * - 新規則中與預設值不同的設定，以及同時修改的流程設定。
 * - 原規則中改過、換規則後會恢復預設值的設定。
 *
 * @param resolver 將設定解析成可顯示欄位的解析器。
 * @param ruleNames 規則顯示名稱登錄表。
 * @param from 變更前的設定。
 * @param to 變更後的設定。
 * @return 以標題開頭的多行差異文字。沒有可列出的差異時只有標題。
 */
fun gameConfigDifferenceText(
    resolver: GameConfigPresentationResolver,
    ruleNames: RuleModuleDisplayNameRegistry,
    from: GameConfig,
    to: GameConfig,
): Component {
    val fromResolved = resolver.resolve(from)
    val toResolved = resolver.resolve(to)
    val result = Component.translatable(MinecraftRoomScreenKeys.CONFIG_CHANGES).withStyle(ChatFormatting.GOLD)
    if (fromResolved.ruleModuleId != toResolved.ruleModuleId) {
        result.appendValueChange(
            nameKey = MinecraftRoomScreenKeys.RULE,
            from = ruleNames.nameText(fromResolved.ruleModuleId),
            to = ruleNames.nameText(toResolved.ruleModuleId),
        )
        resolver.withRuleDefaults(toResolved.ruleModuleId, from)?.let { result.appendRuleSettingChanges(resolver, from = it, to = to) }
        val resets = Component.empty()
        resolver.withRuleDefaults(fromResolved.ruleModuleId, from)?.let { resets.appendRuleSettingChanges(resolver, from = from, to = it) }
        if (resets.siblings.isNotEmpty()) {
            result.append("\n").append(Component.translatable(MinecraftRoomScreenKeys.CONFIG_RESET_BY_RULE_CHANGE).withStyle(ChatFormatting.GOLD)).append(resets)
        }
        return result
    }
    result.appendRuleSettingChanges(resolver, from, to)
    return result
}

/**
 * 附加同一條規則的玩法與設定差異。
 *
 * @param resolver 將設定解析成可顯示欄位的解析器。
 * @param from 變更前的設定。
 * @param to 變更後的設定，與 [from] 是同一條規則。
 */
private fun MutableComponent.appendRuleSettingChanges(resolver: GameConfigPresentationResolver, from: GameConfig, to: GameConfig) {
    val fromResolved = resolver.resolve(from)
    val toResolved = resolver.resolve(to)
    val definition = toResolved.definition ?: return
    val fromVariant = fromResolved.variant
    val toVariant = toResolved.variant
    if (fromVariant != null && toVariant != null && fromVariant.id != toVariant.id) {
        appendValueChange(
            nameKey = MinecraftRoomScreenKeys.VARIANT_SELECTOR,
            from = Component.translatable(fromVariant.nameTranslationKey),
            to = Component.translatable(toVariant.nameTranslationKey),
        )
    }
    GameConfigVariantResolver.visibleFields(definition).forEach { field ->
        val fromValue = fromResolved.valuesByFieldId[field.id] ?: return@forEach
        val toValue = toResolved.valuesByFieldId[field.id] ?: return@forEach
        if (fromValue != toValue) {
            appendValueChange(
                nameKey = field.nameTranslationKey,
                from = gameConfigPresentationText(fromValue, field.editor),
                to = gameConfigPresentationText(toValue, field.editor),
            )
        }
    }
}

/**
 * 附加一列設定值差異。
 *
 * @param nameKey 設定名稱的翻譯鍵。
 * @param from 變更前的值。
 * @param to 變更後的值。
 */
private fun MutableComponent.appendValueChange(nameKey: String, from: Component, to: Component) {
    append("\n").append(
        Component.translatable(
            MinecraftRoomScreenKeys.CONFIG_VALUE_CHANGE,
            Component.translatable(nameKey),
            from,
            to,
        ).withStyle(ChatFormatting.GRAY),
    )
}
