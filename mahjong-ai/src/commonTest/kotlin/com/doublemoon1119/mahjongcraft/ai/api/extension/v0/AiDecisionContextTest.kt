package com.doublemoon1119.mahjongcraft.ai.api.extension.v0

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

/** 驗證決策情境的反應視窗識別碼只在反應階段出現。 */
class AiDecisionContextTest {
    /** 自己的回合沒有反應視窗，帶上識別碼時拒絕建立。 */
    @Test
    fun `an own turn context rejects a reaction window id`() {
        assertFailsWith<IllegalArgumentException> { context(AiDecisionPhase.OwnTurn, reactionId = Uuid.random()) }
    }

    /** 反應階段一定要有反應視窗的識別碼。 */
    @Test
    fun `a reaction context requires a reaction window id`() {
        assertFailsWith<IllegalArgumentException> { context(AiDecisionPhase.RespondingToDiscard, reactionId = null) }
        assertFailsWith<IllegalArgumentException> { context(AiDecisionPhase.RespondingToRobbing, reactionId = null) }
        context(AiDecisionPhase.RespondingToDiscard, reactionId = Uuid.random())
    }

    /**
     * 建立指定階段的決策情境。
     *
     * @param phase 決策階段。
     * @param reactionId 反應視窗識別碼。
     * @return 建立的決策情境。
     */
    private fun context(phase: AiDecisionPhase, reactionId: Uuid?): AiDecisionContext {
        val player = FakeMahjongPlayerFactory.create()
        return AiDecisionContext(
            snapshot = FakeRiichiTableStateFactory.create(players = listOf(player), config = RiichiRuleConfig()).toSnapshot(visibleHandPlayerIds = setOf(player.id)),
            selfId = player.id,
            phase = phase,
            legalActions = listOf(GameAction.Pass),
            reactionId = reactionId,
        )
    }
}
