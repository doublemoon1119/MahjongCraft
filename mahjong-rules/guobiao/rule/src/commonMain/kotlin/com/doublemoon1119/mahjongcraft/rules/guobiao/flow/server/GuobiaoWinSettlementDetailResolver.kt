package com.doublemoon1119.mahjongcraft.rules.guobiao.flow.server

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.WinSettlementDetailResolver
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.base.toValue
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.GuobiaoWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoHandValueResult
import kotlin.uuid.Uuid

/** 國標麻將的和牌詳情：贏家補出的花牌、成立的番種、各自的番數，以及包含花牌的總番數。沒有花牌時不列花牌，重複成立的番種合為一列。 */
object GuobiaoWinSettlementDetailResolver : WinSettlementDetailResolver {
    override fun resolve(
        state: TableState,
        winnerId: Uuid,
        responsiblePlayerId: Uuid?,
        handValue: HandValueResult,
        publicFace: (TileValue) -> TileFaceView,
    ): List<WinSettlementDetailField> {
        val value = handValue as? GuobiaoHandValueResult ?: return emptyList()
        val entries = value.fanResults.map { result ->
            WinSettlementDetailEntry(
                id = GuobiaoWinSettlementIds.fan(result.type),
                quantity = WinSettlementQuantity(GuobiaoWinSettlementIds.FAN_UNIT, result.totalFan),
            )
        }
        val flowers = state.players.first { it.id == winnerId }.tileAreas[GuobiaoPlayerTileAreaIds.FLOWERS]?.tiles.orEmpty()
        val flowersField = WinSettlementDetailField(
            id = GuobiaoWinSettlementIds.FLOWERS_FIELD,
            value = WinSettlementDetailValue.TileFaces(flowers.map { publicFace(it.toValue()) }),
        )
        return listOfNotNull(
            flowersField.takeIf { flowers.isNotEmpty() },
            WinSettlementDetailField(GuobiaoWinSettlementIds.FAN_FIELD, WinSettlementDetailValue.Entries(entries)),
            WinSettlementDetailField(
                id = GuobiaoWinSettlementIds.FAN_TOTAL_FIELD,
                value = WinSettlementDetailValue.Quantities(listOf(WinSettlementQuantity(GuobiaoWinSettlementIds.FAN_UNIT, value.totalFan))),
            ),
        )
    }
}
