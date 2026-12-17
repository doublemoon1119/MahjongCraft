package com.doublemoon1119.mahjongcraft.platform.minecraft.table.space

import kotlin.uuid.Uuid

/**
 * 要送給一位收件者的擺牌層標示。
 *
 * @param R 收件者，例如玩家當時的連線。
 * @property tableId 桌子 UUID。
 * @property recipient 收件者。
 * @property payload 要送出的標示。格子為空時代表清除。
 * @property source 產生這份標示時的桌子位置條目。清除沿用先前標示的條目。比較時只看物件身分。
 */
data class TableSpaceObstructionDelivery<out R : Any>(
    val tableId: Uuid,
    val recipient: R,
    val payload: TableSpaceObstructionPayloadDto,
    val source: TableLocationEntry,
) {
    /** 這份標示是清除。 */
    val isClear: Boolean get() = payload.cells.isEmpty()
}
