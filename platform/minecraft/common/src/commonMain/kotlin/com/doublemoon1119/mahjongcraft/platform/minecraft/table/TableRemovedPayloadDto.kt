package com.doublemoon1119.mahjongcraft.platform.minecraft.table

import kotlinx.serialization.Serializable

/**
 * 桌子已從目前場地移除時使用的 S2C payload。
 *
 * 接收端移除這張桌子在客戶端的所有資料，包括桌況以外、同步輪次不會清掉的資料。
 *
 * @property tableId 已移除桌子的 UUID 字串。
 */
@Serializable
data class TableRemovedPayloadDto(
    val tableId: String,
)
