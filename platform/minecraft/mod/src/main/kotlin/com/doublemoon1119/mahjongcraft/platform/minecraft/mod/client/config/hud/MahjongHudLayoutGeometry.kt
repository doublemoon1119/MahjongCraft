package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 將合法移動範圍的比例轉換為不超出畫面的左上角座標。
 *
 * @param ratio 水平或垂直位置比例，會限制在 0.0 到 1.0。
 * @param screenSize 畫面軸向尺寸。
 * @param elementSize 預覽元素軸向尺寸。
 * @return 元素左上角在該軸的像素座標。
 */
fun hudCoordinate(ratio: Double, screenSize: Int, elementSize: Int): Int {
    val travel = (screenSize - elementSize).coerceAtLeast(0)
    return (travel * ratio.coerceIn(0.0, 1.0)).roundToInt()
}

/**
 * 將左上角座標轉回合法移動範圍的比例。
 *
 * @param coordinate 元素左上角在該軸的像素座標。
 * @param screenSize 畫面軸向尺寸。
 * @param elementSize 預覽元素軸向尺寸。
 * @return 限制在 0.0 到 1.0 的位置比例。元素沒有移動範圍時為 0.0。
 */
fun hudRatio(coordinate: Int, screenSize: Int, elementSize: Int): Double {
    val travel = (screenSize - elementSize).coerceAtLeast(0)
    return if (travel == 0) 0.0 else coordinate.coerceIn(0, travel).toDouble() / travel
}

/**
 * 靠近畫面中線時吸附至正中央，避免玩家難以手動對齊。
 *
 * @param value 要檢查的水平或垂直位置比例。
 * @return 位於吸附範圍時為中線比例，否則保留原值。
 */
internal fun snap(value: Double): Double = if (abs(value - CENTER_RATIO) <= SNAP_THRESHOLD) CENTER_RATIO else value

/**
 * 拖動後的位置比例，靠近畫面中線時吸附至正中央。
 *
 * @param coordinate 元素左上角在該軸的像素座標。
 * @param screenSize 畫面軸向尺寸。
 * @param elementSize 元素軸向尺寸。
 * @param previous 拖動前的比例。畫面放不下元素而不能移動時維持這個比例，畫面變大後仍在原位。
 * @return 新的位置比例。
 */
internal fun draggedHudRatio(coordinate: Int, screenSize: Int, elementSize: Int, previous: Double): Double =
    if (elementSize >= screenSize) previous else snap(hudRatio(coordinate, screenSize, elementSize))

/** 中線吸附比例範圍。 */
internal const val SNAP_THRESHOLD: Double = 0.015

/** 畫面中線比例。 */
private const val CENTER_RATIO: Double = 0.5
