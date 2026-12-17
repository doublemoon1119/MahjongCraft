package com.doublemoon1119.mahjongcraft.format.persistence.api.config.v0

import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import kotlinx.serialization.Serializable

/** [RonResolution] 的 persistence DTO。 */
@Serializable
enum class RonResolutionPersistenceDto {
    /** 僅最近的玩家榮和。 */
    NEAREST_WINNER,

    /** 所有符合資格的玩家榮和。 */
    ALL_WINNERS,

    /** 判定途中流局。 */
    ABORTIVE_DRAW,
}
