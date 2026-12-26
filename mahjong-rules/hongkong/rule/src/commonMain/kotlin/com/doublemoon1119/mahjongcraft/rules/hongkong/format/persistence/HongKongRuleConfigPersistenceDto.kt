package com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence

import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [HongKongRuleConfig] 的 persistence DTO。
 *
 * @property useFlowerTiles 是否使用花牌。
 * @property multipleWinners 多人食同一張牌時是否都算。
 * @property liability 是否採用包牌。
 * @property dealerRepeats 莊家食糊後是否續莊。
 * @property minimumWinConstraint 起糊番數。
 * @property gameLength 一場打幾局。
 * @property discardPayment 食出銃時由誰付分。
 * @property pointScale 番數增加時分數的倍率。
 */
@Serializable
@SerialName("hongkong_rule_config")
data class HongKongRuleConfigPersistenceDto(
    val useFlowerTiles: Boolean,
    val multipleWinners: Boolean,
    val liability: Boolean,
    val dealerRepeats: Boolean,
    val minimumWinConstraint: Int,
    val gameLength: HongKongGameLengthPersistenceDto,
    val discardPayment: HongKongDiscardPaymentPersistenceDto,
    val pointScale: HongKongPointScalePersistenceDto,
)
