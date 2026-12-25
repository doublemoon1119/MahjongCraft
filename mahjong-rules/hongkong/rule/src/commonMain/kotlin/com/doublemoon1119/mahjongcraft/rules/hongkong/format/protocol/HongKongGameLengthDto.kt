package com.doublemoon1119.mahjongcraft.rules.hongkong.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.GameLengthDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongGameLength
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [HongKongGameLength] 的網路 DTO。
 *
 * @property value 選定的長度。
 */
@Serializable
@SerialName("mahjongcraft:hongkong/game_length")
data class HongKongGameLengthDto(val value: HongKongGameLengthValueDto) : GameLengthDto
