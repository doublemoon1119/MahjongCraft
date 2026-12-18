package com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence

import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanVariant
import kotlinx.serialization.Serializable

/** [SichuanVariant] 的persistence DTO。 */
@Serializable
enum class SichuanVariantPersistenceDto {
    /** 換三張。 */
    THREE_TILE_EXCHANGE,

    /** 棄三張。 */
    DISCARD_THREE,

    /** 不換三張。 */
    NO_EXCHANGE,
}
