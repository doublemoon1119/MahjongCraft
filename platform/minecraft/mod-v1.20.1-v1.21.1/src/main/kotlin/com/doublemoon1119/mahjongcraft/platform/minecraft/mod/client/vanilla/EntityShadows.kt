package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import net.minecraft.client.Minecraft

/** 控制畫出的實體是否帶有腳下的陰影。 */
internal object EntityShadows {
    /**
     * 執行一段繪製，期間畫出的實體沒有陰影。
     *
     * @param draw 繪製工作。
     */
    fun without(draw: () -> Unit) {
        val dispatcher = Minecraft.getInstance().entityRenderDispatcher
        dispatcher.setRenderShadow(false)
        try {
            draw()
        } finally {
            dispatcher.setRenderShadow(true)
        }
    }
}
