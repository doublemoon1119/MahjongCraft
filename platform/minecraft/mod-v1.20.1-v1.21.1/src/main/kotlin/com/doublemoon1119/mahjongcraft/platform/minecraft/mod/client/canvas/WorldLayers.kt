package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import net.minecraft.client.renderer.RenderType

/** 世界中圖形的繪製方式，決定頂點格式、貼圖、透明混合與深度。 */
typealias WorldLayer = RenderType

/** 取得原版的繪製方式。 */
object WorldLayers {
    /** 沒有貼圖、顏色相加變亮的圖形。 */
    val lightning: WorldLayer get() = RenderType.lightning()

    /**
     * 帶有半透明貼圖的實體，兩面都看得見。
     *
     * @param texture 貼圖。
     */
    fun entityTranslucent(texture: Identifier): WorldLayer = RenderType.entityTranslucent(texture)

    /**
     * 帶有半透明貼圖的實體，只看得見正面。
     *
     * @param texture 貼圖。
     */
    fun entityTranslucentCull(texture: Identifier): WorldLayer = RenderType.entityTranslucentCull(texture)

    /**
     * 貼圖的每個像素只有完全透明或不透明的實體。
     *
     * @param texture 貼圖。
     */
    fun entityCutout(texture: Identifier): WorldLayer = RenderType.entityCutout(texture)

    /**
     * 半透明的物品，只看得見正面。
     *
     * @param texture 貼圖。
     */
    fun itemEntityTranslucentCull(texture: Identifier): WorldLayer = RenderType.itemEntityTranslucentCull(texture)
}
