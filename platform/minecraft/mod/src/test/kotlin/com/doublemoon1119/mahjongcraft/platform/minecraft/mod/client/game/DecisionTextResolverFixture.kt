package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import com.doublemoon1119.mahjongcraft.platform.minecraft.action.GameActionVocabularyRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.decision.v0.RuleDecisionDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileFaceRange
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionStatusDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.RuleDecisionDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.BuiltInMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ExhaustiveDrawReasonDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiMinecraftMahjongExtension

/**
 * 建立以內建登記為準的文字解析器，供 HUD 測試使用。
 *
 * @param ruleDecisionOptions 額外登記的規則選擇選項名稱。
 * @param optionTileRanges 與 [ruleDecisionOptions] 一起登記的選項牌面範圍。
 * @param stepDescriptions 與 [ruleDecisionOptions] 一起登記的步驟說明翻譯鍵。
 * @return 以內建詞彙與提供選項建立的文字解析器。
 */
internal fun testDecisionTextResolver(
    ruleDecisionOptions: Map<String, String> = emptyMap(),
    optionTileRanges: Map<String, TileFaceRange> = emptyMap(),
    stepDescriptions: Map<String, String> = emptyMap(),
): DecisionTextResolver = DecisionTextResolver(
    actionVocabulary = GameActionVocabularyRegistryImpl().apply {
        BuiltInMinecraftMahjongExtension.registerGameActionVocabulary(this)
        RiichiMinecraftMahjongExtension.registerGameActionVocabulary(this)
    },
    decisionStatusDisplayNames = DecisionStatusDisplayNameRegistryImpl().apply {
        BuiltInMinecraftMahjongExtension.registerDecisionStatusDisplayNames(this)
        RiichiMinecraftMahjongExtension.registerDecisionStatusDisplayNames(this)
    },
    exhaustiveDrawReasonDisplayNames = ExhaustiveDrawReasonDisplayNameRegistryImpl().apply { RiichiMinecraftMahjongExtension.registerExhaustiveDrawReasonDisplayNames(this) },
    ruleDecisionDisplayNames = RuleDecisionDisplayNameRegistryImpl().apply {
        ruleDecisionOptions.forEach { (id, translationKey) -> register(RuleDecisionDisplayNameDefinition(id, translationKey, previewTileRange = optionTileRanges[id], descriptionTranslationKey = stepDescriptions[id])) }
    },
)
