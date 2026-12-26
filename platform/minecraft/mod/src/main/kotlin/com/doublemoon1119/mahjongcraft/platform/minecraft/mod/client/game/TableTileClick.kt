package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

/** 以左鍵點擊牌桌上的牌的結果。 */
internal enum class TableTileClick {
    /** 牌現在不能操作。 */
    IGNORED,

    /** 已選取、取消選取或打出。 */
    HANDLED,

    /** 可以自摸，要先按跳過才能打牌。 */
    WIN_FIRST,
}
