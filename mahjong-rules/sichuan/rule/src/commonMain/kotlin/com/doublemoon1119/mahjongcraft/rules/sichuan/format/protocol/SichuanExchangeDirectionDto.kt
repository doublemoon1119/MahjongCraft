package com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol

import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanExchangeDirection
import kotlinx.serialization.Serializable

/** [SichuanExchangeDirection] 的網路 DTO。 */
@Serializable
enum class SichuanExchangeDirectionDto {
    /** 隨機。 */
    RANDOM,

    /** 交給下家。 */
    NEXT_PLAYER,

    /** 交給對家。 */
    OPPOSITE_PLAYER,

    /** 交給上家。 */
    PREVIOUS_PLAYER,
}
