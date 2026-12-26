package com.doublemoon1119.mahjongcraft.rules.hongkong.format.protocol

import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPointScale
import kotlinx.serialization.Serializable

/** [HongKongPointScale] 的網路 DTO。 */
@Serializable
enum class HongKongPointScaleDto {
    /** 半辣上。 */
    HALF_SPICY,

    /** 辣辣上。 */
    FULL_SPICY,
}
