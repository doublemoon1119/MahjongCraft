package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

/** 測試用的 [PresentationMatchLookup]：測試直接決定每個場地目前的對局與房間。 */
internal class FakePresentationMatchLookup : PresentationMatchLookup {
    /** 各場地目前的對局。 */
    private val games = ConcurrentHashMap<Uuid, Game>()

    /** 各場地目前的房間。 */
    private val rooms = ConcurrentHashMap<Uuid, Room>()

    /**
     * 讓場地開始 [matchId] 這一場的 [openingGeneration] 這個開局。
     *
     * @param venueId 場地。
     * @param matchId 場次。
     * @param openingGeneration 開局世代。
     * @return 場地目前的對局。
     */
    fun host(venueId: Uuid, matchId: Uuid = Uuid.random(), openingGeneration: Long = 0L): Game {
        val game = Game(
            tableState = FakeTableStateFactory.create(id = venueId, config = RiichiRuleConfig()),
            flowConfig = GameFlowConfig(),
            matchId = matchId,
            openingGeneration = openingGeneration,
        )
        games[venueId] = game
        return game
    }

    /**
     * 讓場地回到 [room]，沒有對局。
     *
     * @param room 場地目前的房間。
     */
    fun returnToRoom(room: Room) {
        games.remove(room.id)
        rooms[room.id] = room
    }

    override fun currentGame(venueId: Uuid): Game? = games[venueId]

    override fun isRoomCurrent(room: Room): Boolean = rooms[room.id] === room && !games.containsKey(room.id)
}
