package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.VertexConsumer
import com.mojang.blaze3d.vertex.VertexFormat
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.client.renderer.RenderStateShard
import net.minecraft.client.renderer.RenderType
import java.util.concurrent.ConcurrentHashMap

/**
 * 底圖的繪製圖層，與純色背景的畫法一致，只多了貼圖。
 *
 * 不透明度以著色器顏色指定，不寫進頂點：原版同時接收貼圖與頂點顏色的著色器會丟掉不透明度低於 0.1 的像素，
 * 淡入淡出的面板會突然出現或消失。
 *
 * 呼叫端已經設定的著色器顏色會一起套用，畫完後還原。
 */
internal object BackgroundRenderType {
    /** 不透明度的最大值。 */
    private const val OPAQUE = 255

    /** 頂點緩衝的初始容量。 */
    private const val BUFFER_SIZE = 256

    /** 圖層開始時的著色器顏色，結束時還原。只在繪製執行緒使用，圖層不會重疊。 */
    private val outerColor = FloatArray(4)

    /** 依貼圖、不透明度與用途快取的繪製圖層。 */
    private val layers = ConcurrentHashMap<Key, RenderType>()

    /**
     * 取得畫底圖的繪製圖層。
     *
     * @param texture 底圖的資源識別碼。
     * @param alpha 不透明度，0 到 255。
     * @param writesDepth 是否寫入深度。介面與純色背景相同會寫入，世界中的面板不寫入，後方的東西才能透出來。
     * @return 繪製圖層。
     */
    fun get(texture: Identifier, alpha: Int, writesDepth: Boolean): RenderType = layers.computeIfAbsent(Key(texture, alpha, writesDepth), ::create)

    /**
     * 建立繪製圖層。
     *
     * @param key 貼圖、不透明度與用途。
     * @return 繪製圖層。
     */
    private fun create(key: Key): RenderType = RenderType.create(
        "mahjongcraft_background",
        DefaultVertexFormat.POSITION_TEX,
        VertexFormat.Mode.QUADS,
        BUFFER_SIZE,
        false,
        true,
        RenderType.CompositeState.builder()
            .setTextureState(
                RenderStateShard.EmptyTextureStateShard(
                    {
                        Minecraft.getInstance().textureManager.getTexture(key.texture).setFilter(false, false)
                        RenderSystem.setShaderTexture(0, key.texture)
                        RenderSystem.getShaderColor().copyInto(outerColor)
                        val (red, green, blue, alpha) = outerColor
                        RenderSystem.setShaderColor(red, green, blue, alpha * key.alpha / OPAQUE)
                    },
                    {
                        val (red, green, blue, alpha) = outerColor
                        RenderSystem.setShaderColor(red, green, blue, alpha)
                    },
                ),
            )
            .setShaderState(RenderStateShard.ShaderStateShard(GameRenderer::getPositionTexShader))
            .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
            .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
            .setCullState(RenderStateShard.NO_CULL)
            .setWriteMaskState(if (key.writesDepth) RenderStateShard.COLOR_DEPTH_WRITE else RenderStateShard.COLOR_WRITE)
            .createCompositeState(false),
    )

    /**
     * 快取的依據。
     *
     * @property texture 底圖的資源識別碼。
     * @property alpha 不透明度，0 到 255。
     * @property writesDepth 是否寫入深度。
     */
    private data class Key(val texture: Identifier, val alpha: Int, val writesDepth: Boolean)
}

/**
 * 指定底圖頂點的不透明度。這些版本由圖層決定，頂點不需要指定。
 *
 * @param alpha 不透明度，0 到 255，與取得圖層時相同。
 * @return 同一個頂點接收者。
 */
@Suppress("UnusedParameter")
internal fun VertexConsumer.setBackgroundAlpha(alpha: Int): VertexConsumer = this
