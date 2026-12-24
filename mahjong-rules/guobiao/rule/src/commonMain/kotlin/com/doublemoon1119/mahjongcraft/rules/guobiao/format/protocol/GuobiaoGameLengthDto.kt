package com.doublemoon1119.mahjongcraft.rules.guobiao.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.GameLengthDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoGameLength
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [GuobiaoGameLength] 的網路 DTO。
 *
 * @property value 選定的長度。
 */
@Serializable
@SerialName("mahjongcraft:guobiao/game_length")
data class GuobiaoGameLengthDto(val value: GuobiaoGameLengthValueDto) : GameLengthDto
