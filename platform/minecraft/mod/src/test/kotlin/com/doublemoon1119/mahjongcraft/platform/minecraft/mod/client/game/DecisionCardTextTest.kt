package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import com.doublemoon1119.mahjongcraft.platform.minecraft.action.GameActionVocabularyRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionVocabulary
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.GameActionVocabularyDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionStatusDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionActionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.RuleDecisionDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ExhaustiveDrawReasonDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import net.minecraft.network.chat.contents.TranslatableContents
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** 驗證第三方動作卡的選填文字不影響命令提交。 */
class DecisionCardTextTest {
    /** 第三方登記的中央說明與提示進入卡片，沒有登記的內建動作維持空值。 */
    @Test
    fun `carries optional card text without changing action submission`() {
        val resolver = DecisionTextResolver(
            actionVocabulary = GameActionVocabularyRegistryImpl().apply {
                register(
                    definition = GameActionVocabularyDefinition(
                        ruleModuleId = RiichiRuleModuleIds.RIICHI,
                        actionId = "sample:declare",
                        vocabulary = GameActionVocabulary(
                            labelKey = "sample.declare",
                            cardBodyKey = "sample.declare.body",
                            cardHintKey = "sample.declare.hint",
                        ),
                    ),
                )
            },
            decisionStatusDisplayNames = DecisionStatusDisplayNameRegistryImpl(),
            exhaustiveDrawReasonDisplayNames = ExhaustiveDrawReasonDisplayNameRegistryImpl(),
            ruleDecisionDisplayNames = RuleDecisionDisplayNameRegistryImpl(),
        )
        val entries = decisionEntriesFrom(resolver, promptOf("sample:declare", "mahjongcraft:ron"))
        val custom = entries.single { (it.label.contents as? TranslatableContents)?.key == "sample.declare" }
        assertEquals("sample.declare.body", assertIs<TranslatableContents>(custom.cardBody?.contents).key)
        assertEquals("sample.declare.hint", assertIs<TranslatableContents>(custom.cardHint?.contents).key)
        assertEquals("token-sample:declare", assertIs<DecisionEntryIntent.SubmitAction>(custom.intent).token)
        val builtIn = entries.single { it !== custom }
        assertNull(builtIn.cardBody)
        assertNull(builtIn.cardHint)
    }

    /**
     * 建立只含指定動作的 prompt。
     *
     * @param actionIds 要放入 prompt 的動作 ID。
     * @return 使用測試決策鍵與指定動作的 prompt。
     */
    private fun promptOf(vararg actionIds: String) = PlayerDecisionPromptDto(
        matchId = null,
        decisionKey = "card-text-decision",
        ruleModuleId = RiichiRuleModuleIds.RIICHI,
        actions = actionIds.map {
            PlayerDecisionActionDto(
                token = "token-$it",
                actionId = it,
                referenceTileAssetKey = null,
                previewTileAssetKeys = emptyList(),
                claimedTileIndex = null,
                tileSelection = null,
            )
        },
        triggerTileAssetKey = null,
        triggerPlayerId = null,
        triggerPlayerName = null,
        triggerPlayerRelation = null,
        triggerActionId = null,
        ruleDecision = null,
        discardAnalyses = emptyList(),
        undiscardableTileIds = emptyList(),
    )
}
