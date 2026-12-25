package com.doublemoon1119.mahjongcraft.rules.hongkong.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.ScoreConfigDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongScoreConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [HongKongScoreConfig] 的網路 DTO。計分方式固定，沒有內容。 */
@Serializable
@SerialName("mahjongcraft:hongkong/score_config")
data object HongKongScoreConfigDto : ScoreConfigDto
