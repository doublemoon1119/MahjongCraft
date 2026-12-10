package com.doublemoon1119.mahjongcraft.flow.server.room.repository

import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.server.state.VenueWriteProof
import kotlin.uuid.Uuid

/**
 * 供測試使用的 [RoomRepository] 簡易實作。
 */
class FakeRoomRepository : RoomRepository {
    /** 以房間 ID 索引的測試房間資料。 */
    private val rooms = mutableMapOf<Uuid, Room>()
    override suspend fun getRoom(id: Uuid): Room? = rooms[id]

    override fun getPublishedRoom(id: Uuid): Room? = rooms[id]

    override fun getPublishedVenue(venueId: Uuid): PublishedVenue = PublishedVenue(room = rooms[venueId], gameParticipantIds = null)
    override suspend fun setRoom(room: Room, held: VenueWriteProof?) {
        rooms[room.id] = room
    }
    override suspend fun removeRoom(id: Uuid, held: VenueWriteProof?) {
        rooms.remove(id)
    }
    override suspend fun clearAll() {
        rooms.clear()
    }

    override suspend fun <T> update(id: Uuid, held: VenueWriteProof?, block: suspend (Room?) -> Pair<Room?, T>): T {
        val (next, result) = block(rooms[id])
        if (next == null) rooms.remove(id) else rooms[id] = next
        return result
    }
}
