package com.doublemoon1119.mahjongcraft.extension.testing.v0

import com.doublemoon1119.mahjongcraft.extension.testing.v0.rule.MinimalTestRuleConfig
import com.doublemoon1119.mahjongcraft.extension.testing.v0.rule.MinimalTestRuleExtension
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.uuid.Uuid

/** 以不依賴正式規則的最簡測試規則，驗證核心流程對每條規則都成立的行為：開局、輪轉、結算、存讀檔、逾時與中止。 */
class MinimalRuleFlowContractTest {
    /** 開局依設定發牌，莊家先摸牌；真人的摸牌不會自己發生。 */
    @Test
    fun `start deals the configured hand and the dealer draws first`() = runTest {
        val table = table(ExtensionTestSeat.Human, ExtensionTestSeat.Ai(), ExtensionTestSeat.Ai())
        val seats = table.playerIds()
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = seats))
        val started = assertNotNull(table.game()).tableState
        assertTrue(started.players.all { it.hand.standingTiles.size == 1 && it.hand.lastDrawn == null })
        assertEquals(24 - 3, started.tileWall.remainingCount)
        assertEquals(seats.first(), started.currentPlayer.id)

        assertEquals(0, table.runAutomatic(drawForHumans = false))
        assertIs<Outcome.Success<Unit>>(table.dispatch(table.hostId, GameCommand.Draw))
        val drawn = assertNotNull(table.game()).tableState
        assertNotNull(drawn.currentPlayer.hand.lastDrawn)
        assertEquals(24 - 4, drawn.tileWall.remainingCount)
    }

    /** 捨牌後輪到下一個座位；不是自己的回合時不能動作。 */
    @Test
    fun `turns pass in seat order`() = runTest {
        val table = table(ExtensionTestSeat.Human, ExtensionTestSeat.Human, ExtensionTestSeat.Human)
        val seats = table.playerIds()
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = seats))
        seats.forEachIndexed { index, playerId ->
            table.runAutomatic()
            val state = assertNotNull(table.game()).tableState
            assertEquals(playerId, state.currentPlayer.id)
            val other = seats[(index + 1) % seats.size]
            assertIs<Outcome.Error<*>>(table.perform(other, GameAction.Discard(assertNotNull(state.currentPlayer.hand.lastDrawn).id)))
            table.discardDrawn(playerId)
        }
        table.runAutomatic()
        assertEquals(seats.first(), assertNotNull(table.game()).tableState.currentPlayer.id)
    }

    /** 牌山摸完時流局，分數不變；最後一局結束後終局並回到房間。 */
    @Test
    fun `exhausted wall draws every round and the match ends unchanged`() = runTest {
        val table = table(ExtensionTestSeat.Human, ExtensionTestSeat.Human, config = MinimalTestRuleConfig(roundCount = 2))
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
        table.playWithoutWinning()

        assertNull(table.game())
        val facts = table.historyFacts()
        // 第一局由開局事實記錄，之後每換一局記一次。
        assertEquals(1, facts.count { it is HistoryFact.MatchStarted })
        assertEquals(1, facts.count { it is HistoryFact.RoundStarted })
        assertEquals(2, facts.count { it is HistoryFact.RoundCompleted })
        val completed = facts.filterIsInstance<HistoryFact.MatchCompleted>().single()
        assertEquals(table.playerIds().associateWith { 100 }, completed.finalScoresByPlayerId)
        assertEquals(HistoryFact.ReturnedToRoom, facts.last())
    }

    /** 規則強制打開自動摸切時，真人的捨牌也由自動推進代打；能自摸時停下來讓真人決定。 */
    @Test
    fun `rule-forced automatic controls play human discards`() = runTest {
        val table = table(ExtensionTestSeat.Human, ExtensionTestSeat.Human, config = MinimalTestRuleConfig(forcesDrawnTileDiscard = true))
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))

        table.runAutomatic()

        val state = assertNotNull(table.game()).tableState
        assertTrue(state.players.all { player -> player.discardPile.entries.isNotEmpty() })
        val legal = assertIs<Outcome.Success<List<GameAction>>>(table.legalActions(state.currentPlayer.id)).value
        assertTrue(GameAction.Tsumo in legal)
    }

    /** 對局中存檔再讀檔，讀回同一個對局並能接著打完。 */
    @Test
    fun `save and reload in the middle of a match continues the same game`() = runTest {
        val table = table(ExtensionTestSeat.Human, ExtensionTestSeat.Human)
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
        table.runAutomatic()
        table.discardDrawn(table.hostId)
        table.runAutomatic()
        val before = assertNotNull(table.game())

        table.saveAndReload()

        assertEquals(before, table.game())
        table.playWithoutWinning()
        assertNull(table.game())
        assertEquals(HistoryFact.ReturnedToRoom, table.historyFacts().last())
    }

    /** 真人的決定逾時後，伺服器只替他做這一次決定，之後的決定回到真人手上。 */
    @Test
    fun `decision timeout plays only the timed out decision for the human`() = runTest {
        val table = table(ExtensionTestSeat.Human, ExtensionTestSeat.Ai())
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
        table.runAutomatic()
        val timedOut = assertNotNull(assertNotNull(table.game()).tableState.currentPlayer.hand.lastDrawn)

        assertTrue(table.advanceTime(1.hours))
        assertEquals(setOf(table.hostId), assertNotNull(table.game()).forcedAutoPlayPlayerIds)
        table.runAutomatic()

        val game = assertNotNull(table.game())
        val host = game.tableState.players.single { it.id == table.hostId }
        assertEquals(listOf(timedOut.id), host.discardPile.entries.map { it.tile.id })
        assertTrue(game.forcedAutoPlayPlayerIds.isEmpty())
        assertEquals(table.hostId, game.tableState.currentPlayer.id)
        assertNotNull(game.tableState.currentPlayer.hand.lastDrawn)
    }

    /** 中止移除對局並回到房間，記下中止原因。 */
    @Test
    fun `abort removes the match and restores the room`() = runTest {
        val table = table(ExtensionTestSeat.Human, ExtensionTestSeat.Ai())
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
        table.runAutomatic()

        assertTrue(table.abort())

        assertNull(table.game())
        assertNotNull(table.roomConfig())
        assertEquals(HistoryFact.MatchAborted(ExtensionTestTable.ABORT_REASON_ID), table.historyFacts().last())
    }

    /** 規則設定經過網路格式後是新物件，仍與送出的設定相等。 */
    @Test
    fun `rule config is equal after the network round trip`() = runTest {
        val table = table(ExtensionTestSeat.Human)
        val config = MinimalTestRuleConfig(roundCount = 2)

        val received = table.networkRoundTrip(config)

        assertEquals(config, received)
        assertTrue(received !== config)
    }

    /**
     * 建立只登記最簡規則的測試桌。
     *
     * @param seats 座位，第一個是房主。
     * @param config 規則設定。
     * @return 已建好房間的測試桌。
     */
    private suspend fun table(vararg seats: ExtensionTestSeat, config: MinimalTestRuleConfig = MinimalTestRuleConfig()): ExtensionTestTable = ExtensionTestTable.create(
        extensions = listOf(MinimalTestRuleExtension),
        config = GameConfig(config),
        seats = seats.toList(),
    )

    /**
     * 捨掉剛摸的牌。
     *
     * @param playerId 目前的玩家。
     */
    private suspend fun ExtensionTestTable.discardDrawn(playerId: Uuid) {
        val player = assertNotNull(game()).tableState.players.single { it.id == playerId }
        assertIs<Outcome.Success<Unit>>(perform(playerId, GameAction.Discard(assertNotNull(player.hand.lastDrawn).id)))
    }

    /** 全部座位都是真人時，每次都捨掉剛摸的牌，直到終局回到房間。 */
    private suspend fun ExtensionTestTable.playWithoutWinning() {
        while (true) {
            runAutomatic()
            val game = game() ?: return
            discardDrawn(game.tableState.currentPlayer.id)
        }
    }
}
