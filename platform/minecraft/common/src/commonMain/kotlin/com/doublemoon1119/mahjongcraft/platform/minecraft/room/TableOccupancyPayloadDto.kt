package com.doublemoon1119.mahjongcraft.platform.minecraft.room

import kotlinx.serialization.Serializable

/**
 * 以指定位置開啟一張麻將桌的畫面。
 *
 * 桌子目前是空桌、房間或對局，以及對局的成員與設定，都由觀察者視圖提供。座標供客戶端判斷玩家是否仍在桌子附近。
 *
 * @property tableId 麻將桌 ID。
 * @property dimensionId 桌子所在維度 ID。
 * @property tableX 麻將桌 X 座標。
 * @property tableY 麻將桌 Y 座標。
 * @property tableZ 麻將桌 Z 座標。
 * @property selectableRuleModuleIds 伺服器開放、房間畫面可以選的規則模組 ID，依伺服器設定的順序。
 */
@Serializable
data class TableOccupancyPayloadDto(
    val tableId: String,
    val dimensionId: String,
    val tableX: Int,
    val tableY: Int,
    val tableZ: Int,
    val selectableRuleModuleIds: List<String>,
)
