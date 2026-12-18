package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import net.minecraft.client.Minecraft

/**
 * 自動測試期間畫面讀到的游標位置。真正的滑鼠移動在自動測試期間被忽略，測試以這裡指定的位置代替。
 *
 * 沒有指定時，畫面讀到原版記錄的位置。
 */
object AutotestCursor {
    /** 指定的游標水平位置，以視窗像素計。沒有指定時為 null。 */
    @Volatile
    private var windowX: Double? = null

    /** 指定的游標垂直位置，以視窗像素計。沒有指定時為 null。 */
    @Volatile
    private var windowY: Double? = null

    /**
     * 指定的游標水平位置。
     *
     * @return 以視窗像素計的位置。沒有指定時為 null。
     */
    @JvmStatic
    fun x(): Double? = windowX

    /**
     * 指定的游標垂直位置。
     *
     * @return 以視窗像素計的位置。沒有指定時為 null。
     */
    @JvmStatic
    fun y(): Double? = windowY

    /**
     * 把游標放在畫面座標的指定位置，之後的畫面都以這個位置繪製，直到 [release]。
     *
     * @param client 遊戲用戶端。
     * @param guiX 畫面座標的水平位置。
     * @param guiY 畫面座標的垂直位置。
     */
    fun placeAt(client: Minecraft, guiX: Int, guiY: Int) {
        val window = client.window
        windowX = guiX * window.screenWidth.toDouble() / window.guiScaledWidth
        windowY = guiY * window.screenHeight.toDouble() / window.guiScaledHeight
    }

    /** 不再指定游標位置。 */
    fun release() {
        windowX = null
        windowY = null
    }
}
