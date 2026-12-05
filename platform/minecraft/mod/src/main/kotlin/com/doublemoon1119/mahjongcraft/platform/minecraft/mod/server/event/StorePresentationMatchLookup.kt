package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import kotlin.uuid.Uuid

/**
 * 以權威狀態已發布的快照回答 [PresentationMatchLookup]。
 *
 * @property store 權威狀態。
 */
class StorePresentationMatchLookup(
    private val store: AuthoritativeStateStore,
) : PresentationMatchLookup {
    override fun currentGame(venueId: Uuid): Game? = store.state.value.games[venueId]

    override fun isRoomCurrent(room: Room): Boolean {
        val state = store.state.value
        return state.rooms[room.id] === room && room.id !in state.games
    }
}
