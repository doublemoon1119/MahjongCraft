package com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence

import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanExchangeDirection
import kotlinx.serialization.Serializable

/** [SichuanExchangeDirection] 的persistence DTO。 */
@Serializable
enum class SichuanExchangeDirectionPersistenceDto {
    /** 隨機。 */
    RANDOM,

    /** 交給下家。 */
    NEXT_PLAYER,

    /** 交給對家。 */
    OPPOSITE_PLAYER,

    /** 交給上家。 */
    PREVIOUS_PLAYER,
}
