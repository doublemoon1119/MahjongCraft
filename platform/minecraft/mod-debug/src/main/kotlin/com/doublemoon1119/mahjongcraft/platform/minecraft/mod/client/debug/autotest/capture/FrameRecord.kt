package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

/**
 * 一輪 `Minecraft.runTick` 實際畫了什麼，由版本轉接的 mixin 在各個繪製點寫入，只在用戶端主執行緒存取。每一輪開頭清掉。
 */
internal class FrameRecord {
    /** 這一輪呼叫了 `GameRenderer.render` 且已返回（render 返回回執）。 */
    var rendered: Boolean = false

    /** 這一輪畫世界時用的鏡頭；沒有畫世界時為 null。 */
    var world: WorldDraw? = null

    /** 這一輪的世界已畫完（`LevelRenderer.renderLevel` 已返回）。 */
    var worldComplete: Boolean = false

    /** 這一輪畫了載入覆蓋層。 */
    var overlay: Boolean = false

    /** 這一輪實際畫的畫面，依畫的順序；最後一個是畫在最上面的。 */
    val screens: MutableList<ScreenDraw> = mutableListOf()

    /** 清掉，開始新的一輪。 */
    fun reset() {
        rendered = false
        world = null
        worldComplete = false
        overlay = false
        screens.clear()
    }
}
