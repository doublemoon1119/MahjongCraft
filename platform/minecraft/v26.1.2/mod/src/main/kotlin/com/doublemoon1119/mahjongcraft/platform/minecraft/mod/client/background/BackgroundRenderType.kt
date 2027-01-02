package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.CanvasPipelines
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.textures.FilterMode
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.renderer.rendertype.RenderSetup
import net.minecraft.client.renderer.rendertype.RenderType
import java.util.concurrent.ConcurrentHashMap

/**
 * 底圖的繪製圖層，與純色背景的畫法一致，只多了貼圖。
 *
 * 不透明度寫進頂點，見 [setBackgroundAlpha]。這個版本同時接收貼圖與頂點顏色的著色器只丟掉完全透明的像素，淡入淡出的面板
 * 不會突然出現或消失。
 */
internal object BackgroundRenderType {
    /** 依貼圖與用途快取的繪製圖層。 */
    private val layers = ConcurrentHashMap<Key, RenderType>()

    /**
     * 取得畫底圖的繪製圖層。
     *
     * @param texture 底圖的資源識別碼。
     * @param alpha 不透明度，0 到 255。這個版本由頂點決定，不影響圖層。
     * @param writesDepth 是否寫入深度。介面與純色背景相同會寫入，世界中的面板不寫入，後方的東西才能透出來。
     * @return 繪製圖層。
     */
    @Suppress("UnusedParameter")
    fun get(texture: Identifier, alpha: Int, writesDepth: Boolean): RenderType = layers.computeIfAbsent(Key(texture, writesDepth), ::create)

    /**
     * 建立繪製圖層。
     *
     * @param key 貼圖與用途。
     * @return 繪製圖層。
     */
    private fun create(key: Key): RenderType = RenderType.create(
        "mahjongcraft_background",
        RenderSetup.builder(if (key.writesDepth) CanvasPipelines.BACKGROUND else CanvasPipelines.BACKGROUND_WITHOUT_DEPTH)
            .withTexture("Sampler0", key.texture) { RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST) }
            .sortOnUpload()
            .createRenderSetup(),
    )

    /**
     * 快取的依據。
     *
     * @property texture 底圖的資源識別碼。
     * @property writesDepth 是否寫入深度。
     */
    private data class Key(val texture: Identifier, val writesDepth: Boolean)
}

/**
 * 指定底圖頂點的不透明度。
 *
 * @param alpha 不透明度，0 到 255，與取得圖層時相同。
 * @return 同一個頂點接收者。
 */
internal fun VertexConsumer.setBackgroundAlpha(alpha: Int): VertexConsumer = setColor(255, 255, 255, alpha)
