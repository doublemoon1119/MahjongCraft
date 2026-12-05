package com.doublemoon1119.mahjongcraft.flow.persistence.format.game

import kotlinx.serialization.Serializable

/** 玩家決策種類的持久化值。 */
@Serializable
enum class PlayerDecisionPhasePersistenceDto {
    /** 使用獨立規則選擇時間的規則選擇。 */
    RULE_DECISION,

    /** 比照一般遊戲動作使用思考時間的規則選擇。 */
    RULE_ACTION,

    /** 自己的回合。 */
    OWN_TURN,

    /** 回應其他玩家的捨牌。 */
    DISCARD_REACTION,

    /** 回應搶和視窗。 */
    ROBBING_REACTION,
}
