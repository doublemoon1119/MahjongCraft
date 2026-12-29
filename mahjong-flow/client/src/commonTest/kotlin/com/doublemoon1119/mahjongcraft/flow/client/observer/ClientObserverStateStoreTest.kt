package com.doublemoon1119.mahjongcraft.flow.client.observer

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomSnapshot
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [ClientObserverStateStore] 依同步輪次接受各桌內容，並在失去內容時讓桌子失效。 */
class ClientObserverStateStoreTest {
    private val venueId = Uuid.random()
    private val localPlayerId = Uuid.random()

    /** 還沒開始任何一輪時不接受內容。 */
    @Test
    fun `content is rejected before any epoch`() {
        val store = ClientObserverStateStore()

        assertFalse(store.apply(venueId, epoch = 1L, content = ClientVenueContent.Vacant))
        assertNull(store.content(venueId))
    }

    /** 只接受目前輪次的內容；不大於目前輪次的新輪次被拒絕。 */
    @Test
    fun `only the current epoch is accepted`() {
        val store = ClientObserverStateStore()
        store.beginEpoch(2L)

        assertFalse(store.apply(venueId, epoch = 1L, content = ClientVenueContent.Vacant))
        assertNull(store.beginEpoch(2L))
        assertNull(store.beginEpoch(1L))
        assertTrue(store.apply(venueId, epoch = 2L, content = ClientVenueContent.Vacant))
        assertEquals(ClientVenueContent.Vacant, store.content(venueId))
    }

    /** 新的一輪清掉所有桌子並讓它們失效。 */
    @Test
    fun `a new epoch clears every venue and bumps its access generation`() {
        val store = ClientObserverStateStore()
        store.beginEpoch(1L)
        store.apply(venueId, epoch = 1L, content = ClientVenueContent.Vacant)

        assertEquals(setOf(venueId), store.beginEpoch(2L))

        assertNull(store.content(venueId))
        assertEquals(1L, store.accessGeneration(venueId))
        assertFalse(store.apply(venueId, epoch = 1L, content = ClientVenueContent.Vacant))
    }

    /** 看不到時移除內容並失效；取代內容本身不會失效。 */
    @Test
    fun `hidden removes the venue while replacing content keeps access`() {
        val store = ClientObserverStateStore()
        store.beginEpoch(1L)
        store.apply(venueId, epoch = 1L, content = ClientVenueContent.Vacant)
        store.apply(venueId, epoch = 1L, content = ClientVenueContent.Room(room(isInRoom = false)))
        assertEquals(0L, store.accessGeneration(venueId))

        assertTrue(store.apply(venueId, epoch = 1L, content = ClientVenueContent.Hidden))

        assertNull(store.content(venueId))
        assertEquals(1L, store.accessGeneration(venueId))
    }

    /** 沒有帶內容的更新只確認輪次，不改變內容。 */
    @Test
    fun `an update without content keeps the current content`() {
        val store = ClientObserverStateStore()
        store.beginEpoch(1L)
        val room = ClientVenueContent.Room(room(isInRoom = true))
        store.apply(venueId, epoch = 1L, content = room)

        assertTrue(store.apply(venueId, epoch = 1L, content = null))

        assertSame(room, store.content(venueId))
    }

    /** 快照的 UUID 必須是這張桌子。 */
    @Test
    fun `snapshots of another venue are rejected`() {
        val store = ClientObserverStateStore()
        store.beginEpoch(1L)
        val other = Uuid.random()

        assertFailsWith<IllegalArgumentException> { store.apply(other, epoch = 1L, content = ClientVenueContent.Room(room(isInRoom = true))) }
        assertFailsWith<IllegalArgumentException> { store.apply(other, epoch = 1L, content = ClientVenueContent.Game(gameView())) }
        assertNull(store.content(other))
    }

    /** 牌只在同一場次中查得到。 */
    @Test
    fun `tiles are found only within the current match`() {
        val store = ClientObserverStateStore()
        store.beginEpoch(1L)
        val view = gameView()
        store.apply(venueId, epoch = 1L, content = ClientVenueContent.Game(view))
        val tile = view.game.tileWall.tiles.first()

        assertEquals(tile, store.findTile(venueId, view.matchId, tile.id))
        assertNull(store.findTile(venueId, Uuid.random(), tile.id))
        assertNull(store.findTile(venueId, null, tile.id))
        assertNull(store.findTile(venueId, view.matchId, Uuid.random()))
        assertEquals(setOf(venueId), store.gameVenueIds())
    }

    /** 等待室看是否在房間內，對局看是否在座位名單中；旁觀的桌子不算。 */
    @Test
    fun `the seated venue is the room or game the local player is in`() {
        val store = ClientObserverStateStore()
        store.beginEpoch(1L)
        val watched = Uuid.random()
        store.apply(watched, epoch = 1L, content = ClientVenueContent.Room(room(isInRoom = false, id = watched)))
        assertNull(store.findVenueWhereSeated(localPlayerId))

        store.apply(venueId, epoch = 1L, content = ClientVenueContent.Game(gameView()))

        assertEquals(venueId, store.findVenueWhereSeated(localPlayerId))
    }

    /** 移除不比對輪次；清除後要等新的一輪才接受內容。 */
    @Test
    fun `remove ignores the epoch and clear waits for a new epoch`() {
        val store = ClientObserverStateStore()
        store.beginEpoch(1L)
        store.apply(venueId, epoch = 1L, content = ClientVenueContent.Vacant)

        store.remove(venueId)
        assertNull(store.content(venueId))
        assertEquals(1L, store.accessGeneration(venueId))

        store.apply(venueId, epoch = 1L, content = ClientVenueContent.Vacant)
        store.clear()
        assertNull(store.currentEpoch)
        assertEquals(2L, store.accessGeneration(venueId))
        assertFalse(store.apply(venueId, epoch = 1L, content = ClientVenueContent.Vacant))
    }

    /**
     * 建立這張桌子的等待室快照。
     *
     * @param isInRoom 本地玩家是否在房間內。
     * @param id 桌子 UUID。
     * @return 等待室快照。
     */
    private fun room(isInRoom: Boolean, id: Uuid = venueId): RoomSnapshot = RoomSnapshot(
        id = id,
        hostId = localPlayerId,
        gameConfig = GameConfig(FakeMahjongRuleConfig()),
        playerIds = if (isInRoom) listOf(localPlayerId) else emptyList(),
        readyPlayerIds = emptyList(),
        aiPlayerIds = emptyList(),
        canStart = false,
        isHost = isInRoom,
        isInRoom = isInRoom,
    )

    /**
     * 建立本地玩家入座的對局內容。
     *
     * @return 對局內容。
     */
    private fun gameView(): ClientGameView {
        val players = listOf(
            FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST, id = localPlayerId),
            FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH),
        )
        val config = FakeMahjongRuleConfig()
        return ClientGameView(
            matchId = Uuid.random(),
            openingGeneration = 1L,
            config = GameConfig(config),
            game = FakeTableStateFactory.create(id = venueId, players = players, config = config).toSnapshot(setOf(localPlayerId)),
            aiPlayerIds = emptyList(),
            handReadiness = null,
            spectatorHandAnalysis = null,
        )
    }
}
