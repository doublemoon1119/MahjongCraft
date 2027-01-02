package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.figure

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.WorldCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.SceneEntityTranslucency
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelDeferral
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.world.entity.Entity

/** 把滑鼠模式中擋住牌桌的人畫成半透明。 */
object FadedEntityRendering {
    /**
     * 是否畫身上的火焰。火焰不能畫成半透明，擋住牌桌的人變淡時不畫。
     *
     * @param entity 要畫的實體。
     * @param onFire 原版是否要畫火焰。
     * @return 要畫時為 true。
     */
    @JvmStatic
    fun showsFire(entity: Entity, onFire: Boolean): Boolean = onFire && MouseModeHook.opacity(entity) >= 1f

    /**
     * 畫一個實體。不需要變淡時照原版立刻畫。
     *
     * @param entity 要畫的實體。
     * @param matrices 實體位置的座標轉換。
     * @param consumers 原版的繪製緩衝。
     * @param draw 以指定的座標轉換與繪製緩衝執行原版的繪製。
     */
    @JvmStatic
    fun render(entity: Entity, matrices: PoseStack, consumers: MultiBufferSource, draw: (PoseStack, MultiBufferSource) -> Unit) {
        val opacity = MouseModeHook.opacity(entity)
        if (opacity >= 1f) {
            draw(matrices, consumers)
        } else {
            WorldPanelDeferral.drawFigure(matrices, WorldCanvas(consumers)) { stack, canvas ->
                SceneEntityTranslucency.render(opacity) { draw(stack, canvas.consumers) }
            }
        }
    }
}
