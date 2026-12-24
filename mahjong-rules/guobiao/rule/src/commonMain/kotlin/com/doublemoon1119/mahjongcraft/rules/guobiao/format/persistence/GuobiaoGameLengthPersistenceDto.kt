package com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence

import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoGameLength
import kotlinx.serialization.Serializable

/** [GuobiaoGameLength] 的 persistence DTO。 */
@Serializable
enum class GuobiaoGameLengthPersistenceDto {
    /** 一局。 */
    ONE_GAME,

    /** 一圈，四局。 */
    ONE_WIND,

    /** 兩圈，八局。 */
    TWO_WINDS,

    /** 四圈，十六局。 */
    FOUR_WINDS,
}
