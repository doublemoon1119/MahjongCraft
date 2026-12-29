package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraView
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import kotlin.math.min
import kotlin.math.pow

/** 滑鼠模式的遠近，牌譜回放選某一家的視角時也使用。 */
internal object MouseModeZoom {
    /** 百分比與倍率之間的換算。 */
    const val PERCENT: Double = 100.0

    /** 滾輪轉一格的放大倍率。 */
    private const val STEP: Double = 1.08

    /**
     * 個人設定中的遠近換算成的倍率。
     *
     * @param config 個人設定。
     * @return 可以使用的倍率。
     */
    fun of(config: MouseModeConfig): Double = (config.zoomPercent / PERCENT).coerceIn(TableCameraView.ZOOM_RANGE)

    /**
     * 以滾輪放大或縮小。
     *
     * @param zoom 目前想要的倍率，可以超過 [maximum]。
     * @param amount 捲動量，往上為正、放大。
     * @param maximum 目前的畫面與手牌最多能放大到的倍率。
     * @return 新的倍率。已經放到最大還要放大時為 null，維持 [zoom]，換成較窄的手牌時才會跟著放大。
     */
    fun scrolled(zoom: Double, amount: Double, maximum: Double): Double? {
        val shown = min(zoom, maximum)
        if (amount > 0 && shown >= maximum) return null
        return (shown * STEP.pow(amount)).coerceIn(TableCameraView.ZOOM_RANGE.start, maximum)
    }
}
