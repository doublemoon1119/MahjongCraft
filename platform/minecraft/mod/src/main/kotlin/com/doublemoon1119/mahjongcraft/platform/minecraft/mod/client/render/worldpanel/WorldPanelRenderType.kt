package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel

import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.VertexFormat
import net.minecraft.client.renderer.RenderStateShard
import net.minecraft.client.renderer.RenderType

/**
 * 世界面板的半透明純色底色。
 *
 * 只做深度測試、不寫入深度：面板由 [WorldPanelDeferral] 等整個世界畫完才畫，後方的實體、半透明方塊與雲都已經畫好，
 * 能透過底色看到。前方的東西照常擋住面板。
 */
internal object WorldPanelRenderType {
    /** 面板底色的四邊形使用的繪製圖層。同一批四邊形依離鏡頭的距離重新排序。 */
    val layer: RenderType = create(name = "mahjongcraft_world_panel", sorted = true)

    /** 外觀與 [layer] 相同，但依送出的順序繪製。用於平放在桌上、好幾層半透明圖形疊在同一平面的面板。 */
    val orderedLayer: RenderType = create(name = "mahjongcraft_world_panel_ordered", sorted = false)

    /**
     * 建立繪製圖層。
     *
     * @param name 圖層名稱。
     * @param sorted 是否依離鏡頭的距離重新排序。
     * @return 繪製圖層。
     */
    private fun create(name: String, sorted: Boolean): RenderType = RenderType.create(
        name,
        DefaultVertexFormat.POSITION_COLOR,
        VertexFormat.Mode.QUADS,
        256,
        false,
        sorted,
        RenderType.CompositeState.builder()
            .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
            .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
            .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
            .setCullState(RenderStateShard.NO_CULL)
            .setWriteMaskState(RenderStateShard.COLOR_WRITE)
            .createCompositeState(false),
    )
}
