package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.VertexFormat
import net.minecraft.client.renderer.RenderStateShard
import net.minecraft.client.renderer.RenderType
import java.util.concurrent.ConcurrentHashMap

/**
 * 世界中不受光照影響的半透明圖片，例如結算面板的牌面與和牌演出的標題。
 *
 * - 使用原版 position-color-texture-lightmap 著色器，與光影模組相容。這個著色器不讀取法線，圖片以全亮的頂點資料保持原色。
 * - 測試並寫入深度，稍後繪製的雲層不會穿透圖片。
 */
internal object UnlitImageRenderType {
    /** 依貼圖快取的繪製圖層。 */
    private val layers = ConcurrentHashMap<Identifier, RenderType>()

    /**
     * 取得指定貼圖的繪製圖層。同一張貼圖只建立一次。
     *
     * @param texture 貼圖識別碼。
     * @return 對應貼圖的繪製圖層。
     */
    fun get(texture: Identifier): RenderType = layers.computeIfAbsent(texture, ::create)

    /**
     * 建立單一貼圖的繪製圖層。
     *
     * @param texture 此層使用的貼圖。
     * @return 使用此貼圖的繪製圖層。
     */
    private fun create(texture: Identifier): RenderType = RenderType.create(
        "mahjongcraft_unlit_image",
        DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP,
        VertexFormat.Mode.QUADS,
        BUFFER_SIZE,
        false,
        true,
        RenderType.CompositeState.builder()
            .setTextureState(RenderStateShard.TextureStateShard(texture, false, false))
            .setShaderState(RenderStateShard.POSITION_COLOR_TEX_LIGHTMAP_SHADER)
            .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
            .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
            .setCullState(RenderStateShard.NO_CULL)
            .setLightmapState(RenderStateShard.NO_LIGHTMAP)
            .setWriteMaskState(RenderStateShard.COLOR_DEPTH_WRITE)
            .createCompositeState(false),
    )

    /** 頂點緩衝的初始容量。 */
    private const val BUFFER_SIZE = 256
}
