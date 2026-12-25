package com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence

import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongGameLength
import kotlinx.serialization.Serializable

/** [HongKongGameLength] 的 persistence DTO。 */
@Serializable
enum class HongKongGameLengthPersistenceDto {
    /** 一局。 */
    ONE_GAME,

    /** 一圈，四局。 */
    ONE_WIND,

    /** 兩圈，八局。 */
    TWO_WINDS,

    /** 四圈，十六局。 */
    FOUR_WINDS,
}
