package com.doublemoon1119.mahjongcraft.rules.hongkong.flow.server

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ResolvedRoundOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundOutcomePresentationClassification
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongFlowerWinDetail
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinCelebrationCueResolver
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.flower
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.player
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.table
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongHandValueCalculator
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongWinSituation
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.handOf
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** 香港麻將食糊詳情列出花牌、番種與總番數。 */
class HongKongWinSettlementDetailResolverTest {
    /** 贏家的花牌在前，接著每個番種一列，最後是總番數。其他玩家的花牌不列。 */
    @Test
    fun `flowers fans and the total are listed`() {
        val spring = flower(HongKongTileTypes.SPRING)
        val state = table(player(Wind.SOUTH, flowers = listOf(spring)), player(Wind.WEST, flowers = listOf(flower(HongKongTileTypes.PLUM))))
        val value = HongKongHandValueCalculator(1).calculate(handOf(standing = "123456789m11p78p", winning = "9p", isTsumo = true))

        val fields = HongKongWinSettlementDetailResolver.resolve(state, state.players[1].id, null, value) { TileFaceView(it.tile) }

        assertEquals(
            expected = listOf(
                WinSettlementDetailField(HongKongWinSettlementIds.FLOWERS_FIELD, WinSettlementDetailValue.TileFaces(listOf(TileFaceView(spring.tile)))),
                WinSettlementDetailField(
                    id = HongKongWinSettlementIds.FAN_FIELD,
                    value = WinSettlementDetailValue.Entries(value.fanResults.map { WinSettlementDetailEntry(HongKongWinSettlementIds.fan(it.type), fan(it.totalFan)) }),
                ),
                WinSettlementDetailField(HongKongWinSettlementIds.FAN_TOTAL_FIELD, WinSettlementDetailValue.Quantities(listOf(fan(value.totalFan)))),
            ),
            actual = fields,
        )
    }

    /** 花糊時，最後亮出的花牌與其他花牌分開列。 */
    @Test
    fun `the winning flower is listed on its own`() {
        val flowers = HongKongTileTypes.ALL.take(7).map(::flower)
        val state = table(player(Wind.SOUTH, flowers = flowers))
        val winner = state.players[1].id
        val value = HongKongHandValueCalculator(3).calculateFlowerWin(flowers.map { it.tile }, HongKongWinSituation())
        val outcome = ResolvedRoundOutcome(
            id = HongKongRoundOutcomeIds.FLOWER_WIN,
            settledTableState = state,
            beneficiaryPlayerIds = setOf(winner),
            scoreDeltas = state.players.associate { it.id to 0 },
            transitionDirective = RoundTransitionDirective.PassToNextSeat,
            presentationClassification = RoundOutcomePresentationClassification.WIN_EQUIVALENT,
            extensionDetail = HongKongFlowerWinDetail(value, flowers.last().id, emptyMap()),
        )

        val fields = assertNotNull(HongKongWinSettlementDetailResolver.resolveSpecialOutcome(state, outcome) { TileFaceView(it.tile) })

        assertEquals(WinSettlementDetailValue.TileFaces(flowers.dropLast(1).map { TileFaceView(it.tile) }), fields.first { it.id == HongKongWinSettlementIds.FLOWERS_FIELD }.value)
        assertEquals(WinSettlementDetailValue.TileFaces(listOf(TileFaceView(flowers.last().tile))), fields.first { it.id == HongKongWinSettlementIds.WINNING_FLOWER_FIELD }.value)
        assertNull(HongKongWinSettlementDetailResolver.resolveSpecialOutcome(state, outcome.copy(extensionDetail = null)) { TileFaceView(it.tile) })
    }

    /** 每個番種都有自己的條目 ID，可以反查。所有例牌都有展示理由，其他番種沒有。 */
    @Test
    fun `every fan has its own id and every limit hand a cue`() {
        val ids = HongKongFanType.entries.map(HongKongWinSettlementIds::fan)

        assertEquals(ids.size, ids.toSet().size)
        assertEquals(HongKongFanType.entries.toList(), ids.map { assertNotNull(HongKongWinSettlementIds.fanType(it)) })
        assertEquals(HongKongFanType.entries.filter { it.isLimit }.toSet(), HongKongWinCelebrationCueIds.limitHandTypes.toSet())
        val flush = HongKongHandValueCalculator(1).calculate(handOf(standing = "123345567p1178p", winning = "9p"))
        val orphans = HongKongHandValueCalculator(1).calculate(handOf(standing = "119m1p19sESWNCFB", winning = "9p"))
        assertEquals(emptyList(), HongKongWinCelebrationCueResolver.resolve(flush))
        assertEquals(listOf("mahjongcraft:hongkong/limit_hand/thirteen_orphans"), HongKongWinCelebrationCueResolver.resolve(orphans))
    }

    /** 番數。 */
    private fun fan(amount: Int) = WinSettlementQuantity(HongKongWinSettlementIds.FAN_UNIT, amount)
}
