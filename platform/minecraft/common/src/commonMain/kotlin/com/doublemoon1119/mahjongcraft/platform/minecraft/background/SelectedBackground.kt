package com.doublemoon1119.mahjongcraft.platform.minecraft.background

/**
 * 一個介面背景選出的底圖。
 *
 * @param T 底圖的型別。
 * @property image 選出的底圖。
 * @property substituted 是否以一般狀態的底圖代替。代替時需要另外標示目前的狀態。
 */
data class SelectedBackground<T : Any>(val image: T, val substituted: Boolean)
