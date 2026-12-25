package com.doublemoon1119.mahjongcraft.rules.sichuan.extension

import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestSeat
import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestTable
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanKanTransfer
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanTableComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanAfterWin
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.uuid.Uuid

/** 加槓被搶時，被和的牌、加槓者之後的摸打與下一局莊家。 */
class SichuanRobbedKanTest {
    /**
     * 被搶的是剛摸的牌或早就在手上的牌，血戰到底與血流成河都把牌移到贏家面前，加槓者的牌河只留下已取走的紀錄，
     * 並能繼續打到加槓者再摸牌。
     */
    @Test
    fun `the robbed tile moves to the winner and the round goes on`() = runTest {
        listOf(SichuanAfterWin.BLOOD_BATTLE, SichuanAfterWin.BLOOD_FLOW).forEach { afterWin ->
            listOf(true, false).forEach { drawn ->
                val label = "$afterWin drawn=$drawn"
                val robbed = rob(afterWin = afterWin, robbedTileDrawn = drawn, robberCount = 1)
                val state = checkNotNull(robbed.table.tableState())
                val declarer = state.players.first { it.id == robbed.declarerId }

                assertEquals(CONCEALED_TILES, declarer.hand.standingTiles.size, label)
                assertEquals(listOf(robbed.tileId to true), declarer.discardPile.entries.map { it.tile.id to it.isTaken }, label)
                val setAside = state.players.filter { it.setAsideTiles.isNotEmpty() }.associate { player -> player.id to player.setAsideTiles.map { it.id } }
                assertEquals(mapOf(robbed.robberIds.single() to listOf(robbed.tileId)), setAside, label)
                assertEquals(listOf(robbed.tileId), state.discardOrder, label)

                val drewAgain = playUntilTurnOf(robbed.table, robbed.declarerId, label)

                assertEquals(CONCEALED_TILES + 1, drewAgain.currentPlayer.hand.standingTiles.size, label)
            }
        }
    }

    /** 有人和牌就結束本局時，和下的牌不會移到贏家面前。 */
    @Test
    fun `a win that ends the round leaves the won tile where it is`() = runTest {
        val table = startTable(SichuanAfterWin.ROUND_ENDS)
        val won = tile(Tile.Suit.Dot, 5)
        val state = table.prepareHands { offset -> if (offset == 0) robberHand().copy(lastDrawn = won) else bystanderHand() }

        assertIs<Outcome.Success<Unit>>(table.perform(state.currentPlayer.id, GameAction.Tsumo))

        val ended = checkNotNull(table.tableState())
        assertEquals(state.roundSerial, ended.roundSerial)
        assertEquals(won, ended.players.first { it.id == state.currentPlayer.id }.hand.lastDrawn)
        assertEquals(emptyList(), ended.players.flatMap { it.setAsideTiles })
    }

    /** 第一次和牌就是兩人一起搶槓時，被搶的玩家下一局坐莊。 */
    @Test
    fun `the robbed player deals next when two players rob the first win`() = runTest {
        val robbed = rob(afterWin = SichuanAfterWin.BLOOD_BATTLE, robbedTileDrawn = true, robberCount = 2)
        val state = checkNotNull(robbed.table.tableState())

        assertEquals(robbed.declarerId, state.components[SichuanTableComponents.NEXT_DEALER])
    }

    /** 連續加槓、後一個加槓被搶時，前一個槓的槓錢留在加槓者手上，不算呼叫轉移。 */
    @Test
    fun `robbing a later kan leaves the money of the earlier kan with its declarer`() = runTest {
        val table = startTable(SichuanAfterWin.BLOOD_BATTLE)
        val firstKanTile = tile(Tile.Suit.Dot, 9)
        val robbedTile = tile(Tile.Suit.Dot, 5)
        val prepared = table.prepareHands { offset ->
            when (offset) {
                0 -> Hand(tiles = tiles(Tile.Suit.Character, 1..6) + robbedTile, melds = listOf(pon(9), pon(5)), lastDrawn = firstKanTile)
                1 -> robberHand()
                else -> bystanderHand()
            }
        }
        val declarerId = prepared.currentPlayer.id
        table.declareAddedKan(declarerId, firstKanTile.id)
        table.runAutomatic()
        val afterFirstKan = checkNotNull(table.tableState())
        val payment = checkNotNull(afterFirstKan.components[SichuanTableComponents.KAN_PAYMENTS]).payments.single()

        table.declareAddedKan(declarerId, robbedTile.id)
        val robberId = checkNotNull(checkNotNull(table.tableState()).pendingRobbingReaction).eligiblePlayerIds.single()
        assertIs<Outcome.Success<Unit>>(table.perform(robberId, GameAction.Ron(robbedTile.id)))
        table.runAutomatic()

        val afterWin = checkNotNull(table.tableState())
        fun change(playerId: Uuid) = afterWin.players.first { it.id == playerId }.score - afterFirstKan.players.first { it.id == playerId }.score
        assertEquals(firstKanTile.id, payment.kanTileId)
        assertEquals(ROBBING_WIN_POINTS, change(robberId))
        assertEquals(-ROBBING_WIN_POINTS, change(declarerId))
        assertFalse(SichuanKanTransfer.wasTransferred(afterWin, payment))
    }

    /**
     * 開一局，讓目前的玩家加槓五筒並被後面的玩家搶槓。
     *
     * @param afterWin 和牌後玩法。
     * @param robbedTileDrawn 加槓的牌是否為剛摸的牌。否則它早就在手上，剛摸的是九筒。
     * @param robberCount 搶槓的人數。
     * @return 搶槓和牌、續打開始後的桌子。
     */
    private suspend fun rob(afterWin: SichuanAfterWin, robbedTileDrawn: Boolean, robberCount: Int): RobbedKan {
        val table = startTable(afterWin)
        val robbed = tile(Tile.Suit.Dot, 5)
        val other = tile(Tile.Suit.Dot, 9)
        val state = table.prepareHands { offset ->
            when (offset) {
                0 -> {
                    val held = tiles(Tile.Suit.Character, 1..9) + if (robbedTileDrawn) other else robbed
                    Hand(tiles = held, melds = listOf(pon(5)), lastDrawn = if (robbedTileDrawn) robbed else other)
                }
                in 1..robberCount -> robberHand()
                else -> bystanderHand()
            }
        }
        val declarerId = state.currentPlayer.id
        table.declareAddedKan(declarerId, robbed.id)
        val robbers = checkNotNull(checkNotNull(table.tableState()).pendingRobbingReaction).eligiblePlayerIds
        assertEquals(robberCount, robbers.size)
        robbers.forEach { assertIs<Outcome.Success<Unit>>(table.perform(it, GameAction.Ron(robbed.id))) }
        table.runAutomatic()
        return RobbedKan(table, declarerId, robbers, robbed.id)
    }

    /**
     * 開一局不換三張、不定缺的牌局，直到輪到第一位玩家行動。
     *
     * @param afterWin 和牌後玩法。
     * @return 開局後的桌子。
     */
    private suspend fun startTable(afterWin: SichuanAfterWin): ExtensionTestTable {
        val table = ExtensionTestTable.create(
            extensions = listOf(SichuanMahjongExtension),
            config = GameConfig(SichuanRuleConfig(exchangeThree = false, voidSuit = false, afterWin = afterWin), GameFlowConfig()),
            seats = List(PLAYER_COUNT) { ExtensionTestSeat.Human },
        )
        assertIs<Outcome.Success<Unit>>(table.start(seatOrder = table.playerIds()))
        table.runAutomatic()
        return table
    }

    /**
     * 換掉每位玩家的手牌。
     *
     * @param handAt 依與目前玩家相隔的座位數建立手牌。目前玩家為 0。
     * @return 換好手牌的桌況。
     */
    private suspend fun ExtensionTestTable.prepareHands(handAt: (Int) -> Hand): TableState = prepareTable { before ->
        before.copy(
            players = before.players.mapIndexed { index, player ->
                player.copy(hand = handAt((index - before.currentPlayerIndex + PLAYER_COUNT) % PLAYER_COUNT))
            },
        )
    }

    /**
     * 宣告指定牌張的加槓。
     *
     * @param playerId 加槓的玩家。
     * @param tileId 用來加槓的牌。
     */
    private suspend fun ExtensionTestTable.declareAddedKan(playerId: Uuid, tileId: Uuid) {
        val legal = assertIs<Outcome.Success<List<GameAction>>>(legalActions(playerId)).value
        val kan = legal.filterIsInstance<GameAction.Kan>().single { it.type == GameAction.KanType.ADDED_KAN && it.tileId == tileId }
        assertIs<Outcome.Success<Unit>>(perform(playerId, kan))
    }

    /**
     * 其他玩家都打剛摸的牌、不回應別人的牌，直到輪到指定的玩家並已摸牌。
     *
     * @param table 桌子。
     * @param playerId 要等到的玩家。
     * @param label 失敗時顯示的情況。
     * @return 輪到指定玩家時的桌況。
     */
    private suspend fun playUntilTurnOf(table: ExtensionTestTable, playerId: Uuid, label: String): TableState {
        repeat(PLAYER_COUNT) {
            val state = checkNotNull(table.tableState()) { "$label: the match was aborted" }
            val actor = state.currentPlayer
            if (actor.id == playerId) return state
            assertIs<Outcome.Success<Unit>>(table.perform(actor.id, GameAction.Discard(checkNotNull(actor.hand.lastDrawn).id)), label)
            passAll(table)
            table.runAutomatic()
        }
        error("$label: the turn never came back to the declarer")
    }

    /**
     * 讓所有等待回應捨牌的玩家放過。
     *
     * @param table 桌子。
     */
    private suspend fun passAll(table: ExtensionTestTable) {
        repeat(PLAYER_COUNT) {
            val waiting = table.tableState()?.pendingReaction ?: return
            val playerId = (waiting.eligiblePlayerIds - waiting.responses.keys).firstOrNull() ?: return
            assertIs<Outcome.Success<Unit>>(table.perform(playerId, GameAction.Pass))
        }
    }

    /** 只聽五筒的手牌。 */
    private fun robberHand(): Hand = Hand(tiles(Tile.Suit.Character, 1..9) + tiles(Tile.Suit.Dot, listOf(4, 6)) + tiles(Tile.Suit.Bamboo, listOf(1, 1)))

    /** 不能和也不能鳴牌的手牌。 */
    private fun bystanderHand(): Hand = Hand(tiles(Tile.Suit.Bamboo, listOf(1, 4, 7, 9, 2, 5, 8)) + tiles(Tile.Suit.Dot, listOf(1, 3, 7, 9, 2, 8)))

    /** 碰出的三張筒子。 */
    private fun pon(value: Int): Meld {
        val tiles = tiles(Tile.Suit.Dot, List(3) { value })
        return Meld(
            type = MeldType.Pon,
            tiles = tiles,
            sourceTile = tiles.last(),
            sourceDirection = RelativeDirection.Left,
            publiclyRevealedTileIds = tiles.map { it.id }.toSet(),
            faceDownTileIds = emptySet(),
        )
    }

    /** 建立同一花色的牌。 */
    private fun tiles(suit: Tile.Suit, values: Iterable<Int>): List<IdentifiedTile> = values.map { tile(suit, it) }

    /** 建立數牌。 */
    private fun tile(suit: Tile.Suit, value: Int): IdentifiedTile = FakeIdentifiedTileFactory.create(Tile.Numeric(suit, value))

    /**
     * 加槓被搶、續打開始後的桌子。
     *
     * @property table 桌子。
     * @property declarerId 加槓的玩家。
     * @property robberIds 搶槓的玩家。
     * @property tileId 被搶的牌。
     */
    private class RobbedKan(val table: ExtensionTestTable, val declarerId: Uuid, val robberIds: Set<Uuid>, val tileId: Uuid)

    private companion object {
        /** 人數。 */
        const val PLAYER_COUNT = 4

        /** 碰過一次的玩家等待摸牌時的立牌張數。 */
        const val CONCEALED_TILES = 10

        /** 平和加搶槓一番的點數。 */
        const val ROBBING_WIN_POINTS = 2
    }
}
