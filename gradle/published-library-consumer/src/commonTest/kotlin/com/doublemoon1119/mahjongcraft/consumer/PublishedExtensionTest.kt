package com.doublemoon1119.mahjongcraft.consumer

import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestSeat
import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestTable
import com.doublemoon1119.mahjongcraft.extension.testing.v0.rule.MinimalTestRuleConfig
import com.doublemoon1119.mahjongcraft.extension.testing.v0.rule.MinimalTestRuleExtension
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** 以發布的函式庫註冊規則，並經過正式的伺服器流程打完一場。 */
class PublishedExtensionTest {
    /** 真人與 AI 的一場對局從開局走到返回房間。 */
    @Test
    fun aWholeMatchIsPlayed() = runTest {
        val table = ExtensionTestTable.create(
            extensions = listOf(MinimalTestRuleExtension),
            config = GameConfig(MinimalTestRuleConfig()),
            seats = listOf(ExtensionTestSeat.Human, ExtensionTestSeat.Ai()),
        )
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))

        while (true) {
            table.runAutomatic()
            val game = table.game() ?: break
            if (game.isMatchOver) break
            val legal = assertIs<Outcome.Success<List<GameAction>>>(table.legalActions(table.hostId)).value
            val action = when {
                GameAction.Tsumo in legal -> GameAction.Tsumo
                GameAction.Pass in legal -> GameAction.Pass
                else -> GameAction.Discard(checkNotNull(game.tableState.players.single { it.id == table.hostId }.hand.lastDrawn).id)
            }
            assertIs<Outcome.Success<Unit>>(table.perform(table.hostId, action))
        }

        val facts = table.historyFacts()
        assertIs<HistoryFact.MatchStarted>(facts.first())
        assertEquals(HistoryFact.ReturnedToRoom, facts.last())
    }
}
