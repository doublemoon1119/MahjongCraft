package com.doublemoon1119.mahjongcraft.rules.sichuan.format.protocol

import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanVariant
import kotlinx.serialization.Serializable

/** [SichuanVariant] 的網路 DTO。 */
@Serializable
enum class SichuanVariantDto {
    /** 換三張。 */
    THREE_TILE_EXCHANGE,

    /** 棄三張。 */
    DISCARD_THREE,

    /** 不換三張。 */
    NO_EXCHANGE,
}
