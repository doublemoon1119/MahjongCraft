package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.EntityOpacity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents

/**
 * 讓原版生物繪製器以指定不透明度畫出一個生物，例如牌譜回放與滑鼠模式中擋住視線的人物。
 *
 * - 只在 [render] 的工作期間生效：模型改用半透明的繪製方式，不透明度換成指定值。
 * - 附加圖層只畫披風，盔甲、手持物品等其他附加圖層不畫。
 * - 頭上不畫名字。
 * - 工作期間以外畫的實體不受影響。
 * - 這個版本的原版著色器以貼圖本身的不透明度決定要不要丟掉像素，淡出的人物保留不透明時看得到的每個像素，不需要自訂著色器。
 */
object SceneEntityTranslucency {
    /** 半透明繪製方式需要的著色器是否可用。這個版本使用原版的著色器，一定可用。 */
    val isShaderLoaded: Boolean get() = true

    /**
     * 登記半透明繪製方式需要的著色器。這個版本不需要。
     *
     * @param events 登記用戶端事件用的事件來源。
     */
    @Suppress("UnusedParameter")
    fun registerShader(events: ClientEvents) = Unit

    /**
     * 以指定不透明度執行一次生物繪製。
     *
     * @param alpha 0 到 1 之間的不透明度。
     * @param draw 繪製工作。
     */
    fun render(alpha: Float, draw: () -> Unit) {
        val previous = EntityOpacity.current
        EntityOpacity.current = alpha.coerceIn(0f, 1f)
        try {
            draw()
        } finally {
            EntityOpacity.current = previous
        }
    }

    /**
     * 是否正以半透明方式繪製。
     *
     * @return 生效中時為 true。
     */
    @JvmStatic
    fun isActive(): Boolean = EntityOpacity.current != null

    /**
     * 生效時改用指定的不透明度，否則維持原本的不透明度。
     *
     * @param original 原本的不透明度。
     * @return 要使用的不透明度。
     */
    fun alpha(original: Float): Float = EntityOpacity.current ?: original
}
