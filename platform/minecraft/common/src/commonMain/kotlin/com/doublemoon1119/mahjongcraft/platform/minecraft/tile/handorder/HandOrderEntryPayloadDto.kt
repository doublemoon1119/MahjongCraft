package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder

import kotlinx.serialization.Serializable

/**
 * 本人手牌排列紀錄的一個項目，只含本人的牌張識別碼，不含牌面或其他玩家的資訊。
 *
 * @property venueId 桌子的 UUID 字串。
 * @property epoch 送出時連線的同步輪次。不是客戶端目前的同步輪次時丟棄。
 * @property logId 項目所屬紀錄的 UUID 字串，見 [HandOrderResetPayloadDto.logId]。
 * @property sequence 項目在紀錄中的序號，每位玩家從 0 起連續。
 * @property effectiveGameTime 開始生效的遊戲時間。
 * @property standingTileIds 立牌順序的 UUID 字串。null 是保留格位的空格。
 * @property drawnTileId 摸牌位的牌。沒有時為 null。
 * @property unsortedTileIds 還沒理過、其他人看到接在立牌最右邊的牌，依其他人看到的順序排列。
 */
@Serializable
data class HandOrderEntryPayloadDto(
    val venueId: String,
    val epoch: Long,
    val logId: String,
    val sequence: Long,
    val effectiveGameTime: Long,
    val standingTileIds: List<String?>,
    val drawnTileId: String?,
    val unsortedTileIds: List<String>,
)
