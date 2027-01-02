package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

/** 控制以畫布畫出的實體是否帶有腳下的陰影。 */
internal object EntityShadows {
    /** 目前是否不畫陰影。 */
    var hidden: Boolean = false
        private set

    /**
     * 執行一段繪製，期間畫出的實體沒有陰影。
     *
     * @param draw 繪製工作。
     */
    fun without(draw: () -> Unit) {
        val previous = hidden
        hidden = true
        try {
            draw()
        } finally {
            hidden = previous
        }
    }
}
