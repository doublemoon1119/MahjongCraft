package com.doublemoon1119.mahjongcraft.rules.hongkong.flow

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PaymentReasonOutcomeDetail
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongHandValueResult
import kotlin.uuid.Uuid

/**
 * 花糊提供給結算呈現的公開詳情。
 *
 * @property handValue 花糊的計番結果。
 * @property winningFlowerId 最後亮出的花牌。
 * @property paymentReasonIdsByPlayerId 包牌者的付款原因。沒有人包牌時為空。
 */
data class HongKongFlowerWinDetail(
    val handValue: HongKongHandValueResult,
    val winningFlowerId: Uuid,
    override val paymentReasonIdsByPlayerId: Map<Uuid, String>,
) : PaymentReasonOutcomeDetail
