package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import kotlin.math.abs

/**
 * 整排牌一起往旁邊滑到新的位置時，還剩下多少距離。
 *
 * 每張牌各自補位或交換順序的移動不計算在內，只有全部的牌都往同一個方向移動時才有共同的距離。
 *
 * @param displayed 每張牌這一刻在這一排方向上的位置，不必排序。
 * @param settled 每張牌停好之後的位置，不必排序。
 * @return 這一刻離停好的位置多遠，方向與 [displayed] 減去 [settled] 相同。沒有一起移動或張數不同時為 0。
 */
fun remainingRowSlide(displayed: List<Double>, settled: List<Double>): Double {
    if (displayed.isEmpty() || displayed.size != settled.size) return 0.0
    val remaining = displayed.sorted().zip(settled.sorted()) { now, end -> now - end }
    val sameDirection = remaining.all { it > 0 } || remaining.all { it < 0 }
    return if (sameDirection) remaining.minBy(::abs) else 0.0
}
