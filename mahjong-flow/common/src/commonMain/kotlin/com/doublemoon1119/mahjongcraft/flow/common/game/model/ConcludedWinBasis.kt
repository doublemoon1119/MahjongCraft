package com.doublemoon1119.mahjongcraft.flow.common.game.model

import com.doublemoon1119.mahjongcraft.logic.base.NamespacedId
import kotlin.uuid.Uuid

/**
 * 以和牌結束本局的那一筆寫入所依據的和牌資料。寫入時推導並保存，之後判定本局要不要繼續與寫入結算摘要時只讀這份，
 * 不從之後的桌況重新推導。
 *
 * @property outcomeId 本局結果的完整 namespaced 識別碼，例如一般自摸、一般榮和或規則選擇直接成立的和牌結果。
 * @property winnerPlayerIds 這次一起成立的所有贏家。
 * @property winningTileId 這次和牌成立所依據的牌張。
 * @property reactionSourcePlayerId 這次和牌回應的捨牌者或槓的宣告者（被搶槓的加槓或暗槓）。不是回應別人的牌而和牌時
 *   為 null，例如自摸或規則選擇直接成立的和牌。
 * @property responsiblePlayerIds 需為這次和牌付款負責的玩家。沒有特定責任玩家時為空集合。
 */
data class ConcludedWinBasis(
    val outcomeId: String,
    val winnerPlayerIds: Set<Uuid>,
    val winningTileId: Uuid,
    val reactionSourcePlayerId: Uuid?,
    val responsiblePlayerIds: Set<Uuid>,
) {
    init {
        NamespacedId.requireValid(outcomeId) { "Concluded win outcome ID must be namespaced: $outcomeId" }
        require(winnerPlayerIds.isNotEmpty()) { "Concluded win must have at least one winner" }
        require(reactionSourcePlayerId == null || reactionSourcePlayerId !in winnerPlayerIds) {
            "Concluded win reaction source must not be a winner"
        }
        require(winnerPlayerIds.none { it in responsiblePlayerIds }) {
            "Concluded win winners must not be responsible for their own win"
        }
    }

    /** 所有出現在這份依據中的玩家。 */
    internal val involvedPlayerIds: Set<Uuid> get() = winnerPlayerIds + responsiblePlayerIds + setOfNotNull(reactionSourcePlayerId)
}
