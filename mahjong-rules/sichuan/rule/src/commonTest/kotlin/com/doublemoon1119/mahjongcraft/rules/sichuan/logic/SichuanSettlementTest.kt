package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.module.WinExtraPayment
import com.doublemoon1119.mahjongcraft.logic.module.WinExtraPaymentContext
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.player
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.tile
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanKanPayment
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanKanPayments
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanTableComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSettlementIds
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 四川麻將的呼叫轉移與流局查花豬、查大叫、退槓錢。 */
class SichuanSettlementTest {
    /** 槓後打出的牌被和下時，這次槓收到的槓錢轉給第一位和牌者；關閉呼叫轉移時不轉。 */
    @Test
    fun `kan money moves to the winner of the discard after a kan`() {
        val kanTile = tile(Tile.Suit.Dot, 1)
        val discarded = tile(Tile.Suit.Dot, 2)
        val players = Wind.entries.map { player(it) }
        val discarder = players[0].copy(actionHistory = listOf(GameAction.Kan(GameAction.KanType.CLOSED_KAN, kanTile.id, emptyList()), GameAction.Draw, GameAction.Discard(discarded.id)))
        val payment = SichuanKanPayment(discarder.id, kanTile.id, players.drop(1).associate { it.id to 2 })
        val state = table(listOf(discarder) + players.drop(1), payments = listOf(payment))
        val winners = listOf(players[2].id, players[3].id)

        val context = WinExtraPaymentContext(tableState = state, winnerIds = winners, discarderId = discarder.id, resolutions = emptyMap())

        assertEquals(
            expected = listOf(WinExtraPayment(SichuanSettlementIds.KAN_TRANSFER, mapOf(discarder.id to -6, winners[0] to 6))),
            actual = module(SichuanRuleConfig()).resolveWinExtraPayments(context),
        )
        assertEquals(emptyList(), module(SichuanRuleConfig(kanTransfer = false)).resolveWinExtraPayments(context))
    }

    /**
     * 連續槓後打出的牌被和下時，整串槓收到的槓錢一起轉給第一位和牌者，中間有一般摸打的較早的槓不轉。
     * 流局時，轉出的整串槓錢都不退，沒有轉出的才退。
     */
    @Test
    fun `money from every consecutive kan moves together and is not refunded`() {
        val early = Uuid.random()
        val first = Uuid.random()
        val second = Uuid.random()
        val discarded = Uuid.random()
        val players = Wind.entries.map { player(it) }
        fun kan(tileId: Uuid) = GameAction.Kan(GameAction.KanType.CLOSED_KAN, tileId, emptyList())
        val discarder = players[0].copy(
            hand = hand(Tile.Suit.Character to listOf(1, 3, 5, 7, 9, 2, 4)),
            actionHistory = listOf(kan(early), GameAction.Draw, GameAction.Discard(Uuid.random()), GameAction.Draw) +
                listOf(kan(first), GameAction.Draw, kan(second), GameAction.Draw, GameAction.Discard(discarded)),
        )
        val payments = listOf(early to 2, first to 1, second to 4).map { (tileId, amount) -> SichuanKanPayment(discarder.id, tileId, mapOf(players[1].id to amount)) }
        val state = table(listOf(discarder) + players.drop(1), payments)
        val winners = listOf(players[2].id, players[3].id)
        val context = WinExtraPaymentContext(tableState = state, winnerIds = winners, discarderId = discarder.id, resolutions = emptyMap())

        assertEquals(
            expected = listOf(WinExtraPayment(SichuanSettlementIds.KAN_TRANSFER, mapOf(discarder.id to -5, winners[0] to 5))),
            actual = module(SichuanRuleConfig()).resolveWinExtraPayments(context),
        )

        val afterWin = state.copy(
            players = state.players.map { if (it.id in winners) it.recordAction(GameAction.Ron(discarded)) else it },
            finishedPlayerIds = winners.toSet(),
        )
        val result = module(SichuanRuleConfig()).declareExhaustiveDraw(afterWin)!!

        assertEquals(listOf(SettlementPaymentReason(SichuanSettlementIds.KAN_REFUND, -2)), result.paymentReasonsByPlayerId[discarder.id])
    }

    /** 一般打牌被和下時沒有呼叫轉移。 */
    @Test
    fun `an ordinary discard moves no kan money`() {
        val players = Wind.entries.map { player(it) }
        val discarder = players[0].copy(actionHistory = listOf(GameAction.Draw, GameAction.Discard(Uuid.random())))
        val state = table(listOf(discarder) + players.drop(1), payments = listOf(SichuanKanPayment(discarder.id, Uuid.random(), mapOf(players[1].id to 2))))

        val context = WinExtraPaymentContext(tableState = state, winnerIds = listOf(players[1].id), discarderId = discarder.id, resolutions = emptyMap())

        assertEquals(emptyList(), module(SichuanRuleConfig()).resolveWinExtraPayments(context))
    }

    /**
     * 流局時：
     *
     * - 花豬付給其他玩家各 8（封頂 3 番），包含已經和牌離開的玩家。
     * - 沒聽牌的玩家付給聽牌的玩家最大番數的分數（平和 1）。
     * - 沒聽牌的玩家退還收到的槓錢，已經呼叫轉移的不退。
     * - 已經和牌離開的玩家不參與查大叫，但會拿回付出的槓錢。
     */
    @Test
    fun `exhaustive draw checks flower pigs and ready hands and refunds kan money`() {
        val voidBamboo = ComponentSet.EMPTY.with(SichuanPlayerComponents.VOID_SUIT, Tile.Suit.Bamboo)
        val ready = player(Wind.EAST, hand = hand(Tile.Suit.Character to listOf(1, 2, 3, 7, 8, 9), Tile.Suit.Dot to listOf(2, 3, 4, 4, 5, 5, 6)), components = voidBamboo)
        val pig = player(Wind.SOUTH, hand = hand(Tile.Suit.Character to listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 1, 1, 1), Tile.Suit.Bamboo to listOf(5)), components = voidBamboo)
        val transferredKan = tile(Tile.Suit.Dot, 9)
        val transferredDiscard = tile(Tile.Suit.Dot, 8)
        val notReady = player(Wind.WEST, hand = hand(Tile.Suit.Character to listOf(1, 3, 5, 7, 9, 2, 4), Tile.Suit.Dot to listOf(1, 3, 5, 7, 9, 2)), components = voidBamboo)
            .copy(actionHistory = listOf(GameAction.Kan(GameAction.KanType.CLOSED_KAN, transferredKan.id, emptyList()), GameAction.Draw, GameAction.Discard(transferredDiscard.id), GameAction.Draw))
        val finished = player(Wind.NORTH, components = voidBamboo).copy(actionHistory = listOf(GameAction.Ron(transferredDiscard.id)))
        val payments = listOf(
            SichuanKanPayment(notReady.id, Uuid.random(), mapOf(ready.id to 2, pig.id to 2, finished.id to 2)),
            SichuanKanPayment(notReady.id, transferredKan.id, mapOf(pig.id to 2)),
        )
        val state = table(listOf(ready, pig, notReady, finished), payments).copy(finishedPlayerIds = setOf(finished.id))

        val result = module(SichuanRuleConfig()).declareExhaustiveDraw(state)!!

        assertEquals(mapOf(ready.id to 11, pig.id to -22, notReady.id to 1, finished.id to 10), result.scoreDeltas)
        assertEquals(setOf(ready.id), result.tenpaiPlayerIds)
        assertEquals(listOf(ready.id), result.revealedHands.map { it.playerId })
        assertEquals(mapOf(pig.id to SichuanSettlementIds.FLOWER_PIG), result.statusIdsByPlayerId)
        val flowerPigCheck = SichuanSettlementIds.FLOWER_PIG_CHECK
        val notReadyCheck = SichuanSettlementIds.NOT_READY_CHECK
        val kanRefund = SichuanSettlementIds.KAN_REFUND
        assertEquals(
            expected = mapOf(
                ready.id to listOf(SettlementPaymentReason(flowerPigCheck, 8), SettlementPaymentReason(notReadyCheck, 1), SettlementPaymentReason(kanRefund, 2)),
                pig.id to listOf(SettlementPaymentReason(flowerPigCheck, -24), SettlementPaymentReason(kanRefund, 2)),
                notReady.id to listOf(SettlementPaymentReason(flowerPigCheck, 8), SettlementPaymentReason(notReadyCheck, -1), SettlementPaymentReason(kanRefund, -6)),
                finished.id to listOf(SettlementPaymentReason(flowerPigCheck, 8), SettlementPaymentReason(kanRefund, 2)),
            ),
            actual = result.paymentReasonsByPlayerId,
        )
    }

    /** 關閉呼叫轉移時，槓後打出的牌被和下也沒有轉出槓錢，沒聽牌的槓牌者流局時照樣全數退還。 */
    @Test
    fun `kan money that was not transferred is refunded when transfers are off`() {
        val kanTile = tile(Tile.Suit.Dot, 9)
        val discarded = tile(Tile.Suit.Dot, 8)
        val payer = player(Wind.EAST)
        val notReady = player(Wind.SOUTH, hand = hand(Tile.Suit.Character to listOf(1, 3, 5, 7, 9, 2, 4), Tile.Suit.Dot to listOf(1, 3, 5, 7, 9, 2)))
            .copy(actionHistory = listOf(GameAction.Kan(GameAction.KanType.CLOSED_KAN, kanTile.id, emptyList()), GameAction.Draw, GameAction.Discard(discarded.id), GameAction.Draw))
        val winner = player(Wind.WEST).copy(actionHistory = listOf(GameAction.Ron(discarded.id)))
        val state = table(listOf(payer, notReady, winner), payments = listOf(SichuanKanPayment(notReady.id, kanTile.id, mapOf(payer.id to 2))))
            .copy(finishedPlayerIds = setOf(winner.id))
        val config = SichuanRuleConfig(kanTransfer = false, flowerPigCheck = false, notReadyCheck = false)

        val result = module(config).declareExhaustiveDraw(state)!!

        assertEquals(listOf(SettlementPaymentReason(SichuanSettlementIds.KAN_REFUND, -2)), result.paymentReasonsByPlayerId[notReady.id])
        assertEquals(listOf(SettlementPaymentReason(SichuanSettlementIds.KAN_REFUND, 2)), result.paymentReasonsByPlayerId[payer.id])
    }

    /** 關閉查花豬、查大叫與退槓錢時流局不收付。 */
    @Test
    fun `exhaustive draw pays nothing when every check is off`() {
        val voidBamboo = ComponentSet.EMPTY.with(SichuanPlayerComponents.VOID_SUIT, Tile.Suit.Bamboo)
        val pig = player(Wind.SOUTH, hand = hand(Tile.Suit.Bamboo to listOf(5)), components = voidBamboo)
        val state = table(listOf(player(Wind.EAST), pig, player(Wind.WEST), player(Wind.NORTH)), payments = emptyList())
        val config = SichuanRuleConfig(flowerPigCheck = false, notReadyCheck = false, kanRefundWhenNotReady = false)

        val result = module(config).declareExhaustiveDraw(state)!!

        assertEquals(state.players.associate { it.id to 0 }, result.scoreDeltas)
        assertEquals(emptyMap(), result.statusIdsByPlayerId)
        assertEquals(emptyMap(), result.paymentReasonsByPlayerId)
    }

    /** 關閉查花豬時，手上還有定缺花色的玩家即使牌型差一張就和，查大叫也算沒聽牌，付給聽牌的玩家。 */
    @Test
    fun `a hand holding its void suit is not ready even when the flower pig check is off`() {
        val voidBamboo = ComponentSet.EMPTY.with(SichuanPlayerComponents.VOID_SUIT, Tile.Suit.Bamboo)
        val ready = player(Wind.EAST, hand = hand(Tile.Suit.Character to listOf(1, 2, 3, 7, 8, 9), Tile.Suit.Dot to listOf(2, 3, 4, 4, 5, 5, 6)), components = voidBamboo)
        val holder = player(
            wind = Wind.SOUTH,
            hand = hand(Tile.Suit.Character to listOf(1, 2, 3, 7, 8, 9), Tile.Suit.Dot to listOf(2, 3, 4, 5, 5), Tile.Suit.Bamboo to listOf(5, 6)),
            components = voidBamboo,
        )
        val state = table(listOf(ready, holder), payments = emptyList())
        val config = SichuanRuleConfig(flowerPigCheck = false, kanRefundWhenNotReady = false)

        val result = module(config).declareExhaustiveDraw(state)!!

        assertEquals(setOf(ready.id), result.tenpaiPlayerIds)
        assertEquals(listOf(ready.id), result.revealedHands.map { it.playerId })
        assertEquals(listOf(SettlementPaymentReason(SichuanSettlementIds.NOT_READY_CHECK, -1)), result.paymentReasonsByPlayerId[holder.id])
    }

    /** 建立規則模組。 */
    private fun module(config: SichuanRuleConfig): SichuanRuleModule = SichuanRuleModule(SichuanRuleModuleIds.SICHUAN, config)

    /**
     * 建立牌牆已摸完、帶有槓錢紀錄的桌況。
     *
     * @param players 依座位排列的玩家。
     * @param payments 這局的槓錢紀錄。
     * @return 桌況。
     */
    private fun table(players: List<MahjongPlayer>, payments: List<SichuanKanPayment>): TableState {
        val state = FakeTableStateFactory.create(players = players, config = SichuanRuleConfig(), tileWall = TileWall(emptyList()))
        return state.copy(components = state.components.with(SichuanTableComponents.KAN_PAYMENTS, SichuanKanPayments(payments)))
    }

    /**
     * 建立手牌。
     *
     * @param suits 各花色的點數。
     * @return 手牌。
     */
    private fun hand(vararg suits: Pair<Tile.Suit, List<Int>>): Hand = Hand(tiles = suits.flatMap { (suit, values) -> values.map { tile(suit, it) } })
}
