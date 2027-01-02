package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.drawBackgroundImage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation

/**
 * 本 mod 畫面的共同基底，讓畫面以相同的寫法畫背景、畫元件與處理滾輪。
 *
 * - 原版畫面的背景、繪製與滾輪方法，在不同 Minecraft 版本有不同的簽章與分工。畫面改用這裡的方法，由這個類別轉接到這個
 *   版本的原版方法。
 * - 畫面在自己的 `render` 中依序呼叫：[renderScreenBackground]（需要背景時）、畫自己的內容、[renderWidgets]。
 * - 這個版本的原版 `render` 會先畫背景，而背景的模糊效果每幀只能畫一次。因此原版自動畫背景的呼叫在這裡不做任何事，背景
 *   只由 [renderScreenBackground] 畫出。
 *
 * @param title 畫面標題。
 */
abstract class MahjongScreen(title: Component) : InputScreen(title) {
    /**
     * 畫出原版的畫面背景：模糊後的遊戲畫面，再加上 [renderMenuBackground]。
     *
     * @param context 繪製環境。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param delta 這一幀的時間進度。
     */
    protected fun renderScreenBackground(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        super.renderBackground(context.graphics, mouseX, mouseY, delta)
    }

    /**
     * 畫出疊在模糊畫面上的背景：資源包有提供底圖時畫底圖，否則畫原版的半透明底。
     *
     * @param context 繪製環境。
     */
    final override fun renderMenuBackground(context: GuiGraphics) {
        if (!GuiCanvas(context).drawBackgroundImage(InterfaceBackground.SCREEN, left = 0, top = 0, right = width, bottom = height)) super.renderMenuBackground(context)
    }

    /**
     * 在一塊範圍內畫出清單畫面的底，與依序呼叫 [renderScreenBackground]、[renderContentBackground] 相同，但不包含後方的遊戲畫面
     * 與分隔線，例如主題預覽。
     *
     * @param context 繪製環境。
     * @param left 左界。
     * @param top 上界。
     * @param width 寬度。
     * @param height 高度。
     */
    protected fun renderScreenBackgroundIn(context: GuiCanvas, left: Int, top: Int, width: Int, height: Int) {
        val replaced = context.drawBackgroundImage(InterfaceBackground.SCREEN, left = left, top = top, right = left + width, bottom = top + height)
        if (!replaced) super.renderMenuBackground(context.graphics, left, top, width, height)
        RenderSystem.enableBlend()
        renderListBackground(context, left, top, width, height)
        RenderSystem.disableBlend()
    }

    /**
     * 在標題下方到底部按鈕上方之間，畫出清單內容區的底。
     *
     * - 這個版本的原版在模糊背景上替清單墊一層半透明深色底，並在上下畫分隔線。這裡畫出同樣的底，讓文字在明亮的背景上仍然清楚。
     * - 只用在以清單或表單為主的畫面。只有幾個按鈕的畫面，以及整個畫面就是一個視圖的畫面不畫。
     *
     * @param context 繪製環境。
     */
    protected fun renderContentBackground(context: GuiCanvas) {
        val top = ContentBackground.TOP
        val bottom = ContentBackground.bottom(height)
        val inWorld = minecraft?.level != null
        RenderSystem.enableBlend()
        renderListBackground(context, left = 0, top = top, width = width, height = bottom - top)
        context.graphics.blit(if (inWorld) INWORLD_HEADER_SEPARATOR else HEADER_SEPARATOR, 0, top - SEPARATOR_HEIGHT, 0f, 0f, width, SEPARATOR_HEIGHT, TILE_SIZE, SEPARATOR_HEIGHT)
        context.graphics.blit(if (inWorld) INWORLD_FOOTER_SEPARATOR else FOOTER_SEPARATOR, 0, bottom, 0f, 0f, width, SEPARATOR_HEIGHT, TILE_SIZE, SEPARATOR_HEIGHT)
        RenderSystem.disableBlend()
    }

    /**
     * 畫出原版清單的半透明深色底。
     *
     * @param context 繪製環境。
     * @param left 左界。
     * @param top 上界。
     * @param width 寬度。
     * @param height 高度。
     */
    private fun renderListBackground(context: GuiCanvas, left: Int, top: Int, width: Int, height: Int) {
        val texture = if (minecraft?.level != null) INWORLD_LIST_BACKGROUND else LIST_BACKGROUND
        context.graphics.blit(texture, left, top, (left + width).toFloat(), (top + height).toFloat(), width, height, TILE_SIZE, TILE_SIZE)
    }

    /**
     * 畫出加入這個畫面的按鈕等元件，不畫背景。
     *
     * @param context 繪製環境。
     * @param mouseX 交給元件的滑鼠水平位置。
     * @param mouseY 交給元件的滑鼠垂直位置。
     * @param delta 這一幀的時間進度。
     */
    protected fun renderWidgets(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        super.render(context, mouseX, mouseY, delta)
    }

    final override fun renderBackground(context: GuiGraphics, mouseX: Int, mouseY: Int, delta: Float) = Unit

    final override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean = mouseWheelScrolled(mouseX, mouseY, scrollY)

    /**
     * 滑鼠滾輪垂直捲動。預設交給畫面中的元件處理，水平捲動量為 0。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param amount 捲動量，往上為正。
     * @return 已處理時為 true。
     */
    protected open fun mouseWheelScrolled(mouseX: Double, mouseY: Double, amount: Double): Boolean = super.mouseScrolled(mouseX, mouseY, 0.0, amount)

    private companion object {
        /** 原版主選單中清單的底圖。 */
        val LIST_BACKGROUND: ResourceLocation = ResourceLocation.withDefaultNamespace("textures/gui/menu_list_background.png")

        /** 原版遊戲中清單的底圖。 */
        val INWORLD_LIST_BACKGROUND: ResourceLocation = ResourceLocation.withDefaultNamespace("textures/gui/inworld_menu_list_background.png")

        /** 底圖重複鋪排的單位大小。 */
        const val TILE_SIZE: Int = 32

        /** 分隔線的高度。 */
        const val SEPARATOR_HEIGHT: Int = 2
    }

    /**
     * 視窗大小改變時重建畫面。重建前先以 [endPointerDrags] 結束依舊版面開始的拖曳，下一次按下滑鼠才開始新的拖曳。
     *
     * @param client 遊戲用戶端。
     * @param width 新的畫面寬度。
     * @param height 新的畫面高度。
     */
    override fun resize(client: Minecraft, width: Int, height: Int) {
        endPointerDrags()
        aroundResize { super.resize(client, width, height) }
    }

    /**
     * 執行視窗大小改變時的重建。要在重建前後保留狀態的畫面覆寫這個方法。
     *
     * @param rebuild 依新的尺寸重建畫面，必須呼叫一次。
     */
    protected open fun aroundResize(rebuild: () -> Unit) = rebuild()

    /** 結束進行中的拖曳，例如捲軸或場景的拖曳。預設沒有拖曳可結束，有拖曳狀態的畫面覆寫這個方法。 */
    protected open fun endPointerDrags() = Unit
}
