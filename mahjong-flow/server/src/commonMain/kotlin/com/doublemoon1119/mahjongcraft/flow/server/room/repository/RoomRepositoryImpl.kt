package com.doublemoon1119.mahjongcraft.flow.server.room.repository

import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.RawAuthoritativeWrite
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteProof
import kotlin.uuid.Uuid

/**
 * 將房間讀寫委派給共用權威狀態儲存的記憶體實作。
 *
 * @property store Room 與 Game 共用的權威狀態儲存。
 */
class RoomRepositoryImpl(
    private val store: AuthoritativeStateStore,
) : RoomRepository {
    /** 取得場地的寫入。每筆房間寫入在持有中提交，並把證明交給 [store]。 */
    private val access = store.venueWrites

    override suspend fun getRoom(id: Uuid): Room? = store.getRoom(id)

    override fun getPublishedRoom(id: Uuid): Room? = store.state.value.rooms[id]

    override fun getPublishedVenue(venueId: Uuid): PublishedVenue = store.state.value.publishedVenue(venueId)

    @RawAuthoritativeWrite
    override suspend fun setRoom(room: Room, held: VenueWriteProof?) = access.write(room.id, held) { proof ->
        store.update { state ->
            AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (room.id to room)), Unit, writeProof = proof)
        }
    }

    @RawAuthoritativeWrite
    override suspend fun removeRoom(id: Uuid, held: VenueWriteProof?) = access.write(id, held) { proof ->
        store.update { state ->
            AuthoritativeStateUpdate(state.copy(rooms = state.rooms - id), Unit, writeProof = proof)
        }
    }

    @RawAuthoritativeWrite
    override suspend fun <T> update(id: Uuid, held: VenueWriteProof?, block: suspend (Room?) -> Pair<Room?, T>): T = access.write(id, held) { proof ->
        store.update { state ->
            val (next, result) = block(state.rooms[id])
            val rooms = if (next == null) state.rooms - id else state.rooms + (id to next)
            AuthoritativeStateUpdate(state.copy(rooms = rooms), result, writeProof = proof)
        }
    }
}
