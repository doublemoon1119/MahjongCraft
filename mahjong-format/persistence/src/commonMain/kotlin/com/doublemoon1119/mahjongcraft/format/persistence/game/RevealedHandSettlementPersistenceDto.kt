package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.TilePersistenceDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
/** 流局公開手牌與等待牌的持久化表示。 */
@Serializable
@SerialName("revealed_hand_settlement")
data class RevealedHandSettlementPersistenceDto(
    /** 公開手牌所屬玩家的 UUID 字串。 */
    val playerId: String,
    /** 該玩家流局時的等待牌。 */
    val waitingTiles: List<TilePersistenceDto>,
)
