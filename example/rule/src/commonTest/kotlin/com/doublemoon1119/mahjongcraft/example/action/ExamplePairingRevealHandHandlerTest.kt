package com.doublemoon1119.mahjongcraft.example.action

import com.doublemoon1119.mahjongcraft.example.ExampleMahjongExtension
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingRuleConfig
import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestSeat
import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestTable
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableChange
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.uuid.Uuid

/** [ExamplePairingRevealHandHandler] 在正式對局流程中的驗證測試。 */
class ExamplePairingRevealHandHandlerTest {
    /** 成功攤牌後再次攤牌應被拒絕，且不得新增動作或歷史事件。 */
    @Test
    fun `hand reveal is accepted once and duplicate is rejected without another history event`() = runTest {
        val table = startedTable()
        table.runAutomatic()
        val before = assertNotNull(table.game()).tableState
        val playerId = before.currentPlayer.id

        assertIs<Outcome.Success<Unit>>(table.revealHand(playerId))
        val revealed = assertNotNull(table.game()).tableState
        val actionCount = revealed.players.single { it.id == playerId }.actionHistory.size
        val historyCount = table.historyFacts().size
        val change = assertNotNull(HistoryTableChange.between(before, revealed))
        assertEquals(revealed, change.applyTo(before))

        assertIs<Outcome.Error<*>>(table.revealHand(playerId))
        assertEquals(actionCount, assertNotNull(table.game()).tableState.players.single { it.id == playerId }.actionHistory.size)
        assertEquals(historyCount, table.historyFacts().size)
    }

    /** 即使已持有摸牌張，其他玩家回合也不能提前攤牌。 */
    @Test
    fun `hand reveal outside own turn is rejected without changing the game`() = runTest {
        val table = startedTable()
        table.runAutomatic()
        val waiting = assertNotNull(table.game()).tableState.let { state -> state.players.first { it.id != state.currentPlayer.id } }
        val prepared = table.prepareTable { state -> state.withHand(waiting.id, waiting.hand.copy(lastDrawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1)))) }

        assertIs<Outcome.Error<*>>(table.revealHand(waiting.id))
        assertEquals(prepared, assertNotNull(table.game()).tableState)
    }

    /** 尚未摸牌時攤牌應被拒絕，且不得修改桌況。 */
    @Test
    fun `hand reveal before drawing is rejected without changing the game`() = runTest {
        val table = startedTable()
        table.runAutomatic(drawForHumans = false)
        val before = assertNotNull(table.game()).tableState

        assertIs<Outcome.Error<*>>(table.revealHand(before.currentPlayer.id))
        assertEquals(before, assertNotNull(table.game()).tableState)
    }

    /** 非該對局玩家不得提交攤牌命令。 */
    @Test
    fun `hand reveal from a different player is rejected`() = runTest {
        val table = startedTable()
        table.runAutomatic()
        val before = assertNotNull(table.game()).tableState

        assertIs<Outcome.Error<*>>(table.revealHand(Uuid.random()))
        assertEquals(before, assertNotNull(table.game()).tableState)
    }

    /** 攤牌後換手牌與摸牌位時，觀察者看到的桌況只保留最新的公開牌。 */
    @Test
    fun `revealed hand view follows successive hand replacements`() = runTest {
        val table = startedTable()
        table.runAutomatic()
        val state = assertNotNull(table.game()).tableState
        val playerId = state.currentPlayer.id
        val observerId = state.players.first { it.id != playerId }.id
        assertIs<Outcome.Success<Unit>>(table.revealHand(playerId))

        val firstStanding = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 2))
        val firstDrawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 2))
        table.prepareTable { it.withHand(playerId, Hand(tiles = listOf(firstStanding), lastDrawn = firstDrawn)) }
        assertEquals(setOf(firstStanding.id, firstDrawn.id), assertNotNull(table.viewFor(observerId)).tilePoseStates.map { it.tileId }.toSet())

        val secondStanding = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 3))
        val secondDrawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 3))
        table.prepareTable { it.withHand(playerId, Hand(tiles = listOf(secondStanding), lastDrawn = secondDrawn)) }
        assertEquals(setOf(secondStanding.id, secondDrawn.id), assertNotNull(table.viewFor(observerId)).tilePoseStates.map { it.tileId }.toSet())
    }

    /** @return 兩位真人、已開局的範例規則測試桌。 */
    private suspend fun startedTable(): ExtensionTestTable {
        val table = ExtensionTestTable.create(
            extensions = listOf(ExampleMahjongExtension()),
            config = GameConfig(ExamplePairingRuleConfig()),
            seats = listOf(ExtensionTestSeat.Human, ExtensionTestSeat.Human),
        )
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
        return table
    }

    /**
     * 以指定玩家送出一次攤牌命令。
     *
     * @param playerId 送出命令的玩家。
     * @return 命令結果。
     */
    private suspend fun ExtensionTestTable.revealHand(playerId: Uuid) = dispatch(playerId, GameCommand.Extension(ExamplePairingRevealHandCommand))

    /**
     * 換掉指定玩家的手牌，保留其他狀態。
     *
     * @param playerId 要換手牌的玩家。
     * @param hand 新的手牌。
     * @return 換好手牌的桌況。
     */
    private fun TableState.withHand(playerId: Uuid, hand: Hand): TableState = copy(
        players = players.map { player -> if (player.id == playerId) player.copy(hand = hand) else player },
    )
}
