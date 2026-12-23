package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatRequest
import kotlin.uuid.Uuid

/**
 * 一隻實體目前參加的房間或對局，由 [MahjongRooms.findMembership] 查詢。
 *
 * @property tableId 所在的桌子。
 * @property seat 對局中分配給它的席位，離座後可用來走回座位並傳給 [MahjongRooms.trySit]。還在等待開局，或桌子目前無法確認時為 null。
 */
class RoomMembership private constructor(
    val tableId: Uuid,
    val seat: SeatRequest?,
) {
    /** 由伺服器的權威名冊建立結果。 */
    companion object {
        /**
         * 擷取目前的參加狀態。
         *
         * @param tableId 所在的桌子。
         * @param seat 對局中分配的席位。
         * @return 唯讀的參加狀態。
         */
        @JvmSynthetic
        internal fun create(tableId: Uuid, seat: SeatRequest?): RoomMembership = RoomMembership(tableId, seat)
    }
}
