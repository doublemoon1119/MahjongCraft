package com.doublemoon1119.mahjongcraft.rules.hongkong.flow.server

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ResolvedRoundOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.WinSettlementDetailResolver
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.base.toValue
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongFlowerWinDetail
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.flower.HongKongFlowerReplacement
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongHandValueResult
import kotlin.uuid.Uuid

/** 香港麻將的食糊詳情：贏家亮出的花牌、成立的番種、各自的番數，以及套用上限後的總番數。沒有花牌時不列花牌，重複成立的番種合為一列。 */
object HongKongWinSettlementDetailResolver : WinSettlementDetailResolver {
    override fun resolve(
        state: TableState,
        winnerId: Uuid,
        responsiblePlayerId: Uuid?,
        handValue: HandValueResult,
        publicFace: (TileValue) -> TileFaceView,
    ): List<WinSettlementDetailField> {
        val value = handValue as? HongKongHandValueResult ?: return emptyList()
        val flowers = HongKongFlowerReplacement.flowersOf(state, winnerId)
        return listOfNotNull(flowersField(HongKongWinSettlementIds.FLOWERS_FIELD, flowers, publicFace)) + fanFields(value)
    }

    override fun resolveSpecialOutcome(
        state: TableState,
        outcome: ResolvedRoundOutcome,
        publicFace: (TileValue) -> TileFaceView,
    ): List<WinSettlementDetailField>? {
        val detail = outcome.extensionDetail as? HongKongFlowerWinDetail ?: return null
        val (winning, others) = HongKongFlowerReplacement.flowersOf(state, outcome.beneficiaryPlayerIds.single()).partition { it.id == detail.winningFlowerId }
        return listOfNotNull(
            flowersField(HongKongWinSettlementIds.FLOWERS_FIELD, others, publicFace),
            flowersField(HongKongWinSettlementIds.WINNING_FLOWER_FIELD, winning, publicFace),
        ) + fanFields(detail.handValue)
    }

    /**
     * 花牌欄位。
     *
     * @param id 欄位識別碼。
     * @param flowers 要列出的花牌。
     * @param publicFace 將牌值轉成公開牌面的投影。
     * @return 花牌欄位。沒有花牌時為 null。
     */
    private fun flowersField(id: String, flowers: List<IdentifiedTile>, publicFace: (TileValue) -> TileFaceView): WinSettlementDetailField? = if (flowers.isEmpty()) {
        null
    } else {
        WinSettlementDetailField(id, WinSettlementDetailValue.TileFaces(flowers.map { publicFace(it.toValue()) }))
    }

    /**
     * 番種清單與總番數欄位。
     *
     * @param value 計番結果。
     * @return 番種清單與總番數。
     */
    private fun fanFields(value: HongKongHandValueResult): List<WinSettlementDetailField> = listOf(
        WinSettlementDetailField(
            id = HongKongWinSettlementIds.FAN_FIELD,
            value = WinSettlementDetailValue.Entries(value.fanResults.map { WinSettlementDetailEntry(HongKongWinSettlementIds.fan(it.type), fanQuantity(it.totalFan)) }),
        ),
        WinSettlementDetailField(HongKongWinSettlementIds.FAN_TOTAL_FIELD, WinSettlementDetailValue.Quantities(listOf(fanQuantity(value.totalFan)))),
    )

    /**
     * 帶番數單位的數值。
     *
     * @param fan 番數。
     * @return 數值。
     */
    private fun fanQuantity(fan: Int): WinSettlementQuantity = WinSettlementQuantity(HongKongWinSettlementIds.FAN_UNIT, fan)
}
