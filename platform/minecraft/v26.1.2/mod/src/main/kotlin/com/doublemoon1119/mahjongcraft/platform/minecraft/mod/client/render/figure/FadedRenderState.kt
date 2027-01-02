package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.figure

/** 原版這一幀要畫的實體，另外記下要以多少不透明度畫出。由 mixin 加在原版的類別上。 */
interface FadedRenderState {
    /**
     * 要以多少不透明度畫出。
     *
     * @return 0 到 1，1 表示照原版繪製。
     */
    fun mahjongcraftOpacity(): Float

    /**
     * 指定要以多少不透明度畫出。
     *
     * @param opacity 0 到 1。
     */
    fun mahjongcraftSetOpacity(opacity: Float)
}
