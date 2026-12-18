package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config

/** 自摸時多付的方式。 */
enum class SichuanSelfDrawBonus {
    /** 每位付款者多付一份底分。 */
    ADD_BASE,

    /** 多算一番，仍受封頂限制。 */
    ADD_FAN,
}
