package com.doublemoon1119.mahjongcraft.flow.persistence.format.api.extension

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import kotlinx.serialization.Serializable

/** [Tile.Suit] 的 persistence DTO。 */
@Serializable
enum class SuitPersistenceDto {
    /** 萬子。 */
    CHARACTER,

    /** 筒子。 */
    DOT,

    /** 索子。 */
    BAMBOO,
}
