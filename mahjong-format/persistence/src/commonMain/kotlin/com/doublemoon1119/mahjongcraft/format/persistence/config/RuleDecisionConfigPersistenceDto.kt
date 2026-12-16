package com.doublemoon1119.mahjongcraft.format.persistence.config

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * [RuleDecisionConfig] 的 persistence DTO。
 *
 * @property base 每次玩家規則選擇可使用的基本時間。
 */
@Serializable
@SerialName("rule_decision_config")
data class RuleDecisionConfigPersistenceDto(
    val base: Duration,
)
