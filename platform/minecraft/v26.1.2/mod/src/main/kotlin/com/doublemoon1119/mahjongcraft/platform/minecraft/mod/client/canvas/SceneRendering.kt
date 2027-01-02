package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.mojang.blaze3d.ProjectionType
import com.mojang.blaze3d.buffers.GpuBuffer
import com.mojang.blaze3d.buffers.GpuBufferSlice
import com.mojang.blaze3d.buffers.Std140Builder
import com.mojang.blaze3d.platform.Lighting
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.rendertype.RenderType
import org.joml.Matrix4f
import org.joml.Vector3f
import org.lwjgl.system.MemoryStack

/** 把立體場景畫進 [SceneTarget]。 */
internal object SceneRendering {
    /** 方向光左右偏開的分量。 */
    private const val SIDE_LIGHT = 0.2f

    /** 方向光從上方照來的分量。 */
    private const val UP_LIGHT = 0.6f

    /** 方向光從鏡頭照向場景的分量。 */
    private const val FRONT_LIGHT = 1f

    /** 場景專用的繪製緩衝，不與遊戲的混在一起。 */
    private val canvas by lazy(LazyThreadSafetyMode.NONE) { BatchedWorldCanvas.separate(RenderType.SMALL_BUFFER_SIZE) }

    /** 從鏡頭前上方照來的光。內容固定，只建立一次。 */
    private val cameraLight: GpuBufferSlice by lazy(LazyThreadSafetyMode.NONE) {
        MemoryStack.stackPush().use { stack ->
            val content = Std140Builder.onStack(stack, Lighting.UBO_SIZE)
                .putVec3(Vector3f(-SIDE_LIGHT, UP_LIGHT, FRONT_LIGHT).normalize())
                .putVec3(Vector3f(SIDE_LIGHT, UP_LIGHT, FRONT_LIGHT).normalize())
                .get()
            RenderSystem.getDevice().createBuffer({ "MahjongCraft scene light" }, GpuBuffer.USAGE_UNIFORM, content).slice()
        }
    }

    /**
     * 立即把場景畫進圖片，結束後還原遊戲的繪製狀態。
     *
     * @param target 要畫上的圖片。
     * @param projection 投影矩陣。
     * @param type 投影的種類，決定半透明內容的排序方式。
     * @param light 場景的光。
     * @param draw 畫出場景。
     */
    fun draw(target: SceneTarget, projection: Matrix4f, type: ProjectionType, light: SceneLight, draw: (BatchedWorldCanvas) -> Unit) {
        val previousColor = RenderSystem.outputColorTextureOverride
        val previousDepth = RenderSystem.outputDepthTextureOverride
        val previousProjection = RenderSystem.getProjectionMatrixBuffer()
        val previousType = RenderSystem.getProjectionType()
        val previousLight = RenderSystem.getShaderLights()
        val modelView = RenderSystem.getModelViewStack()
        modelView.pushMatrix()
        try {
            modelView.identity()
            RenderSystem.outputColorTextureOverride = target.colorView
            RenderSystem.outputDepthTextureOverride = target.depthView
            RenderSystem.setProjectionMatrix(target.projection.getBuffer(projection), type)
            when (light) {
                SceneLight.CAMERA -> RenderSystem.setShaderLights(cameraLight)
                SceneLight.FLAT_ITEMS -> Minecraft.getInstance().gameRenderer.lighting.setupFor(Lighting.Entry.ITEMS_FLAT)
                SceneLight.BLOCK_ITEMS -> Minecraft.getInstance().gameRenderer.lighting.setupFor(Lighting.Entry.ITEMS_3D)
                SceneLight.INVENTORY -> Minecraft.getInstance().gameRenderer.lighting.setupFor(Lighting.Entry.ENTITY_IN_UI)
            }
            try {
                draw(canvas)
            } finally {
                canvas.flush()
            }
        } finally {
            modelView.popMatrix()
            RenderSystem.outputColorTextureOverride = previousColor
            RenderSystem.outputDepthTextureOverride = previousDepth
            if (previousProjection != null) RenderSystem.setProjectionMatrix(previousProjection, previousType)
            if (previousLight != null) RenderSystem.setShaderLights(previousLight)
        }
    }
}

/** 畫面中場景的光。 */
internal enum class SceneLight {
    /** 從鏡頭前上方照來。 */
    CAMERA,

    /** 與原版畫平面物品圖示相同，從正面照來。 */
    FLAT_ITEMS,

    /** 與原版畫立體物品圖示相同。 */
    BLOCK_ITEMS,

    /** 與原版物品欄畫人物相同。 */
    INVENTORY,
}
