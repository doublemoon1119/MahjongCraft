package com.doublemoon1119.mahjongcraft.rules.guobiao.flow.server

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.GuobiaoWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.table
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoHandValueCalculator
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.handOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** 國標麻將和牌詳情列出番種與總番數。 */
class GuobiaoWinSettlementDetailResolverTest {
    /** 每個成立的番種一列，番數與計番結果相同，最後列出總番數。 */
    @Test
    fun `fans and the total are listed`() {
        val state = table()
        val value = GuobiaoHandValueCalculator().calculate(handOf(standing = "123456789m11p78p", winning = "9p"))

        val fields = GuobiaoWinSettlementDetailResolver.resolve(state, state.players[1].id, null, value) { error("No tile faces") }

        assertEquals(
            expected = listOf(
                WinSettlementDetailField(
                    id = GuobiaoWinSettlementIds.FAN_FIELD,
                    value = WinSettlementDetailValue.Entries(value.fanResults.map { WinSettlementDetailEntry(GuobiaoWinSettlementIds.fan(it.type), fan(it.totalFan)) }),
                ),
                WinSettlementDetailField(GuobiaoWinSettlementIds.FAN_TOTAL_FIELD, WinSettlementDetailValue.Quantities(listOf(fan(value.totalFan)))),
            ),
            actual = fields,
        )
        assertEquals(value.totalFan, value.fanResults.sumOf { it.totalFan })
    }

    /** 每個番種都有自己的條目 ID，可以反查。 */
    @Test
    fun `every fan has its own id`() {
        val ids = GuobiaoFanType.entries.map(GuobiaoWinSettlementIds::fan)

        assertEquals(ids.size, ids.toSet().size)
        assertEquals(GuobiaoFanType.entries.toList(), ids.map { assertNotNull(GuobiaoWinSettlementIds.fanType(it)) })
    }

    /** 番數。 */
    private fun fan(amount: Int) = WinSettlementQuantity(GuobiaoWinSettlementIds.FAN_UNIT, amount)
}
