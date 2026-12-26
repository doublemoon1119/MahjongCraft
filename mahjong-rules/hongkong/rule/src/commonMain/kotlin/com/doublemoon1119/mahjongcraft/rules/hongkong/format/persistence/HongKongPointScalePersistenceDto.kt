package com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence

import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPointScale
import kotlinx.serialization.Serializable

/** [HongKongPointScale] 的 persistence DTO。 */
@Serializable
enum class HongKongPointScalePersistenceDto {
    /** 半辣上。 */
    HALF_SPICY,

    /** 辣辣上。 */
    FULL_SPICY,
}
