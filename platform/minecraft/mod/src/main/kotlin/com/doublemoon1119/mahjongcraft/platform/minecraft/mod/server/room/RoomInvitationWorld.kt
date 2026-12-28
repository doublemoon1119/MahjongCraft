package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitationArrival
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import kotlin.uuid.Uuid

/** 房間邀請需要的世界查詢與移動。全部在伺服器主執行緒呼叫。 */
internal interface RoomInvitationWorld {
    /**
     * 目前在線的玩家。
     *
     * @return 玩家識別碼。
     */
    fun onlinePlayers(): List<Uuid>

    /**
     * 在線玩家的名稱。
     *
     * @param playerId 玩家識別碼。
     * @return 玩家名稱，不在線時為 null。
     */
    fun nameOf(playerId: Uuid): String?

    /**
     * 牌桌的位置。
     *
     * @param tableId 牌桌識別碼。
     * @return 牌桌位置，查不到時為 null。
     */
    fun locationOf(tableId: Uuid): TableLocation?

    /**
     * 玩家到牌桌的距離。
     *
     * @param playerId 玩家識別碼。
     * @param location 牌桌位置。
     * @return 以格為單位的距離。玩家不在線或在另一個維度時為 null。
     */
    fun distance(playerId: Uuid, location: TableLocation): Double?

    /**
     * 找出玩家可以安全站立的桌邊位置，不移動玩家，也不載入區塊。
     *
     * @param playerId 玩家識別碼。
     * @param location 牌桌位置。
     * @return 可以站立的位置。沒有時為 null。
     */
    fun findArrival(playerId: Uuid, location: TableLocation): RoomInvitationArrival?

    /**
     * 把玩家移到桌邊位置，可以跨維度。
     *
     * @param playerId 玩家識別碼。
     * @param location 牌桌位置，決定目標維度。
     * @param arrival 以 [findArrival] 找到的位置。
     */
    fun move(playerId: Uuid, location: TableLocation, arrival: RoomInvitationArrival)
}
