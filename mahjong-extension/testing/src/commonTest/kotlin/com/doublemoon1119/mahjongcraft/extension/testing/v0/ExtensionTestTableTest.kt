package com.doublemoon1119.mahjongcraft.extension.testing.v0

import com.doublemoon1119.mahjongcraft.extension.testing.v0.rule.MinimalTestRuleConfig
import com.doublemoon1119.mahjongcraft.extension.testing.v0.rule.MinimalTestRuleExtension
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 以最簡測試規則驗證測試桌本身：建房、開局、真人操作、自動推進與結算。 */
class ExtensionTestTableTest {
    /** 真人與 AI 混合的一場對局，從開局一路走到終局，分數總和不變。 */
    @Test
    fun `mixed table plays a whole match through human decisions`() = runTest {
        val table = table(ExtensionTestSeat.Human, ExtensionTestSeat.Ai(), ExtensionTestSeat.Ai(), ExtensionTestSeat.Ai())
        val seats = table.playerIds()
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = seats))
        val started = assertNotNull(table.game())
        assertEquals(seats, started.tableState.players.map { it.id })
        assertTrue(started.tableState.players.all { it.hand.standingTiles.size == 1 })

        var humanDecisions = 0
        while (true) {
            table.runAutomatic()
            val game = table.game() ?: break
            if (game.isMatchOver) break
            assertIs<Outcome.Success<Unit>>(table.decideForHuman(table.hostId))
            humanDecisions++
        }

        assertTrue(humanDecisions > 0)
        assertNull(table.game())
        assertNotNull(table.roomConfig())
        val facts = table.historyFacts()
        assertIs<HistoryFact.MatchStarted>(facts.first())
        assertEquals(HistoryFact.ReturnedToRoom, facts.last())
        assertEquals(400, facts.filterIsInstance<HistoryFact.MatchCompleted>().single().finalScoresByPlayerId.values.sum())
    }

    /** 同樣的座位與種子打同樣的操作，兩張桌子在每個真人決定前的存檔與整場歷史完全相同。 */
    @Test
    fun `the same seed gives the same saves and history`() = runTest {
        suspend fun play(): Pair<List<String>, List<HistoryFact>> {
            val table = table(ExtensionTestSeat.Human, ExtensionTestSeat.Ai(), ExtensionTestSeat.Ai(), ExtensionTestSeat.Ai())
            assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
            val saves = mutableListOf<String>()
            while (true) {
                table.runAutomatic()
                val game = table.game() ?: break
                if (game.isMatchOver) break
                // 存檔包含房間、玩家、副露與開著的反應視窗，任何一個隨機產生都會讓兩次存檔不同。
                saves += table.saveAndReload()
                assertIs<Outcome.Success<Unit>>(table.decideForHuman(table.hostId))
            }
            return saves to table.historyFacts()
        }

        val (firstSaves, firstFacts) = play()
        val (secondSaves, secondFacts) = play()

        assertTrue(firstSaves.isNotEmpty())
        assertEquals(firstSaves, secondSaves)
        assertEquals(firstFacts, secondFacts)
    }

    /** 自摸時其他每位玩家各付設定的點數。 */
    @Test
    fun `tsumo pays the configured amount from every other player`() = runTest {
        val table = table(ExtensionTestSeat.Human, ExtensionTestSeat.Ai())
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
        table.runAutomatic()
        val pair = Tile.Numeric(Tile.Suit.Character, 1)
        table.prepareTable { state ->
            state.copy(
                players = state.players.map { player ->
                    if (player.id != table.hostId) {
                        player
                    } else {
                        player.copy(
                            hand = player.hand.copy(
                                tiles = player.hand.tiles.map { it.copy(tile = pair) },
                                lastDrawn = assertNotNull(player.hand.lastDrawn).copy(tile = pair),
                            ),
                        )
                    }
                },
            )
        }

        val legal = assertIs<Outcome.Success<List<GameAction>>>(table.legalActions(table.hostId)).value
        assertTrue(GameAction.Tsumo in legal)
        assertIs<Outcome.Success<Unit>>(table.perform(table.hostId, GameAction.Tsumo))

        val scores = assertNotNull(table.game()).tableState.players.associate { it.id to it.score }
        assertEquals(110, scores.getValue(table.hostId))
        assertEquals(90, scores.values.single { it != 110 })
    }

    /**
     * 建立只登記最簡規則的測試桌。
     *
     * @param seats 座位，第一個是房主。
     * @return 已建好房間的測試桌。
     */
    private suspend fun table(vararg seats: ExtensionTestSeat): ExtensionTestTable = ExtensionTestTable.create(
        extensions = listOf(MinimalTestRuleExtension),
        config = GameConfig(MinimalTestRuleConfig()),
        seats = seats.toList(),
    )

    /**
     * 替真人做目前的決定：能自摸就自摸，別人捨牌時跳過，其餘捨掉剛摸的牌。
     *
     * @param playerId 真人玩家。
     * @return 執行結果。
     */
    private suspend fun ExtensionTestTable.decideForHuman(playerId: Uuid): Outcome<Unit, *> {
        val legal = assertIs<Outcome.Success<List<GameAction>>>(legalActions(playerId)).value
        val action = when {
            GameAction.Tsumo in legal -> GameAction.Tsumo
            GameAction.Pass in legal -> GameAction.Pass
            else -> {
                val player = assertNotNull(game()).tableState.players.single { it.id == playerId }
                GameAction.Discard(assertNotNull(player.hand.lastDrawn).id)
            }
        }
        return perform(playerId, action)
    }
}
