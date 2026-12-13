package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

/** 自動測試在一幀中途插入動作的位置，用來驗證擷取的判斷看的是實際畫了什麼。 */
internal enum class FrameHookPoint {
    /** `Minecraft.runTick` 開頭。 */
    FRAME_START,

    /** 世界畫完（`LevelRenderer.renderLevel` 返回）之後。 */
    AFTER_WORLD_DRAW,

    /** `GameRenderer.render` 返回之後、判斷與擷取之前。 */
    AFTER_RENDER,
}
