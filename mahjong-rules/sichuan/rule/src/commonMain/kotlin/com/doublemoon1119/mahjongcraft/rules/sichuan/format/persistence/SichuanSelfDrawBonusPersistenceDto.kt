package com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence

import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSelfDrawBonus
import kotlinx.serialization.Serializable

/** [SichuanSelfDrawBonus] 的persistence DTO。 */
@Serializable
enum class SichuanSelfDrawBonusPersistenceDto {
    /** 每位付款者多付一份底分。 */
    ADD_BASE,

    /** 多算一番。 */
    ADD_FAN,
}
