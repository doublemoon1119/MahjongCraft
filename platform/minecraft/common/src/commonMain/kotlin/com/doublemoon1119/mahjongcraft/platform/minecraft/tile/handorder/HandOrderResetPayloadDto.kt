package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder

import kotlinx.serialization.Serializable

/**
 * 開始接收一份本人手牌排列紀錄。之後同一份紀錄的項目以 [HandOrderEntryPayloadDto] 依序號送出。
 *
 * @property venueId 桌子的 UUID 字串。
 * @property epoch 送出時連線的同步輪次。不是客戶端目前的同步輪次時丟棄。
 * @property matchId 紀錄所屬場次的 UUID 字串。
 * @property openingGeneration 紀錄所屬的開局世代。
 * @property logId 紀錄的 UUID 字串。同一張桌子換成新紀錄時不同。
 * @property firstSequence 接著送出的第一個項目序號。
 * @property backfill 交付方式：
 *   - true：補送。連線開始接收前寫入的項目也送出，項目都還沒生效時採用快照的排列。
 *   - false：即時。只送連線開始接收之後寫入的項目；至少收到一個項目、而且項目都還沒生效時，由共享擺放呈現。
 */
@Serializable
data class HandOrderResetPayloadDto(
    val venueId: String,
    val epoch: Long,
    val matchId: String,
    val openingGeneration: Long,
    val logId: String,
    val firstSequence: Long,
    val backfill: Boolean,
)
