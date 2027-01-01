package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin.accessor.MouseHandlerAccessor
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.Minecraft

/**
 * 以原版的滑鼠按鍵處理送出一次點擊。
 *
 * 自動測試期間真正的滑鼠按鍵被忽略；這裡送出的點擊經過與真正點擊相同的路徑，載入器的畫面點擊事件也會收到。
 */
object AutotestMouse {
    /** 正在送出點擊。 */
    @Volatile
    private var pressing = false

    /**
     * 是否正在送出點擊，送出期間原版的按鍵處理不忽略。
     *
     * @return 正在送出點擊時為 true。
     */
    @JvmStatic
    fun isPressing(): Boolean = pressing

    /**
     * 在畫面座標的指定位置按下並放開滑鼠按鍵。游標同時停在那裡，直到 [AutotestCursor.release]。只能在用戶端主執行緒呼叫。
     *
     * @param client 遊戲用戶端。
     * @param guiX 畫面座標的水平位置。
     * @param guiY 畫面座標的垂直位置。
     * @param button 要按的按鍵，預設為左鍵。
     */
    fun click(client: Minecraft, guiX: Int, guiY: Int, button: Int = InputConstants.MOUSE_BUTTON_LEFT) {
        val handler = moveTo(client, guiX, guiY)
        pressing = true
        try {
            handler.`mahjongcraft$onPress`(client.window.window, button, InputConstants.PRESS, 0)
            handler.`mahjongcraft$onPress`(client.window.window, button, InputConstants.RELEASE, 0)
        } finally {
            pressing = false
        }
    }

    /**
     * 把游標移到畫面左上角並放開，點擊之後的畫面不再顯示停留的說明。只能在用戶端主執行緒呼叫。
     *
     * @param client 遊戲用戶端。
     */
    fun moveAway(client: Minecraft) {
        moveTo(client, guiX = 0, guiY = 0)
        AutotestCursor.release()
    }

    /**
     * 移動游標，原版記錄的位置也一起改變。
     *
     * @param client 遊戲用戶端。
     * @param guiX 畫面座標的水平位置。
     * @param guiY 畫面座標的垂直位置。
     * @return 原版的滑鼠處理。
     */
    private fun moveTo(client: Minecraft, guiX: Int, guiY: Int): MouseHandlerAccessor {
        AutotestCursor.placeAt(client, guiX, guiY)
        val handler = client.mouseHandler as MouseHandlerAccessor
        handler.`mahjongcraft$setXpos`(checkNotNull(AutotestCursor.x()))
        handler.`mahjongcraft$setYpos`(checkNotNull(AutotestCursor.y()))
        return handler
    }
}
