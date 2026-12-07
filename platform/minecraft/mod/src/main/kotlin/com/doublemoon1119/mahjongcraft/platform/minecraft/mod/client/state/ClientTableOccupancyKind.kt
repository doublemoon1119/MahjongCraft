package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state

/** 一張麻將桌目前被什麼佔用，由觀察者視圖的內容推出。 */
enum class ClientTableOccupancyKind {
    /** 房間與對局都不存在。 */
    VACANT,

    /** 等待階段的房間。 */
    ROOM,

    /** 進行中的對局。 */
    GAME,
}
