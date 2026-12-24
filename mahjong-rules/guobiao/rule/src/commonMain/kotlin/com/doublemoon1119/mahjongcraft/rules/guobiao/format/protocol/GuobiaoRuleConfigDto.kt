package com.doublemoon1119.mahjongcraft.rules.guobiao.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.MahjongRuleConfigDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [GuobiaoRuleConfig] 的網路 DTO。規則固定值不傳送。
 *
 * @property useFlowerTiles 是否使用花牌。
 * @property optionalFlowerReplacement 玩家是否可以不補花。
 * @property minimumWinConstraint 起和番數。
 * @property gameLength 一場打幾局。
 */
@Serializable
@SerialName("mahjongcraft:guobiao/rule_config")
data class GuobiaoRuleConfigDto(
    val useFlowerTiles: Boolean,
    val optionalFlowerReplacement: Boolean,
    val minimumWinConstraint: Int,
    val gameLength: GuobiaoGameLengthDto,
) : MahjongRuleConfigDto
