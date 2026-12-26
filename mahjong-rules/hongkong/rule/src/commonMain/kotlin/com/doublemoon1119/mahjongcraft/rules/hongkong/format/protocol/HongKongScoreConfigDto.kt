package com.doublemoon1119.mahjongcraft.rules.hongkong.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.ScoreConfigDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongScoreConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [HongKongScoreConfig] 的網路 DTO。
 *
 * @property discardPayment 食出銃時由誰付分。
 * @property pointScale 番數增加時分數的倍率。
 */
@Serializable
@SerialName("mahjongcraft:hongkong/score_config")
data class HongKongScoreConfigDto(
    val discardPayment: HongKongDiscardPaymentDto,
    val pointScale: HongKongPointScaleDto,
) : ScoreConfigDto
