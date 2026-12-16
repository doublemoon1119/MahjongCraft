package com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence

import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import kotlinx.serialization.Serializable

/** [RiichiGameLength] 的 persistence DTO。 */
@Serializable
enum class RiichiGameLengthPersistenceDto {
    /** 一局。 */
    ONE_GAME,

    /** 東風戰。 */
    EAST,

    /** 東南戰。 */
    TWO_WINDS,
}
