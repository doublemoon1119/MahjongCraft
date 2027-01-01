package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.mojang.blaze3d.systems.RenderSystem
import org.joml.Matrix4f

/** 目前繪製使用的鏡頭矩陣。 */
internal object ViewMatrices {
    /** 投影矩陣的複本。 */
    fun projection(): Matrix4f = Matrix4f(RenderSystem.getProjectionMatrix())

    /** 模型檢視矩陣的複本。 */
    fun modelView(): Matrix4f = Matrix4f(RenderSystem.getModelViewMatrix())
}
