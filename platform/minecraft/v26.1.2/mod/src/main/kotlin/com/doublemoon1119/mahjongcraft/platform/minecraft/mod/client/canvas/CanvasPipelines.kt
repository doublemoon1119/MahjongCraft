package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.mojang.blaze3d.pipeline.BlendFunction
import com.mojang.blaze3d.pipeline.ColorTargetState
import com.mojang.blaze3d.pipeline.DepthStencilState
import com.mojang.blaze3d.pipeline.RenderPipeline
import com.mojang.blaze3d.platform.CompareOp
import com.mojang.blaze3d.shaders.UniformType
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.VertexFormat

/** 原版沒有直接提供的繪製設定，全部使用原版的著色器。 */
internal object CanvasPipelines {
    /** 平面介面中的貼圖，正反兩面都畫，不看深度。 */
    val FLAT_IMAGE: RenderPipeline = image("flat_image").build()

    /** 世界中不受光照影響的貼圖，丟掉幾乎透明的像素，寫入深度。 */
    val UNLIT_IMAGE: RenderPipeline = base("unlit_image")
        .withVertexShader("core/rendertype_text_see_through")
        .withFragmentShader("core/rendertype_text_see_through")
        .withSampler("Sampler0")
        .withVertexFormat(DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP, VertexFormat.Mode.QUADS)
        .withDepthStencilState(depth(writes = true))
        .withCull(false)
        .build()

    /** 平放在桌上的底圖與底色，明暗與世界中的文字相同，只畫正面，不寫入深度。 */
    val TABLE_PANEL: RenderPipeline = base("table_panel")
        .withUniform("Fog", UniformType.UNIFORM_BUFFER)
        .withVertexShader("core/rendertype_text")
        .withFragmentShader("core/rendertype_text")
        .withSampler("Sampler0")
        .withSampler("Sampler2")
        .withVertexFormat(DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP, VertexFormat.Mode.QUADS)
        .withDepthStencilState(depth(writes = false))
        .build()

    /** 平放在桌上很淡的底色，只畫正面，不寫入深度。 */
    val TABLE_PANEL_FAINT: RenderPipeline = color("table_panel_faint").withDepthStencilState(depth(writes = false)).build()

    /** 世界中直立面板的底色，正反兩面都畫，不寫入深度。 */
    val WORLD_PANEL: RenderPipeline = color("world_panel").withDepthStencilState(depth(writes = false)).withCull(false).build()

    /** 不被任何東西擋住的單色圖形，正反兩面都畫。 */
    val OVERLAY: RenderPipeline = color("overlay").withCull(false).build()

    /** 底圖，正反兩面都畫，寫入深度。 */
    val BACKGROUND: RenderPipeline = image("background").withDepthStencilState(depth(writes = true)).build()

    /** 底圖，正反兩面都畫，不寫入深度。 */
    val BACKGROUND_WITHOUT_DEPTH: RenderPipeline = image("background_without_depth").withDepthStencilState(depth(writes = false)).build()

    /**
     * 有貼圖與頂點顏色的圖片，只丟掉完全透明的像素，正反兩面都畫。
     *
     * @param name 設定的名稱。
     * @return 可以繼續調整的設定。
     */
    private fun image(name: String): RenderPipeline.Builder = base(name)
        .withVertexShader("core/position_tex_color")
        .withFragmentShader("core/position_tex_color")
        .withSampler("Sampler0")
        .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS)
        .withCull(false)

    /**
     * 只有頂點顏色的圖形。
     *
     * @param name 設定的名稱。
     * @return 可以繼續調整的設定。
     */
    private fun color(name: String): RenderPipeline.Builder = base(name)
        .withVertexShader("core/position_color")
        .withFragmentShader("core/position_color")
        .withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS)

    /**
     * 每種設定共用的部分：座標轉換與半透明混色。
     *
     * @param name 設定的名稱。
     * @return 可以繼續調整的設定。
     */
    private fun base(name: String): RenderPipeline.Builder = RenderPipeline.builder()
        .withLocation(Identifier.fromNamespaceAndPath(MinecraftModMetadata.MOD_ID, "pipeline/$name"))
        .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
        .withUniform("Projection", UniformType.UNIFORM_BUFFER)
        .withColorTargetState(ColorTargetState(BlendFunction.TRANSLUCENT))

    /**
     * 被較近的東西擋住的深度設定。
     *
     * @param writes 是否寫入深度。
     * @return 深度設定。
     */
    private fun depth(writes: Boolean): DepthStencilState = DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, writes)
}
