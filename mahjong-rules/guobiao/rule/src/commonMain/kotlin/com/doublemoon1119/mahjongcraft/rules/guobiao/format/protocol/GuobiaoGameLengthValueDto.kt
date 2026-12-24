package com.doublemoon1119.mahjongcraft.rules.guobiao.format.protocol

import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoGameLength
import kotlinx.serialization.Serializable

/** [GuobiaoGameLength] 各選項的網路 DTO。 */
@Serializable
enum class GuobiaoGameLengthValueDto {
    /** 一局。 */
    ONE_GAME,

    /** 一圈，四局。 */
    ONE_WIND,

    /** 兩圈，八局。 */
    TWO_WINDS,

    /** 四圈，十六局。 */
    FOUR_WINDS,
}
