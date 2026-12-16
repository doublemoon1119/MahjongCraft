package com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence

import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPaoYaku
import kotlinx.serialization.Serializable

/** [RiichiPaoYaku] 的 persistence DTO。 */
@Serializable
enum class RiichiPaoYakuPersistenceDto {
    /** 大三元。 */
    DAISANGEN,

    /** 大四喜。 */
    DAISUUSHII,
}
