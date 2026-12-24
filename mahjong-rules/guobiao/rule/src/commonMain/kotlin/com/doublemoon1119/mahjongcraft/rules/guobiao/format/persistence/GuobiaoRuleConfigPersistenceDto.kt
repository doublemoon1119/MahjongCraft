package com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence

import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [GuobiaoRuleConfig] 的 persistence DTO。
 *
 * @property useFlowerTiles 是否使用花牌。
 * @property optionalFlowerReplacement 玩家是否可以不補花。
 * @property minimumWinConstraint 起和番數。
 * @property gameLength 一場打幾局。
 */
@Serializable
@SerialName("guobiao_rule_config")
data class GuobiaoRuleConfigPersistenceDto(
    val useFlowerTiles: Boolean,
    val optionalFlowerReplacement: Boolean,
    val minimumWinConstraint: Int,
    val gameLength: GuobiaoGameLengthPersistenceDto,
)
