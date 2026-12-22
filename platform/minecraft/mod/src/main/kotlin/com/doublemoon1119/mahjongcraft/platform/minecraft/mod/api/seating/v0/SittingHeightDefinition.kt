package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.seating.v0

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId

/**
 * 一種實體坐下時，屁股底面比腳底高多少。內建麻將凳用它讓實體貼齊凳面。
 *
 * - 沒有登記的實體使用玩家的高度，適合體型與坐姿和玩家相同的實體。
 * - 自己提供座位的模組自行決定乘客位置，不使用這個值。
 *
 * @property entityTypeId 實體類型的完整識別碼。
 * @property height 坐姿的屁股底面相對腳底的高度，以方塊為單位，不小於 0。
 */
class SittingHeightDefinition(
    val entityTypeId: String,
    val height: Double,
) {
    init {
        NamespacedId.requireValid(entityTypeId) { "Invalid entity type ID" }
        require(height.toFloat().isFinite() && height >= 0.0) { "Invalid sitting height for $entityTypeId: $height" }
    }
}
