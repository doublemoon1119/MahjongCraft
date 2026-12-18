package com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.rule.GameLengthDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanGameLength
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [SichuanGameLength] 的網路 DTO。
 *
 * @property totalRounds 整場的局數。
 */
@Serializable
@SerialName("mahjongcraft:sichuan/game_length")
data class SichuanGameLengthDto(
    val totalRounds: Int,
) : GameLengthDto
