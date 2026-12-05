package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomSnapshot
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HandReadinessAnalysisDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.ObserverAutomaticControlDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.ObserverBaseDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.ObserverViewPayloadDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.flow.network.dto.snapshot.toDto
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTileSnapshot
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.PlayerTileAreaSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.PlayerTileAreas
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyPayloadDto
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證客戶端依同步輪次與桌子識別碼保存視圖，並正確更新占用、存取世代、手牌分析與公開牌面索引。 */
class ClientMahjongStateStoreTest {
    /** 登記內建規則的網路轉換集合。 */
    private val registries: NetworkDtoRegistries = bundledClientRegistries()

    /** 另一桌的對局視圖不會改動已保存的占用。 */
    @Test
    fun `a game view for table B does not touch table A's occupancy`() {
        val store = syncedStore()
        val tableAId = Uuid.random()
        val occupancyA = occupancy(tableAId, TableOccupancyDto.ROOM)
        store.apply(occupancyA)
        val snapshotB = gameSnapshot(Uuid.random())

        assertTrue(store.applyGameView(snapshotB, revision = 1L, registries = registries))

        assertEquals(occupancyA, store.tableOccupancy(tableAId))
        assertEquals(snapshotB, store.gameSnapshot(snapshotB.id))
        assertNull(store.gameSnapshot(tableAId))
    }

    /** 還沒開始同步輪次時不接受視圖；輪次不符的視圖直接丟棄。 */
    @Test
    fun `views outside the current epoch are ignored`() {
        val store = ClientMahjongStateStore(registries)
        val room = roomSnapshot(Uuid.random(), isInRoom = true)
        val payload = ObserverViewPayloadDto(room.id.toString(), epoch = 3L, base = ObserverBaseDto.Room(room.toDto(registries)), automaticControl = ObserverAutomaticControlDto.None)

        assertFalse(store.apply(payload))
        store.beginEpoch(2L)
        assertFalse(store.apply(payload))
        assertNull(store.roomSnapshot(room.id))

        store.beginEpoch(3L)
        assertTrue(store.apply(payload))
        assertEquals(room, store.roomSnapshot(room.id))
    }

    /** 不大於目前輪次的輪次不清掉內容、不讓畫面失效，也不改變接受的輪次。 */
    @Test
    fun `an epoch that is not newer changes nothing`() {
        val store = syncedStore()
        val room = roomSnapshot(Uuid.random(), isInRoom = true)
        store.applyRoomView(room, registries)
        val generation = store.accessGeneration(room.id)

        assertNull(store.beginEpoch(TEST_EPOCH))
        assertNull(store.beginEpoch(TEST_EPOCH - 1))

        assertEquals(room, store.roomSnapshot(room.id))
        assertEquals(generation, store.accessGeneration(room.id))
        assertEquals(TEST_EPOCH, store.currentEpoch)
    }

    /** 只帶自動操作元件的視圖只確認同步輪次，不改動桌子內容與存取世代。 */
    @Test
    fun `a view without a table component keeps the table`() {
        val store = syncedStore()
        val room = roomSnapshot(Uuid.random(), isInRoom = true)
        store.applyRoomView(room, registries)
        val generation = store.accessGeneration(room.id)

        assertTrue(store.apply(ObserverViewPayloadDto(room.id.toString(), TEST_EPOCH, base = null, automaticControl = ObserverAutomaticControlDto.None)))
        assertFalse(store.apply(ObserverViewPayloadDto(room.id.toString(), TEST_EPOCH + 1, base = null, automaticControl = ObserverAutomaticControlDto.None)))

        assertEquals(room, store.roomSnapshot(room.id))
        assertEquals(generation, store.accessGeneration(room.id))
    }

    /** 開始新的同步輪次時清掉所有桌子，讓它們的畫面失效，並回報清掉的桌子。 */
    @Test
    fun `a new epoch clears every table and invalidates their screens`() {
        val store = syncedStore()
        val room = roomSnapshot(Uuid.random(), isInRoom = true)
        val game = gameSnapshot(Uuid.random())
        store.applyRoomView(room, registries)
        store.applyGameView(game, revision = 1L, registries = registries)
        store.apply(occupancy(room.id, TableOccupancyDto.ROOM))
        val roomGeneration = store.accessGeneration(room.id)
        val gameGeneration = store.accessGeneration(game.id)

        assertEquals(setOf(room.id, game.id), store.beginEpoch(TEST_EPOCH + 1))

        assertNull(store.roomSnapshot(room.id))
        assertNull(store.tableOccupancy(room.id))
        assertNull(store.gameSnapshot(game.id))
        assertNotEquals(roomGeneration, store.accessGeneration(room.id))
        assertNotEquals(gameGeneration, store.accessGeneration(game.id))
    }

    /** 看不到的視圖移除桌子的內容與占用，並讓畫面失效。 */
    @Test
    fun `a hidden view removes the table and invalidates its screens`() {
        val store = syncedStore()
        val room = roomSnapshot(Uuid.random(), isInRoom = false)
        store.applyRoomView(room, registries)
        store.apply(occupancy(room.id, TableOccupancyDto.ROOM))
        val generation = store.accessGeneration(room.id)

        assertTrue(store.applyView(room.id, ObserverBaseDto.Hidden))

        assertNull(store.roomSnapshot(room.id))
        assertNull(store.tableOccupancy(room.id))
        assertNotEquals(generation, store.accessGeneration(room.id))
    }

    /** 真正移除桌子時，該桌的占用、快照與牌面索引一併移除，畫面也失效。 */
    @Test
    fun `removing a table deletes its complete client state`() {
        val store = syncedStore()
        val tableId = Uuid.random()
        val tile = IdentifiedTile(Uuid.random(), Tile.Honor.North)
        val player = FakeMahjongPlayerFactory.create(hand = Hand(lastDrawn = tile), discardPile = RiichiDiscardPile())
        val snapshot = FakeTableStateFactory.create(id = tableId, players = listOf(player), config = RiichiRuleConfig())
            .copy(publicTileEvidenceIds = setOf(tile.id))
            .toSnapshot(visibleHandPlayerIds = setOf(player.id))
        store.apply(occupancy(tableId, TableOccupancyDto.GAME))
        store.applyGameView(snapshot, revision = 1L, registries = registries)
        val generation = store.accessGeneration(tableId)

        store.removeTable(tableId)

        assertNull(store.tableOccupancy(tableId))
        assertNull(store.gameSnapshot(tableId))
        assertNull(store.findManagedTileSnapshot(tableId, tile.id))
        assertNotEquals(generation, store.accessGeneration(tableId))
    }

    /** 對局視圖附帶的 AI 玩家清單跟著快照一起保存，下一份視圖整份取代。 */
    @Test
    fun `game views store and replace the ai player list alongside the snapshot`() {
        val store = syncedStore()
        val human = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST, discardPile = RiichiDiscardPile())
        val ai = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH, discardPile = RiichiDiscardPile())
        val snapshot = FakeTableStateFactory.create(players = listOf(human, ai), config = RiichiRuleConfig())
            .toSnapshot(visibleHandPlayerIds = emptySet())

        store.applyGameView(snapshot, revision = 1L, registries = registries, aiPlayerIds = setOf(ai.id))
        assertEquals(setOf(ai.id), store.gameAiPlayerIds(snapshot.id))

        store.applyGameView(snapshot, revision = 1L, registries = registries)
        assertEquals(emptySet(), store.gameAiPlayerIds(snapshot.id))
    }

    /** 座位查詢只回傳玩家參與的桌子，不包含只收到旁觀內容的桌子。 */
    @Test
    fun `findTableWhereSeated only matches the table the local player is actually a member of`() {
        val store = syncedStore()
        val localPlayerId = Uuid.random()
        val seatedTableId = Uuid.random()
        store.applyRoomView(
            snapshot = RoomSnapshot(
                id = seatedTableId,
                hostId = localPlayerId,
                gameConfig = GameConfig(RiichiRuleConfig()),
                playerIds = listOf(localPlayerId),
                readyPlayerIds = emptyList(),
                aiPlayerIds = emptyList(),
                canStart = false,
                isHost = true,
                isInRoom = true,
            ),
            registries = registries,
        )
        store.applyGameView(gameSnapshot(Uuid.random()), revision = 1L, registries = registries)

        assertEquals(seatedTableId, store.findTableWhereSeated(localPlayerId))
    }

    /** 視圖只更新已保存的占用，不會自行建立占用；占用只由占用回覆建立。 */
    @Test
    fun `views update an existing occupancy but never create one`() {
        val store = syncedStore()
        val withOccupancy = roomSnapshot(Uuid.random(), isInRoom = true)
        val withoutOccupancy = roomSnapshot(Uuid.random(), isInRoom = true)
        store.apply(occupancy(withOccupancy.id, TableOccupancyDto.VACANT))

        store.applyRoomView(withOccupancy, registries)
        store.applyRoomView(withoutOccupancy, registries)

        assertEquals(TableOccupancyDto.ROOM, store.tableOccupancy(withOccupancy.id)?.occupancy)
        assertNull(store.tableOccupancy(withoutOccupancy.id))
        assertEquals(withoutOccupancy, store.roomSnapshot(withoutOccupancy.id))
    }

    /** 對局視圖把占用改成對局中，並帶入在場玩家、AI 與這一場的設定。 */
    @Test
    fun `a game view marks the occupancy as playing with its roster and config`() {
        val store = syncedStore()
        val human = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST, discardPile = RiichiDiscardPile())
        val ai = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH, discardPile = RiichiDiscardPile())
        val snapshot = FakeTableStateFactory.create(players = listOf(human, ai), config = RiichiRuleConfig())
            .toSnapshot(visibleHandPlayerIds = emptySet())
        store.apply(occupancy(snapshot.id, TableOccupancyDto.ROOM))
        store.applyRoomView(roomSnapshot(snapshot.id, isInRoom = true), registries)

        store.applyGameView(snapshot, revision = 1L, registries = registries, aiPlayerIds = setOf(ai.id))

        val table = assertNotNull(store.tableOccupancy(snapshot.id))
        assertEquals(TableOccupancyDto.GAME, table.occupancy)
        assertEquals(listOf(human.id.toString(), ai.id.toString()), table.playingPlayerIds)
        assertEquals(listOf(ai.id.toString()), table.playingAiPlayerIds)
        assertNotNull(table.playingGameConfig)
        assertNull(store.roomSnapshot(snapshot.id))
    }

    /** 房間視圖取代同桌的舊對局，占用改回房間並清掉對局中的欄位。 */
    @Test
    fun `a room view replaces the old game`() {
        val store = syncedStore()
        val game = gameSnapshot(Uuid.random())
        store.apply(occupancy(game.id, TableOccupancyDto.GAME))
        store.applyGameView(game, revision = 1L, registries = registries, handReadinessAnalysis = analysisA)
        val room = roomSnapshot(game.id, isInRoom = true)

        store.applyRoomView(room, registries)

        assertEquals(room, store.roomSnapshot(game.id))
        assertNull(store.gameSnapshot(game.id))
        assertNull(store.handReadinessAnalysis(game.id))
        assertNull(store.matchId(game.id))
        val table = assertNotNull(store.tableOccupancy(game.id))
        assertEquals(TableOccupancyDto.ROOM, table.occupancy)
        assertEquals(emptyList(), table.playingPlayerIds)
        assertNull(table.playingGameConfig)
    }

    /** 空桌視圖清掉房間與對局，已保存的占用改為空桌。 */
    @Test
    fun `a vacant view clears the room and marks the occupancy vacant`() {
        val store = syncedStore()
        val room = roomSnapshot(Uuid.random(), isInRoom = true)
        store.apply(occupancy(room.id, TableOccupancyDto.ROOM))
        store.applyRoomView(room, registries)

        store.applyView(room.id, ObserverBaseDto.Vacant)

        assertNull(store.roomSnapshot(room.id))
        assertEquals(TableOccupancyDto.VACANT, store.tableOccupancy(room.id)?.occupancy)
    }

    /** 占用回覆只更新占用，不改動視圖保存的房間內容。 */
    @Test
    fun `an occupancy reply keeps the room content from the view`() {
        val store = syncedStore()
        val room = roomSnapshot(Uuid.random(), isInRoom = false)
        store.applyRoomView(room, registries)

        store.apply(occupancy(room.id, TableOccupancyDto.ROOM))

        assertEquals(room, store.roomSnapshot(room.id))
        assertEquals(TableOccupancyDto.ROOM, store.tableOccupancy(room.id)?.occupancy)
    }

    /** 對局視圖記下場次；回到房間後清除。 */
    @Test
    fun `the match id follows the game view`() {
        val store = syncedStore()
        val game = gameSnapshot(Uuid.random())
        val matchId = Uuid.random()

        store.applyGameView(game, revision = 1L, registries = registries, matchId = matchId)
        assertEquals(matchId, store.matchId(game.id))

        store.applyRoomView(roomSnapshot(game.id, isInRoom = true), registries)
        assertNull(store.matchId(game.id))
    }

    /** 同一輪次的視圖依送出順序抵達，最後收到的對局視圖整份取代，即使版本比較小，例如新一場從頭計算版本。 */
    @Test
    fun `the latest game view replaces the snapshot even with a smaller revision`() {
        val store = syncedStore()
        val table = AnalysisTable()
        store.applyGameView(table.afterOwnDraw, revision = 5L, registries = registries, handReadinessAnalysis = analysisB)

        assertTrue(store.applyGameView(table.before, revision = 1L, registries = registries, handReadinessAnalysis = analysisA))

        assertEquals(table.before, store.gameSnapshot(table.id))
        assertEquals(analysisA, store.handReadinessAnalysis(table.id))
    }

    /** 手牌分析隨對局視圖整份取代：新視圖帶新分析，不帶分析時清除。 */
    @Test
    fun `hand analysis follows the latest game view`() {
        val store = syncedStore()
        val table = AnalysisTable()
        store.applyGameView(table.before, revision = 1L, registries = registries, handReadinessAnalysis = analysisA)
        assertEquals(analysisA, store.handReadinessAnalysis(table.id))

        store.applyGameView(table.afterOwnDraw, revision = 2L, registries = registries, handReadinessAnalysis = analysisB)
        assertEquals(analysisB, store.handReadinessAnalysis(table.id))

        store.applyGameView(table.afterOwnDraw, revision = 2L, registries = registries)
        assertNull(store.handReadinessAnalysis(table.id))
    }

    /** 離開伺服器後清掉所有桌子並讓畫面失效，之後要等新的同步輪次才接受視圖。 */
    @Test
    fun `clearing drops every table and waits for a new epoch`() {
        val store = syncedStore()
        val room = roomSnapshot(Uuid.random(), isInRoom = true)
        store.applyRoomView(room, registries)
        val generation = store.accessGeneration(room.id)

        store.clear()

        assertNull(store.roomSnapshot(room.id))
        assertNotEquals(generation, store.accessGeneration(room.id))
        assertNull(store.currentEpoch)
        assertFalse(store.apply(ObserverViewPayloadDto(room.id.toString(), TEST_EPOCH, ObserverBaseDto.Room(room.toDto(registries)), ObserverAutomaticControlDto.None)))
    }

    /** 移出手牌、公開擺在桌上的牌也查得到牌面，不會畫成未知牌。 */
    @Test
    fun `managed tile index resolves set aside tiles`() {
        val store = syncedStore()
        val north = IdentifiedTile(Uuid.random(), Tile.Honor.North)
        val player = FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile()).copy(
            tileAreas = PlayerTileAreas.EMPTY.withArea(RiichiPlayerTileAreaIds.NORTH, listOf(north)),
        )
        val snapshot = FakeTableStateFactory.create(players = listOf(player), config = RiichiRuleConfig())
            .toSnapshot(visibleHandPlayerIds = emptySet())

        store.applyGameView(snapshot, revision = 1L, registries = registries)

        assertEquals(Tile.Honor.North, store.findManagedTileSnapshot(snapshot.id, north.id)?.tile)
    }

    /** 移出區不代表牌面必定公開，客戶端不得自行補出已被伺服器隱藏的牌面。 */
    @Test
    fun `managed tile index keeps cropped set aside faces unknown`() {
        val store = syncedStore()
        val tileId = Uuid.random()
        val player = FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile())
        val original = FakeTableStateFactory.create(players = listOf(player), config = RiichiRuleConfig())
            .toSnapshot(visibleHandPlayerIds = emptySet())
        val snapshot = original.copy(
            players = original.players.map {
                it.copy(tileAreas = listOf(PlayerTileAreaSnapshot("test:private_area", listOf(IdentifiedTileSnapshot(tileId, face = null)))))
            },
        )
        store.applyGameView(snapshot, revision = 1L, registries = registries)

        val indexed = assertNotNull(store.findManagedTileSnapshot(snapshot.id, tileId))
        assertNull(indexed.face)
    }

    /** 已公開但仍在手牌中的牌對其他觀察者是隱藏的手牌，查表時以公開牌面為準。 */
    @Test
    fun `managed tile index reveals revealed hand tiles`() {
        val store = syncedStore()
        val north = IdentifiedTile(Uuid.random(), Tile.Honor.North)
        val puller = FakeMahjongPlayerFactory.create(hand = Hand(lastDrawn = north), discardPile = RiichiDiscardPile())
        val observer = FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile())
        val snapshot = FakeTableStateFactory.create(players = listOf(puller, observer), config = RiichiRuleConfig())
            .copy(publicTileEvidenceIds = setOf(north.id))
            .toSnapshot(visibleHandPlayerIds = setOf(observer.id))

        store.applyGameView(snapshot, revision = 1L, registries = registries)

        assertEquals(Tile.Honor.North, store.findManagedTileSnapshot(snapshot.id, north.id)?.tile)
    }

    /** 已開始 [TEST_EPOCH] 的客戶端儲存。 */
    private fun syncedStore() = ClientMahjongStateStore(registries).apply { beginEpoch(TEST_EPOCH) }

    /**
     * 建立不帶位置的占用回覆。
     *
     * @param tableId 桌子。
     * @param occupancy 占用狀態。
     * @return 占用回覆。
     */
    private fun occupancy(tableId: Uuid, occupancy: TableOccupancyDto) = TableOccupancyPayloadDto(
        tableId = tableId.toString(),
        occupancy = occupancy,
        playingPlayerIds = emptyList(),
        playingAiPlayerIds = emptyList(),
        playingGameConfig = null,
        dimensionId = null,
        tableX = null,
        tableY = null,
        tableZ = null,
    )

    /**
     * 建立兩人房間的快照。
     *
     * @param tableId 桌子。
     * @param isInRoom 觀察者是否在房內。
     * @return 房間快照。
     */
    private fun roomSnapshot(tableId: Uuid, isInRoom: Boolean): RoomSnapshot {
        val hostId = Uuid.random()
        return RoomSnapshot(
            id = tableId,
            hostId = hostId,
            gameConfig = GameConfig(RiichiRuleConfig()),
            playerIds = listOf(hostId, Uuid.random()),
            readyPlayerIds = emptyList(),
            aiPlayerIds = emptyList(),
            canStart = false,
            isHost = false,
            isInRoom = isInRoom,
        )
    }

    /**
     * 建立一人對局、不公開手牌的快照。
     *
     * @param tableId 桌子。
     * @return 對局快照。
     */
    private fun gameSnapshot(tableId: Uuid): TableStateSnapshot = FakeTableStateFactory.create(id = tableId, players = listOf(FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile())), config = RiichiRuleConfig())
        .toSnapshot(visibleHandPlayerIds = emptySet())

    /** 依舊桌況算出的手牌分析。 */
    private val analysisA = HandReadinessAnalysisDto("mahjongcraft:riichi", emptyList(), statusIndicatorId = "test:before")

    /** 依新桌況算出的手牌分析。 */
    private val analysisB = HandReadinessAnalysisDto("mahjongcraft:riichi", emptyList(), statusIndicatorId = "test:after")

    /** 分析測試共用的兩人桌況。各份快照都從同一張桌子只改要測的部分，牌山不變。 */
    private class AnalysisTable {
        /** 看得到自己手牌的玩家。 */
        val player = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST, discardPile = RiichiDiscardPile())

        /** 另一位玩家。 */
        val opponent = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH, discardPile = RiichiDiscardPile())

        /** 共用的權威桌況。 */
        private val base = FakeTableStateFactory.create(players = listOf(player, opponent), config = RiichiRuleConfig())

        /** 從共用牌山摸出的下一張牌與摸牌後的牌山。 */
        private val draw = base.tileWall.draw()

        /** 桌子 UUID。 */
        val id: Uuid = base.id

        /** 變動前的快照。 */
        val before: TableStateSnapshot = base.toSnapshot(visibleHandPlayerIds = setOf(player.id))

        /** 本人從同一副牌山摸進一張牌後的快照。 */
        val afterOwnDraw: TableStateSnapshot = base.copy(
            players = base.players.map { if (it.id == player.id) it.copy(hand = Hand(lastDrawn = checkNotNull(draw.tile))) else it },
            tileWall = draw.wall,
            turnPhase = TurnPhase.AwaitingAction,
        ).toSnapshot(visibleHandPlayerIds = setOf(player.id))
    }
}
