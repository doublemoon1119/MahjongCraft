package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Minecraft
import org.joml.Matrix4f

/** 目前繪製世界使用的鏡頭矩陣。 */
internal object ViewMatrices {
    /** 投影矩陣的複本，不包含走路與受傷的晃動。 */
    fun projection(): Matrix4f = Matrix4f(Minecraft.getInstance().gameRenderer.gameRenderState.levelRenderState.cameraRenderState.projectionMatrix)

    /** 模型檢視矩陣的複本。 */
    fun modelView(): Matrix4f = Matrix4f(RenderSystem.getModelViewStack())
}
