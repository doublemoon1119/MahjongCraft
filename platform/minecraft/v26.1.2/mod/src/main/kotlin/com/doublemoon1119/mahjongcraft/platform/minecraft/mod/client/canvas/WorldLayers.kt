package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.rendertype.RenderSetup
import net.minecraft.client.renderer.rendertype.RenderType
import net.minecraft.client.renderer.rendertype.RenderTypes
import java.util.concurrent.ConcurrentHashMap

/** 世界中圖形的繪製方式，決定頂點格式、貼圖、透明混合與深度。 */
typealias WorldLayer = RenderType

/** 取得原版的繪製方式。 */
object WorldLayers {
    /** 沒有貼圖、顏色相加變亮的圖形。 */
    val lightning: WorldLayer get() = RenderTypes.lightning()

    /** 依貼圖快取的 [entityTranslucentCull]。 */
    private val translucentCullLayers = ConcurrentHashMap<Identifier, WorldLayer>()

    /**
     * 帶有半透明貼圖的實體，兩面都看得見。
     *
     * @param texture 貼圖。
     */
    fun entityTranslucent(texture: Identifier): WorldLayer = RenderTypes.entityTranslucent(texture)

    /**
     * 帶有半透明貼圖的實體，只看得見正面。這個版本的原版只有畫在物品畫面上的同一種方式，所以自行建立畫在主畫面上的。
     *
     * @param texture 貼圖。
     */
    fun entityTranslucentCull(texture: Identifier): WorldLayer = translucentCullLayers.computeIfAbsent(texture) {
        RenderType.create(
            "mahjongcraft_entity_translucent_cull",
            RenderSetup.builder(RenderPipelines.ENTITY_TRANSLUCENT_CULL)
                .withTexture("Sampler0", it)
                .useLightmap()
                .useOverlay()
                .affectsCrumbling()
                .sortOnUpload()
                .setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE)
                .createRenderSetup(),
        )
    }

    /**
     * 貼圖的每個像素只有完全透明或不透明的實體，只看得見正面。
     *
     * @param texture 貼圖。
     */
    fun entityCutout(texture: Identifier): WorldLayer = RenderTypes.entityCutoutCull(texture)

    /**
     * 半透明的物品，只看得見正面。
     *
     * @param texture 貼圖。
     */
    fun itemEntityTranslucentCull(texture: Identifier): WorldLayer = RenderTypes.entityTranslucentCullItemTarget(texture)
}
