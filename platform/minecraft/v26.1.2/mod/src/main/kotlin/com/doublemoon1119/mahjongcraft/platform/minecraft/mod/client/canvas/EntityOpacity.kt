package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas

/** [WorldCanvas] 畫實體時使用的不透明度。 */
internal object EntityOpacity {
    /** 0 到 1 之間的不透明度。為 null 時照原版畫。 */
    var current: Float? = null
}
