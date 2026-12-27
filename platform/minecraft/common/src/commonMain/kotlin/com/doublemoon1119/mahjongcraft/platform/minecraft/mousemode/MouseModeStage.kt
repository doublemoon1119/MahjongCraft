package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

/** 滑鼠模式的鏡頭正在看什麼。 */
enum class MouseModeStage {
    /** 整張牌桌。 */
    TABLE,

    /** 胡大牌的演出。 */
    SHOWCASE,

    /** 結算面板。面板固定在畫面上，鏡頭看著牌桌。 */
    SETTLEMENT,
}
