package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundDecisionBasis
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 驗證對局錯誤轉成玩家回饋時保留決定用語所需的規則，並選出對應的提示。 */
class MinecraftGameFeedbackResolverTest {
    /** 牌摸完的回饋帶著這局的規則，讓提示能用規則自己的牌堆說法。 */
    @Test
    fun `wall exhausted feedback carries the rule of the match`() {
        val gameId = Uuid.random()
        val basis = RoundDecisionBasis(
            gameId = gameId,
            matchId = Uuid.random(),
            roundSerial = 1,
            openingGeneration = 1L,
            decisionRevision = 1L,
        )

        assertEquals(
            expected = MinecraftPlayerFeedback.WallExhausted(RiichiRuleModuleIds.RIICHI),
            actual = MinecraftGameFeedbackResolver.actionError(GameError.WallExhausted(gameId, basis), RiichiRuleModuleIds.RIICHI),
        )
    }

    /** 不符合規則的規則選擇有自己的提示，不和「目前規則不支援這個動作」混在一起。 */
    @Test
    fun `an invalid rule decision submission says the choice breaks the rules`() {
        assertEquals(
            expected = MinecraftPlayerFeedback.InvalidRuleDecisionSubmission,
            actual = MinecraftGameFeedbackResolver.actionError(GameError.InvalidRuleDecisionSubmission(Uuid.random(), Uuid.random()), ruleModuleId = null),
        )
    }
}
