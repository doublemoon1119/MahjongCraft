package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.InterruptedDecisionBase
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * [InterruptedDecisionBase] 的持久化形式。
 *
 * @property decision 暫停時玩家正在做的決策。
 * @property base 尚未使用的基本思考時間。
 */
@Serializable
@SerialName("interrupted_decision_base")
data class InterruptedDecisionBasePersistenceDto(
    val decision: PlayerDecisionIdentityPersistenceDto,
    val base: Duration,
)
