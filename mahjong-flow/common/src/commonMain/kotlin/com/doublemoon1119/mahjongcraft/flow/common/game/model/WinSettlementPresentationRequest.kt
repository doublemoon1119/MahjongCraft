package com.doublemoon1119.mahjongcraft.flow.common.game.model

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import kotlin.uuid.Uuid

/**
 * 胡牌演出之後依序顯示贏家詳情、最後顯示共用排行的 request。
 *
 * 本局結束時一併列出本局多筆胡牌，見 `RoundEndScoreTotal`：較早的胡牌只列贏家詳情（[includesScoreRanking] 為 false），
 * 最後一筆的排行改成整局合計。
 *
 * @property outcomeId 胡牌結算原因 ID。
 * @property ruleModuleId 本局使用的規則模組 ID。平台依此選擇呈現方式。
 * @property isTsumo 是否自摸。
 * @property winners 各贏家的胡牌詳情。
 * @property ranking 結算前後的分數排行。
 * @property includesWinnerDetails 是否提供贏家詳情。為 false 時只提供分數變動，例如中途胡牌時贏家的牌已經公開在桌上
 * （見 [ContinuingWinSettlementDetail]）。
 * @property includesScoreRanking 是否顯示分數排行。為 false 時只列贏家詳情，排行由本局之後的結算合計列出。
 * @property paymentReasonsByPlayerId 排行中分數有變的玩家這次依原因逐筆列出的收付，例如和牌點數、包牌、供託與規則的額外收付。
 *   呈現層依原因 ID 查出顯示文字，不認識任何規則。
 *   - key 必須是 [ranking] 中的玩家。
 *   - 有列出的玩家，金額加總等於排行中的分數變化。同一次結算裡原因不重複；整局合計時同一原因可出現多次，
 *     例如同一位玩家兩次和牌各一筆。
 *   - 沒有逐筆資料的結算（例如規則直接給出分數變化的特殊結果）為空 map。
 * @property detailsUnavailable 至少一位贏家的規則詳情解析失敗。各贏家分開解析：
 * - 解析失敗的贏家，詳情欄位以空清單代替。
 * - 解析成功的贏家保留自己的詳情，例如雙響時其中一家失敗，另一家的詳情照常顯示。
 * - 贏家、分數與名次不受影響。任一位失敗時，這筆交易不發出內建成就。
 * @property firstWinnerPosition 這筆結算第一位贏家在依序列出的贏家中的順序，從 1 開始。
 *   本局結束時一併列出多筆胡牌時，由 `RoundEndScoreTotal` 接續編號；單獨列出時為 1。
 * @property winnerTotal 依序列出的贏家總數，例如本局結束時一併列出的每次和牌的贏家合計。單獨列出時為這筆的贏家數。
 */
data class WinSettlementPresentationRequest(
    val outcomeId: String,
    val ruleModuleId: String,
    val isTsumo: Boolean,
    val winners: List<WinSettlementWinnerPresentation>,
    val ranking: ScoreRankingPresentation,
    val includesWinnerDetails: Boolean = true,
    val includesScoreRanking: Boolean = true,
    val paymentReasonsByPlayerId: Map<Uuid, List<SettlementPaymentReason>> = emptyMap(),
    val detailsUnavailable: Boolean = false,
    val firstWinnerPosition: Int = 1,
    val winnerTotal: Int = winners.size,
) {
    init {
        require(winners.isNotEmpty())
        require(firstWinnerPosition >= 1 && firstWinnerPosition + winners.size - 1 <= winnerTotal) { "Winner positions must fall within the winner total" }
        require(includesWinnerDetails || includesScoreRanking) { "A win settlement must show the winner details or the score ranking" }
        paymentReasonsByPlayerId.forEach { (playerId, reasons) ->
            val player = requireNotNull(ranking.players.firstOrNull { it.playerId == playerId }) { "Payment reasons must belong to ranked players" }
            require(reasons.isNotEmpty() && reasons.sumOf { it.amount.toLong() } == player.currentScore.toLong() - player.previousScore) {
                "Payment reasons of $playerId must add up to the score change"
            }
        }
        NamespacedId.requireValid(outcomeId) { "Win settlement outcome ID must be namespaced: $outcomeId" }
        NamespacedId.requireValid(ruleModuleId) { "Rule module ID must be namespaced: $ruleModuleId" }
    }
}
