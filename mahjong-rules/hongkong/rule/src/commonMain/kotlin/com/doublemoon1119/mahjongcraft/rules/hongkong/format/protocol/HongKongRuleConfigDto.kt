package com.doublemoon1119.mahjongcraft.rules.hongkong.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.MahjongRuleConfigDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [HongKongRuleConfig] 的網路 DTO。規則固定值不傳送。
 *
 * @property useFlowerTiles 是否使用花牌。
 * @property multipleWinners 多人食同一張牌時是否都算。
 * @property liability 是否採用包牌。
 * @property dealerRepeats 莊家食糊後是否續莊。
 * @property minimumWinConstraint 起糊番數。
 * @property gameLength 一場打幾局。
 * @property scoreConfig 計分設定。
 */
@Serializable
@SerialName("mahjongcraft:hongkong/rule_config")
data class HongKongRuleConfigDto(
    val useFlowerTiles: Boolean,
    val multipleWinners: Boolean,
    val liability: Boolean,
    val dealerRepeats: Boolean,
    val minimumWinConstraint: Int,
    val gameLength: HongKongGameLengthDto,
    val scoreConfig: HongKongScoreConfigDto,
) : MahjongRuleConfigDto
