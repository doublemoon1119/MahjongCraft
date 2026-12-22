package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.seating.v0.SeatRequest
import net.minecraft.world.entity.Entity

/** [MahjongRooms] 需要的、一個開啟中存檔的房間服務。各函式的條件與 [MahjongRooms] 的同名函式相同。 */
internal interface MahjongRoomAccess {
    /**
     * 查詢附近可加入的席位。
     *
     * @param entity 要找座位的實體。
     * @param maximumDistance 呼叫端要求的範圍。
     * @return 由近到遠排列的席位。
     */
    fun findVacancies(entity: Entity, maximumDistance: Double): List<RoomVacancy>

    /**
     * 查詢實體目前參加的房間或對局。
     *
     * @param entity 要查詢的實體。
     * @return 參加狀態。沒有參加時為 null。
     */
    fun findMembership(entity: Entity): RoomMembership?

    /**
     * 讓實體坐上席位的家具。
     *
     * @param entity 要坐下的實體。
     * @param seat 席位。
     * @return 坐下後，或原本就坐在這個席位時為 true。
     */
    fun trySit(entity: Entity, seat: SeatRequest): Boolean
}
