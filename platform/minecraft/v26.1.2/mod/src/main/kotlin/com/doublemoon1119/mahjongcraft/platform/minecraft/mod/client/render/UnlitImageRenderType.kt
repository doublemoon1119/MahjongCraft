package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.CanvasPipelines
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import net.minecraft.client.renderer.rendertype.RenderSetup
import net.minecraft.client.renderer.rendertype.RenderType
import java.util.concurrent.ConcurrentHashMap

/**
 * 世界中不受光照影響的半透明圖片，例如結算面板的牌面與和牌演出的標題。
 *
 * 測試並寫入深度，稍後繪製的雲層不會穿透圖片。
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
    fun get(texture: Identifier): RenderType = layers.computeIfAbsent(texture) {
        RenderType.create(
            "mahjongcraft_unlit_image",
            RenderSetup.builder(CanvasPipelines.UNLIT_IMAGE).withTexture("Sampler0", it).sortOnUpload().createRenderSetup(),
        )
    }
}
