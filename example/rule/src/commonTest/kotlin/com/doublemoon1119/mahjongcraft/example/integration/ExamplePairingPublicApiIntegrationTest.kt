package com.doublemoon1119.mahjongcraft.example.integration

import com.doublemoon1119.mahjongcraft.example.ExampleMahjongExtension
import com.doublemoon1119.mahjongcraft.example.action.ExamplePairingRevealHandCommand
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingBonusTiles
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingComponents
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingIds
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingRevealHandAction
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingRuleConfig
import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestSeat
import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestTable
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 以範例擴充自己的登記，在擴充測試桌上走正式的房間與對局流程，確認攤牌、摸打、流局、終局與保存資料可串接。
 *
 * 測試不載入任何內建規則。
 */
class ExamplePairingPublicApiIntegrationTest {
    /** 房間只接受足夠目前人數的牌山；足夠時能照所選牌山開局。 */
    @Test
    fun `room accepts only a wall large enough for its players`() = runTest {
        val cases = listOf(
            Triple(2, setOf(1, 2), true),
            Triple(3, setOf(1, 2, 3), true),
            Triple(4, setOf(1, 2, 3, 4), true),
            Triple(3, setOf(1, 2), false),
            Triple(4, setOf(1, 2, 3), false),
        )
        cases.forEach { (playerCount, selectedValues, accepted) ->
            val table = table(playerCount)
            val before = table.roomConfig()
            val update = table.updateConfig(GameConfig(ExamplePairingRuleConfig(wallTileValues = selectedValues)))
            if (accepted) {
                assertEquals(table.roomConfig(), assertIs<Outcome.Success<GameConfig>>(update).value)
                assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
                val state = assertNotNull(table.game()).tableState
                assertEquals(playerCount, state.players.size)
                assertEquals(selectedValues.size * 4 - playerCount * 3, state.tileWall.remainingCount)
                assertTrue(state.players.all { player -> player.hand.standingTiles.size == 3 })
            } else {
                assertEquals(Outcome.Error(RoomError.RoomPlayerCountInvalid(table.venueId)), update)
                assertEquals(before, table.roomConfig())
            }
        }
    }

    /** 範例擴充能從開局走到終局，攤牌動作與範例的牌面會進入保存資料。 */
    @Test
    fun `example extension completes a match and saves its history`() = runTest {
        val table = table(2, seed = 2)
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
        table.runAutomatic()
        val actor = assertNotNull(table.game()).tableState.currentPlayer
        val drawn = assertNotNull(actor.hand.lastDrawn)
        assertIs<Outcome.Success<Unit>>(table.dispatch(actor.id, GameCommand.Extension(ExamplePairingRevealHandCommand)))
        assertIs<Outcome.Success<Unit>>(table.perform(actor.id, GameAction.Discard(drawn.id)))

        table.playUntilReturnedToRoom()

        assertNull(table.game())
        assertHistoryKeepsExampleFacts(table.historyFacts())
        table.saveAndReload()
        assertHistoryKeepsExampleFacts(table.historyFacts())
    }

    /** 合法動作查詢列出的自摸能被真正的自摸流程接受，並依範例的加分牌計分。 */
    @Test
    fun `example pairing tsumo returned by legal actions settles with bonus tiles`() = runTest {
        val table = table(2, seed = 3)
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
        table.runAutomatic()
        val actor = assertNotNull(table.game()).tableState.currentPlayer.id
        val oneMan = Tile.Numeric(Tile.Suit.Character, 1)
        val twoMan = Tile.Numeric(Tile.Suit.Character, 2)
        table.prepareTable { state ->
            state.copy(
                players = state.players.map { player ->
                    if (player.id != actor) return@map player
                    check(player.hand.tiles.size == 3)
                    player.copy(
                        hand = player.hand.copy(
                            tiles = player.hand.tiles.mapIndexed { index, tile -> tile.copy(tile = if (index < 2) oneMan else twoMan) },
                            lastDrawn = player.hand.lastDrawn?.copy(tile = twoMan),
                        ),
                    )
                },
                components = ComponentSet.EMPTY.with(ExamplePairingComponents.BONUS_TILES, ExamplePairingBonusTiles(setOf(1))),
            )
        }

        val legalActions = assertIs<Outcome.Success<List<GameAction>>>(table.legalActions(actor)).value
        assertTrue(GameAction.Tsumo in legalActions)
        assertIs<Outcome.Success<Unit>>(table.perform(actor, GameAction.Tsumo))

        val players = assertNotNull(table.game()).tableState.players
        assertTrue(GameAction.Tsumo in players.single { it.id == actor }.actionHistory)
        assertEquals(111, players.single { it.id == actor }.score)
        assertEquals(89, players.single { it.id != actor }.score)
    }

    /**
     * 建立只登記範例擴充、全部座位都是真人的測試桌。
     *
     * @param playerCount 真人數量。
     * @param seed 固定 ID 與亂數的種子。
     * @return 已建好房間的測試桌。
     */
    private suspend fun table(playerCount: Int, seed: Int = 1): ExtensionTestTable = ExtensionTestTable.create(
        extensions = listOf(ExampleMahjongExtension()),
        config = GameConfig(ExamplePairingRuleConfig(roundCount = 1)),
        seats = List(playerCount) { ExtensionTestSeat.Human },
        seed = seed,
    )

    /** 每次都捨掉剛摸的牌，有人能回應捨牌時跳過，直到終局回到房間。 */
    private suspend fun ExtensionTestTable.playUntilReturnedToRoom() {
        while (true) {
            runAutomatic()
            val game = game() ?: return
            val current = game.tableState.currentPlayer
            val drawn = current.hand.lastDrawn
            if (drawn != null) {
                assertIs<Outcome.Success<Unit>>(perform(current.id, GameAction.Discard(drawn.id)))
                continue
            }
            val passing = game.tableState.players.first { player ->
                (legalActions(player.id) as? Outcome.Success)?.value?.contains(GameAction.Pass) == true
            }
            assertIs<Outcome.Success<Unit>>(perform(passing.id, GameAction.Pass))
        }
    }

    /**
     * 確認歷史保留範例的攤牌動作，以及開局時含有範例牌面的牌牆。
     *
     * @param facts 測試桌的歷史事實。
     */
    private fun assertHistoryKeepsExampleFacts(facts: List<HistoryFact>) {
        assertTrue(facts.any { it is HistoryFact.ActionAccepted && it.action == GameAction.Extension(ExamplePairingRevealHandAction) })
        assertTrue(
            actual = facts.filterIsInstance<HistoryFact.MatchStarted>().any { fact ->
                fact.tableState.allIdentifiedTiles().any { tile -> tile.tile == Tile.Extension(ExamplePairingIds.INVERTED_ONE_MAN) }
            },
        )
        assertTrue(facts.any { it is HistoryFact.MatchCompleted })
        assertEquals(HistoryFact.ReturnedToRoom, facts.last())
    }

    /**
     * 收集開局桌況中的全部牌張，包含牌山、王牌與玩家手上的牌。
     *
     * @receiver 要收集牌張的桌況。
     * @return 桌況中目前可識別的全部牌張。
     */
    private fun TableState.allIdentifiedTiles() = tileWall.getAllTiles() + reservedWallTiles + players.flatMap { it.hand.allTiles }
}
