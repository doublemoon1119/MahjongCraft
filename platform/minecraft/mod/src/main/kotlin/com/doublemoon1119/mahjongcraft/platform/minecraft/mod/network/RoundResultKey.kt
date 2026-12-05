package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network

/**
 * 一筆局結算的身分。
 *
 * @property match 所屬場次。
 * @property sequence 同一場內的揭曉順序，從 0 起算。
 */
data class RoundResultKey(val match: ResultMatchKey, val sequence: Int)
