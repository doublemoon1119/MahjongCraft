package com.doublemoon1119.mahjongcraft.rules.riichi.format.protocol

import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPaoYaku
import kotlinx.serialization.Serializable

/** [RiichiPaoYaku] 的網路 DTO。 */
@Serializable
enum class RiichiPaoYakuDto {
    /** 大三元。 */
    Daisangen,

    /** 大四喜。 */
    Daisuushii,
}
