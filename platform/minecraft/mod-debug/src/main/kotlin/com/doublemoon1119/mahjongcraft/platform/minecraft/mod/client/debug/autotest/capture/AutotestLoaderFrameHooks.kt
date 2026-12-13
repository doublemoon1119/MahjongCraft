package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import org.lwjgl.opengl.GL11

/**
 * 只有 Forge／NeoForge 才有的繪製途徑，由各自的 debug 入口接上，讓擷取的測試步驟能驗證：
 *
 * - 被 `ScreenEvent.Render.Pre` 取消的畫面不算畫過；
 * - 擷取點在載入器的繪製後事件之後（事件畫的標記會在擷取的像素中）；
 * - 被推到背景圖層的畫面不算畫在最上面。
 *
 * Fabric 沒有這些途徑，[supported] 維持 false。只在用戶端主執行緒存取。
 */
internal object AutotestLoaderFrameHooks {
    /** 載入器的 debug 入口已接上這些途徑。 */
    var supported: Boolean = false

    /** 把畫面推到最上層、保留原本的畫面當背景圖層；只有 [supported] 時有。 */
    var pushLayer: ((Screen) -> Unit)? = null

    /** 下一次要在 `ScreenEvent.Render.Pre` 取消繪製的畫面。 */
    private var cancelNext: Any? = null

    /** 繪製後事件要畫標記。 */
    var drawMarker: Boolean = false

    /** 標記的邊長（像素），畫在畫面左下角。 */
    const val MARKER_SIZE = 16

    /**
     * 讓 [screen] 下一次繪製在 `ScreenEvent.Render.Pre` 被取消。
     *
     * @param screen 畫面物件。
     */
    fun cancelNextDraw(screen: Any?) {
        cancelNext = screen
    }

    /**
     * `ScreenEvent.Render.Pre`：符合 [cancelNextDraw] 時消耗它並回傳 true。
     *
     * @param screen 要畫的畫面。
     * @return 要取消時為 true。
     */
    @JvmStatic
    fun shouldCancelScreenDraw(screen: Any): Boolean {
        if (cancelNext !== screen) return false
        cancelNext = null
        return true
    }

    /** 載入器的繪製後事件：[drawMarker] 時在主繪製目標左下角填一塊洋紅色。 */
    @JvmStatic
    fun onPostRenderEvent() {
        if (!drawMarker) return
        Minecraft.getInstance().mainRenderTarget.bindWrite(true)
        RenderSystem.enableScissor(0, 0, MARKER_SIZE, MARKER_SIZE)
        RenderSystem.clearColor(1f, 0f, 1f, 1f)
        RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX)
        RenderSystem.disableScissor()
    }
}
