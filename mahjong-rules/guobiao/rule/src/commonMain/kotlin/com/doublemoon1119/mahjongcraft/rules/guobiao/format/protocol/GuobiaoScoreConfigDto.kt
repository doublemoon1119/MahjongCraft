package com.doublemoon1119.mahjongcraft.rules.guobiao.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.ScoreConfigDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoScoreConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [GuobiaoScoreConfig] 的網路 DTO。計分方式固定，沒有內容。 */
@Serializable
@SerialName("mahjongcraft:guobiao/score_config")
data object GuobiaoScoreConfigDto : ScoreConfigDto
