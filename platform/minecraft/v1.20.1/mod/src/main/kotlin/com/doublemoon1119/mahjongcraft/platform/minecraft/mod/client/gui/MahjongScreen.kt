package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.InterfaceBackgroundImages
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.drawBackgroundImage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/**
 * 本 mod 畫面的共同基底，讓畫面以相同的寫法畫背景、畫元件與處理滾輪。
 *
 * - 原版畫面的背景、繪製與滾輪方法，在不同 Minecraft 版本有不同的簽章與分工。畫面改用這裡的方法，由這個類別轉接到這個
 *   版本的原版方法。
 * - 畫面在自己的 `render` 中依序呼叫：[renderScreenBackground]（需要背景時）、畫自己的內容、[renderWidgets]。
 *
 * @param title 畫面標題。
 */
abstract class MahjongScreen(title: Component) : InputScreen(title) {
    /**
     * 畫出畫面背景：資源包有提供底圖時在遊戲畫面上畫底圖，否則畫原版的背景。
     *
     * 還沒進入世界時後方沒有遊戲畫面，底圖畫在原版背景上，半透明的底圖才有東西可以透出來。
     *
     * @param context 繪製環境。
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param delta 這一幀的時間進度。
     */
    protected fun renderScreenBackground(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        val inWorld = minecraft?.level != null
        if (!inWorld) renderBackground(context.graphics)
        val replaced = context.drawBackgroundImage(InterfaceBackground.SCREEN, left = 0, top = 0, right = width, bottom = height)
        if (inWorld && !replaced) renderBackground(context.graphics)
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
        if (replaced) {
            context.fill(left, top, left + width, top + height, CONTENT_COLOR)
        } else {
            context.graphics.fillGradient(left, top, left + width, top + height, BACKGROUND_TOP_COLOR, BACKGROUND_BOTTOM_COLOR)
        }
    }

    /**
     * 在標題下方到底部按鈕上方之間，畫出清單內容區的底。
     *
     * - 這個版本的原版背景已經是整片深色，清單不另外墊底，這裡不畫任何東西。
     * - 資源包換掉畫面背景時，墊一層半透明深色底，讓底圖與其他版本一樣深，上面的文字與元件才看得清楚。
     * - 只用在以清單或表單為主的畫面。只有幾個按鈕的畫面，以及整個畫面就是一個視圖的畫面不畫。
     *
     * @param context 繪製環境。
     */
    protected fun renderContentBackground(context: GuiCanvas) {
        if (InterfaceBackgroundImages.select(InterfaceBackground.SCREEN) == null) return
        context.fill(0, ContentBackground.TOP, width, ContentBackground.bottom(height), CONTENT_COLOR)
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

    final override fun mouseScrolled(mouseX: Double, mouseY: Double, amount: Double): Boolean = mouseWheelScrolled(mouseX, mouseY, amount)

    /**
     * 滑鼠滾輪垂直捲動。預設交給畫面中的元件處理。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @param amount 捲動量，往上為正。
     * @return 已處理時為 true。
     */
    protected open fun mouseWheelScrolled(mouseX: Double, mouseY: Double, amount: Double): Boolean = super.mouseScrolled(mouseX, mouseY, amount)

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

    private companion object {
        /** 資源包換掉畫面背景時，清單內容區的半透明深色底，深淺與較新版本原版的清單底相同。 */
        const val CONTENT_COLOR: Int = 0x70000000

        /** 原版在遊戲中的背景漸層上緣的顏色。 */
        const val BACKGROUND_TOP_COLOR: Int = 0xC0101010.toInt()

        /** 原版在遊戲中的背景漸層下緣的顏色。 */
        const val BACKGROUND_BOTTOM_COLOR: Int = 0xD0101010.toInt()
    }
}
