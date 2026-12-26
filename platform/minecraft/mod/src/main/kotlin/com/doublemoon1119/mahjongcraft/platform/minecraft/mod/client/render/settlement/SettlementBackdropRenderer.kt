package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.ScreenPanelFraming
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelDeferral
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer

/**
 * 滑鼠模式中，在結算面板後面把整個牌桌調暗。
 *
 * 暗幕不屬於任何一面結算面板，換成下一面時維持不變，不會先變亮又變暗。
 */
internal object SettlementBackdropRenderer {
    /** 暗幕的不透明度。看得出牌桌，但不會搶走面板的注意。 */
    private const val MAXIMUM_ALPHA: Float = 0.45f

    /** 暗幕比畫面大多少，畫面晃動時也不露出邊緣。 */
    private const val MARGIN: Double = 1.25

    /** 比桌子中心再遠一點，讓桌子上方的結算面板一定畫在暗幕前面。 */
    private const val BEHIND_PANELS: Double = 1.0

    /**
     * 登記每一幀的繪製。要在 [WorldPanelDeferral] 之後登記，才會排進同一幀。
     *
     * @param events 登記用戶端事件用的事件來源。
     */
    fun register(events: ClientEvents) {
        events.onWorldRenderStart(::submit)
    }

    /** 需要調暗時排進這一幀的面板。 */
    private fun submit() {
        val backdrop = MouseModeHook.settlementBackdrop() ?: return
        val halfHeight = (ScreenPanelFraming.screenHeight(backdrop.view.shot) / 2 * MARGIN).toFloat()
        val halfWidth = (halfHeight * backdrop.view.aspect).toFloat()
        WorldPanelDeferral.drawBeforeCamera(backdrop.distance + BEHIND_PANELS) { matrices, consumers ->
            WorldPanelRenderer.drawBackground(
                left = -halfWidth,
                top = -halfHeight,
                right = halfWidth,
                bottom = halfHeight,
                color = WorldPanelRenderer.withAlpha(0x000000, backdrop.opacity * MAXIMUM_ALPHA),
                z = -ScreenPanelFraming.DEPTH.toFloat(),
                matrices = matrices,
                consumers = consumers,
            )
        }
    }
}
