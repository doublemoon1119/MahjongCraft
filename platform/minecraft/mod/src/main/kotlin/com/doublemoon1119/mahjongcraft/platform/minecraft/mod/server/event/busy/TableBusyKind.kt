package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy

/** 牌桌忙碌的種類。 */
enum class TableBusyKind {
    /** 整桌都要等它結束，玩家與自動操作都暫停。 */
    WHOLE_TABLE,

    /**
     * 中途和牌的演出。仍在本局中的玩家照常行動，只有換局要等它結束。
     */
    CONTINUING_WIN,
}
