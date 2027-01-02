package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.figure

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.FadedSubmitCollector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.WorldCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.SceneEntityTranslucency
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelDeferral
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.world.entity.Entity

/** 把滑鼠模式中擋住牌桌的人畫成半透明。 */
object FadedEntityRendering {
    /**
     * 原版取出這一幀要畫的實體之後，記下不透明度。火焰不能畫成半透明，擋住牌桌的人變淡時不畫。
     *
     * @param entity 要畫的實體。
     * @param state 原版取出的資料。
     */
    @JvmStatic
    fun prepare(entity: Entity, state: EntityRenderState) {
        val opacity = MouseModeHook.opacity(entity)
        (state as FadedRenderState).mahjongcraftSetOpacity(opacity)
        if (opacity < 1f) state.displayFireAnimation = false
    }

    /**
     * 畫一個實體。不需要變淡時照原版立刻送出。
     *
     * @param state 要畫的實體。
     * @param matrices 實體位置的座標轉換。
     * @param collector 原版的收集器。
     * @param draw 以指定的座標轉換與收集器執行原版的繪製。
     */
    @JvmStatic
    fun submit(state: EntityRenderState, matrices: PoseStack, collector: SubmitNodeCollector, draw: (PoseStack, SubmitNodeCollector) -> Unit) {
        val opacity = (state as FadedRenderState).mahjongcraftOpacity()
        if (opacity >= 1f) {
            draw(matrices, collector)
        } else {
            WorldPanelDeferral.drawFigure(matrices, WorldCanvas(collector)) { stack, canvas ->
                SceneEntityTranslucency.render(opacity) { canvas.vanilla { draw(stack, FadedSubmitCollector(it, opacity)) } }
            }
        }
    }
}
