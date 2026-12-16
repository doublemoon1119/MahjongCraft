package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ConcludedWinBasis
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [ConcludedWinBasis] 的 persistence DTO。
 *
 * @property outcomeId 完整 namespaced 結果 ID。
 * @property winnerPlayerIds 和牌玩家 UUID 字串集合。
 * @property winningTileId 和牌成立所依據的牌張 UUID 字串。
 * @property reactionSourcePlayerId 這次和牌回應的捨牌者或槓的宣告者 UUID 字串。沒有時為 null。
 * @property responsiblePlayerIds 責任玩家 UUID 字串集合。
 */
@Serializable
@SerialName("concluded_win_basis")
data class ConcludedWinBasisPersistenceDto(
    val outcomeId: String,
    val winnerPlayerIds: Set<String>,
    val winningTileId: String,
    val reactionSourcePlayerId: String?,
    val responsiblePlayerIds: Set<String>,
)
