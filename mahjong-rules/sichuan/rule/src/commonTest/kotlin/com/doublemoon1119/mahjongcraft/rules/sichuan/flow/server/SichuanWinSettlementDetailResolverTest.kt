package com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.SichuanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.player
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.table
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanResult
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanHandValueResult
import kotlin.test.Test
import kotlin.test.assertEquals

/** 四川麻將和牌詳情列出番種與封頂後的番數。 */
class SichuanWinSettlementDetailResolverTest {
    /** 清一色帶兩根共 4 番，封頂 3 番時合計顯示 3 番；天胡不列番數。 */
    @Test
    fun `fans are listed and the total is capped`() {
        val state = table(player(Wind.SOUTH))
        val value = SichuanHandValueResult(
            isWinningHand = true,
            fans = listOf(SichuanFanResult(SichuanFanType.FULL_FLUSH), SichuanFanResult(SichuanFanType.ROOT, count = 2), SichuanFanResult(SichuanFanType.HEAVENLY_WIN)),
            rawFan = 4,
            totalFan = 3,
        )

        val fields = SichuanWinSettlementDetailResolver.resolve(state, state.players[1].id, null, value) { error("No tile faces") }

        assertEquals(
            expected = listOf(
                WinSettlementDetailField(
                    id = SichuanWinSettlementIds.FAN_FIELD,
                    value = WinSettlementDetailValue.Entries(
                        entries = listOf(
                            WinSettlementDetailEntry(SichuanWinSettlementIds.fan(SichuanFanType.FULL_FLUSH), fan(2)),
                            WinSettlementDetailEntry(SichuanWinSettlementIds.fan(SichuanFanType.ROOT), fan(2)),
                            WinSettlementDetailEntry(SichuanWinSettlementIds.fan(SichuanFanType.HEAVENLY_WIN)),
                        ),
                    ),
                ),
                WinSettlementDetailField(SichuanWinSettlementIds.FAN_TOTAL_FIELD, WinSettlementDetailValue.Quantities(listOf(fan(3)))),
            ),
            actual = fields,
        )
    }

    /** 番數。 */
    private fun fan(amount: Int) = WinSettlementQuantity(SichuanWinSettlementIds.FAN_UNIT, amount)
}
