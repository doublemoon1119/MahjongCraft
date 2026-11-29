package com.doublemoon1119.mahjongcraft.flow.common.game.model

import com.doublemoon1119.mahjongcraft.logic.base.NamespacedId
import com.doublemoon1119.mahjongcraft.logic.module.WinSettlementResult
import kotlin.uuid.Uuid

/**
 * 胡牌演出之後依序顯示贏家詳情、最後顯示共用排行的 request。
 *
 * @property outcomeId 胡牌結算原因 ID。
 * @property ruleModuleId 本局使用的規則模組 ID。平台依此選擇呈現方式。
 * @property isTsumo 是否自摸。
 * @property winners 各贏家的胡牌詳情。
 * @property ranking 結算前後的分數排行。
 * @property includesWinnerDetails 是否提供贏家詳情。為 false 時只提供分數變動，例如中途胡牌時贏家的牌已經公開在桌上
 * （見 [ContinuingWinSettlementDetail]）。
 * @property paymentReasonIdsByPlayerId 排行中付款方式有別於一般結算的玩家，對應規則提供的付款原因 ID
 * （見 [WinSettlementResult.paymentReasonIdsByPlayerId]）。呈現層依 ID 查出顯示文字，不認識任何規則。
 * key 必須是 [ranking] 中的玩家。
 * @property detailsUnavailable 至少一位贏家的規則詳情解析失敗。各贏家分開解析：
 * - 解析失敗的贏家，詳情欄位以空清單代替。
 * - 解析成功的贏家保留自己的詳情，例如雙響時其中一家失敗，另一家的詳情照常顯示。
 * - 贏家、分數與名次不受影響。任一位失敗時，這筆交易不發出內建成就。
 */
data class WinSettlementPresentationRequest(
    val outcomeId: String,
    val ruleModuleId: String,
    val isTsumo: Boolean,
    val winners: List<WinSettlementWinnerPresentation>,
    val ranking: ScoreRankingPresentation,
    val includesWinnerDetails: Boolean = true,
    val paymentReasonIdsByPlayerId: Map<Uuid, String> = emptyMap(),
    val detailsUnavailable: Boolean = false,
) {
    init {
        require(winners.isNotEmpty())
        require(paymentReasonIdsByPlayerId.keys.all { playerId -> ranking.players.any { it.playerId == playerId } })
        require(paymentReasonIdsByPlayerId.values.all(NamespacedId::isValid)) { "Payment reason IDs must be namespaced" }
        NamespacedId.requireValid(outcomeId) { "Win settlement outcome ID must be namespaced: $outcomeId" }
        NamespacedId.requireValid(ruleModuleId) { "Rule module ID must be namespaced: $ruleModuleId" }
    }
}
