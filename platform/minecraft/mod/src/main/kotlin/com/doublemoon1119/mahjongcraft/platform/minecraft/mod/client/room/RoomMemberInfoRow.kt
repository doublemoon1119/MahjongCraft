package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileFaceRange
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack

/**
 * 成員卡片資訊清單的一列，內容與玩家資訊面板的同一列相同。
 *
 * @property text 這一列的文字。
 * @property color 文字的 ARGB 顏色。
 * @property icon 文字前面的物品圖示。沒有時為 null。
 * @property tileRange 文字後面的牌面範圍。沒有時為 null。
 */
internal data class RoomMemberInfoRow(
    val text: Component,
    val color: Int,
    val icon: ItemStack? = null,
    val tileRange: TileFaceRange? = null,
)
