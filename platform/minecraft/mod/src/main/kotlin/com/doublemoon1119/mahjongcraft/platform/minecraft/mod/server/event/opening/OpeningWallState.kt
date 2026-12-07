package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening

/** 一個開局的牌牆目前的狀態，供開發工具唯讀觀察。 */
enum class OpeningWallState {
    /** 牌牆項目還沒有結果。 */
    Pending,

    /** 實體牌牆已開始呈現。 */
    Started,

    /** 這個開局沒有實體牌牆，桌上的牌牆已清除。 */
    NoWall,

    /** 牌牆沒有呈現。 */
    Failed,
}
