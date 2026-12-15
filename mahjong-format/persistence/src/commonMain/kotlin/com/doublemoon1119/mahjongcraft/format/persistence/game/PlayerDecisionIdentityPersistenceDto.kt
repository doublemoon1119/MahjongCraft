package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [PlayerDecisionIdentity] 的持久化形式。
 *
 * @property matchId 場次 UUID 字串。
 * @property roundSerial 局序。
 * @property openingGeneration 開局世代。
 * @property phase 決策種類。
 * @property occasionId 回應機會或規則選擇視窗的 UUID 字串。自己回合為 null。
 * @property ownTurnRevision 自己回合時的決策修訂。其他決策為 null。
 */
@Serializable
@SerialName("player_decision_identity")
data class PlayerDecisionIdentityPersistenceDto(
    val matchId: String,
    val roundSerial: Int,
    val openingGeneration: Long,
    val phase: PlayerDecisionPhasePersistenceDto,
    val occasionId: String?,
    val ownTurnRevision: Long?,
)
