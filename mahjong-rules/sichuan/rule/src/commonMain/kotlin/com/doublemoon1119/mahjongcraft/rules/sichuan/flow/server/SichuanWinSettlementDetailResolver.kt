package com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.WinSettlementDetailResolver
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.SichuanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanHandValueResult
import kotlin.uuid.Uuid

/**
 * 四川麻將的和牌詳情：成立的番種與番數，以及計入付款的番數。
 *
 * 天胡、地胡直接以封頂計，條目不另列番數。番數超過封頂時，合計顯示封頂後的番數。
 */
object SichuanWinSettlementDetailResolver : WinSettlementDetailResolver {
    override fun resolve(
        state: TableState,
        winnerId: Uuid,
        responsiblePlayerId: Uuid?,
        handValue: HandValueResult,
        publicFace: (TileValue) -> TileFaceView,
    ): List<WinSettlementDetailField> {
        val value = handValue as? SichuanHandValueResult ?: return emptyList()
        val entries = value.fans.map { result ->
            val fan = result.type.fan * result.count
            WinSettlementDetailEntry(
                id = SichuanWinSettlementIds.fan(result.type),
                quantity = WinSettlementQuantity(SichuanWinSettlementIds.FAN_UNIT, fan).takeIf { result.type.fan > 0 || result.type.isPattern },
            )
        }
        return listOf(
            WinSettlementDetailField(SichuanWinSettlementIds.FAN_FIELD, WinSettlementDetailValue.Entries(entries)),
            WinSettlementDetailField(
                id = SichuanWinSettlementIds.FAN_TOTAL_FIELD,
                value = WinSettlementDetailValue.Quantities(listOf(WinSettlementQuantity(SichuanWinSettlementIds.FAN_UNIT, value.totalFan))),
            ),
        )
    }
}
