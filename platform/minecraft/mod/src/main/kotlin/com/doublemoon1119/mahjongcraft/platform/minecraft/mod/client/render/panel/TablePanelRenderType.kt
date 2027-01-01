package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.VertexFormat
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.client.renderer.RenderStateShard
import net.minecraft.client.renderer.RenderType
import java.util.concurrent.ConcurrentHashMap

/**
 * 平放在桌上的面板，底色與底圖使用的繪製圖層。
 *
 * - 著色器與世界中的文字相同。光影模組依著色器決定明暗，底色與文字才會有一致的亮度，文字不會和底色混在一起。
 * - 文字的著色器會丟掉不透明度低於 0.1 的像素。這麼淡的純色圖形改用 [faintColor]，淡入淡出時才不會突然出現或消失。
 *   底圖中這麼淡的像素不會畫出來。
 * - 依送出的順序繪製，好幾層半透明圖形可以疊在同一平面。
 * - 只做深度測試、不寫入深度，同一平面的圖形不會互相擋住。
 * - 只畫朝上的一面，頂點要依文字的順序送出：左上、左下、右下、右上。
 */
internal object TablePanelRenderType {
    /** 純色底色使用的全白貼圖。 */
    private val WHITE = resourceId("minecraft", "textures/misc/white.png")

    /** 頂點緩衝的初始容量。 */
    private const val BUFFER_SIZE = 256

    /** 依貼圖快取的繪製圖層。 */
    private val layers = ConcurrentHashMap<Identifier, RenderType>()

    /** 純色底色的繪製圖層，顏色由頂點決定。 */
    val color: RenderType = image(WHITE)

    /** 不透明度低於 0.1 的純色底色使用的繪製圖層，頂點只有位置與顏色。光影下的亮度與 [color] 略有不同，只適合這麼淡的顏色。 */
    val faintColor: RenderType = RenderType.create(
        "mahjongcraft_table_panel_faint",
        DefaultVertexFormat.POSITION_COLOR,
        VertexFormat.Mode.QUADS,
        BUFFER_SIZE,
        false,
        false,
        RenderType.CompositeState.builder()
            .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
            .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
            .setWriteMaskState(RenderStateShard.COLOR_WRITE)
            .createCompositeState(false),
    )

    /**
     * 取得畫底圖的繪製圖層。
     *
     * @param texture 底圖的資源識別碼。
     * @return 繪製圖層。
     */
    fun image(texture: Identifier): RenderType = layers.computeIfAbsent(texture, ::create)

    /**
     * 建立繪製圖層。
     *
     * @param texture 使用的貼圖。
     * @return 繪製圖層。
     */
    private fun create(texture: Identifier): RenderType = RenderType.create(
        "mahjongcraft_table_panel",
        DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP,
        VertexFormat.Mode.QUADS,
        BUFFER_SIZE,
        false,
        false,
        RenderType.CompositeState.builder()
            .setShaderState(RenderStateShard.ShaderStateShard(GameRenderer::getRendertypeTextShader))
            .setTextureState(RenderStateShard.TextureStateShard(texture, false, false))
            .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
            .setLightmapState(RenderStateShard.LightmapStateShard(true))
            .setWriteMaskState(RenderStateShard.COLOR_WRITE)
            .createCompositeState(false),
    )
}
