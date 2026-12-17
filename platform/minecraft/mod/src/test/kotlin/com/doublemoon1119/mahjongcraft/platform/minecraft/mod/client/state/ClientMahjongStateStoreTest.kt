package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomSnapshot
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.message.HandReadinessAnalysisDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverAutomaticControlDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverBaseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverViewPayloadDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.toDto
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTileSnapshot
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.PlayerTileAreaSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.PlayerTileAreas
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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
        store.apply(occupancy(tableAId))
        store.applyRoomView(roomSnapshot(tableAId, isInRoom = true), registries)
        val occupancyA = assertNotNull(store.tableOccupancy(tableAId))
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
        store.apply(occupancy(room.id))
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
        store.apply(occupancy(room.id))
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
        val snapshot = FakeRiichiTableStateFactory.create(id = tableId, players = listOf(player), config = RiichiRuleConfig())
            .copy(publicTileEvidenceIds = setOf(tile.id))
            .toSnapshot(visibleHandPlayerIds = setOf(player.id))
        store.apply(occupancy(tableId))
        store.applyGameView(snapshot, revision = 1L, registries = registries)
        val generation = store.accessGeneration(tableId)

        store.removeTable(tableId)

        assertNull(store.tableOccupancy(tableId))
        assertNull(store.gameSnapshot(tableId))
        assertNull(store.findManagedTileSnapshot(tableId, TEST_MATCH_ID, tile.id))
        assertNotEquals(generation, store.accessGeneration(tableId))
    }

    /** 對局視圖附帶的 AI 玩家清單跟著快照一起保存，下一份視圖整份取代。 */
    @Test
    fun `game views store and replace the ai player list alongside the snapshot`() {
        val store = syncedStore()
        val human = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST, discardPile = RiichiDiscardPile())
        val ai = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH, discardPile = RiichiDiscardPile())
        val snapshot = FakeRiichiTableStateFactory.create(players = listOf(human, ai), config = RiichiRuleConfig())
            .toSnapshot(visibleHandPlayerIds = emptySet())

        store.applyGameView(snapshot, revision = 1L, registries = registries, aiPlayerIds = listOf(ai.id))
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

    /** 沒有開啟回覆的桌子只保存視圖內容，不提供占用。 */
    @Test
    fun `a view without an open reply has no occupancy`() {
        val store = syncedStore()
        val room = roomSnapshot(Uuid.random(), isInRoom = true)

        store.applyRoomView(room, registries)

        assertNull(store.tableOccupancy(room.id))
        assertEquals(room, store.roomSnapshot(room.id))
    }

    /** 開啟回覆比內容先到時先記為待開啟，第一份內容套用後才取出一次，並提供占用。 */
    @Test
    fun `an open reply before any content waits for the first content`() {
        val store = syncedStore()
        val room = roomSnapshot(Uuid.random(), isInRoom = true)

        assertFalse(store.apply(occupancy(room.id)))
        assertNull(store.tableOccupancy(room.id))
        assertFalse(store.takePendingOpen(room.id))

        store.applyRoomView(room, registries)

        assertTrue(store.takePendingOpen(room.id))
        assertFalse(store.takePendingOpen(room.id))
        val table = assertNotNull(store.tableOccupancy(room.id))
        assertEquals(ClientTableOccupancyKind.ROOM, table.kind)
        assertEquals(TABLE_LOCATION, table.location)
    }

    /** 已有內容時開啟回覆要求立即開啟，不留下待開啟。 */
    @Test
    fun `an open reply after content opens immediately`() {
        val store = syncedStore()
        store.applyView(TABLE_ID, ObserverBaseDto.Vacant)

        assertTrue(store.apply(occupancy(TABLE_ID)))

        assertFalse(store.takePendingOpen(TABLE_ID))
        assertEquals(ClientTableOccupancyKind.VACANT, store.tableOccupancy(TABLE_ID)?.kind)
    }

    /** 桌子 ID 或維度無效的開啟回覆不留下任何狀態。 */
    @Test
    fun `an invalid open reply is ignored`() {
        val store = syncedStore()
        store.applyView(TABLE_ID, ObserverBaseDto.Vacant)

        assertFalse(store.apply(occupancy(TABLE_ID).copy(tableId = "not-a-uuid")))
        assertFalse(store.apply(occupancy(TABLE_ID).copy(dimensionId = "Not A Dimension")))

        assertNull(store.tableOccupancy(TABLE_ID))
    }

    /** 新的同步輪次清掉待開啟；之後的內容不會開啟舊回覆要求的畫面。 */
    @Test
    fun `a new epoch drops a pending open`() {
        val store = syncedStore()
        store.apply(occupancy(TABLE_ID))

        store.beginEpoch(TEST_EPOCH + 1)
        store.applyView(TABLE_ID, ObserverBaseDto.Vacant)

        assertFalse(store.takePendingOpen(TABLE_ID))
        assertNull(store.tableOccupancy(TABLE_ID))
    }

    /** 看不到的視圖移除開啟位置，之後重新看見也要等新的開啟回覆。 */
    @Test
    fun `a hidden view drops the open location`() {
        val store = syncedStore()
        store.apply(occupancy(TABLE_ID))
        store.applyView(TABLE_ID, ObserverBaseDto.Vacant)

        store.applyView(TABLE_ID, ObserverBaseDto.Hidden)
        store.applyView(TABLE_ID, ObserverBaseDto.Vacant)

        assertNull(store.tableOccupancy(TABLE_ID))
    }

    /** 場地移除不屬於一般視圖，不得經由視圖套用。 */
    @Test
    fun `a removed venue is rejected as an ordinary view`() {
        val store = syncedStore()

        assertFailsWith<IllegalArgumentException> {
            store.apply(ObserverViewPayloadDto(TABLE_ID.toString(), epoch = null, base = ObserverBaseDto.Removed, automaticControl = null))
        }
    }

    /** AI 玩家依視圖順序保存，重複的只留第一次出現的位置。 */
    @Test
    fun `ai players keep their view order without duplicates`() {
        val store = syncedStore()
        val first = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST, discardPile = RiichiDiscardPile())
        val second = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH, discardPile = RiichiDiscardPile())
        val snapshot = FakeRiichiTableStateFactory.create(players = listOf(first, second), config = RiichiRuleConfig())
            .toSnapshot(visibleHandPlayerIds = emptySet())
        store.apply(occupancy(snapshot.id))

        store.applyGameView(snapshot, revision = 1L, registries = registries, aiPlayerIds = listOf(second.id, first.id, second.id))

        assertEquals(listOf(second.id, first.id), store.tableOccupancy(snapshot.id)?.gameAiPlayerIds)
    }

    /** 內容相同的對局視圖重新套用後占用仍相等；AI 順序改變時不相等，畫面才會重建。 */
    @Test
    fun `occupancy equality follows the game content`() {
        val store = syncedStore()
        val first = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST, discardPile = RiichiDiscardPile())
        val second = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH, discardPile = RiichiDiscardPile())
        val snapshot = FakeRiichiTableStateFactory.create(players = listOf(first, second), config = RiichiRuleConfig())
            .toSnapshot(visibleHandPlayerIds = emptySet())
        store.apply(occupancy(snapshot.id))
        store.applyGameView(snapshot, revision = 1L, registries = registries, aiPlayerIds = listOf(first.id, second.id))
        val before = store.tableOccupancy(snapshot.id)

        store.applyGameView(snapshot, revision = 2L, registries = registries, aiPlayerIds = listOf(first.id, second.id))
        assertEquals(before, store.tableOccupancy(snapshot.id))

        store.applyGameView(snapshot, revision = 3L, registries = registries, aiPlayerIds = listOf(second.id, first.id))
        assertNotEquals(before, store.tableOccupancy(snapshot.id))
    }

    /** 對局中的桌子只換了玩家名單，或只換了這一場的設定時，占用都不相等，畫面才會重建。 */
    @Test
    fun `occupancy differs when only the roster or only the config changes`() {
        val store = syncedStore()
        val first = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST, discardPile = RiichiDiscardPile())
        val second = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH, discardPile = RiichiDiscardPile())
        val third = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH, discardPile = RiichiDiscardPile())
        val snapshot = FakeRiichiTableStateFactory.create(players = listOf(first, second), config = RiichiRuleConfig())
            .toSnapshot(visibleHandPlayerIds = emptySet())
        val otherRoster = FakeRiichiTableStateFactory.create(id = snapshot.id, players = listOf(first, third), config = RiichiRuleConfig())
            .toSnapshot(visibleHandPlayerIds = emptySet())
        val otherConfig = GameConfig(RiichiRuleConfig(), GameFlowConfig(spectatingPolicy = SpectatingPolicy.DISABLED))
        store.apply(occupancy(snapshot.id))
        store.applyGameView(snapshot, revision = 1L, registries = registries, aiPlayerIds = listOf(first.id))
        val before = assertNotNull(store.tableOccupancy(snapshot.id))

        store.applyGameView(otherRoster, revision = 2L, registries = registries, aiPlayerIds = listOf(first.id))
        val rosterChanged = assertNotNull(store.tableOccupancy(snapshot.id))
        store.applyGameView(snapshot, revision = 3L, registries = registries, aiPlayerIds = listOf(first.id), config = otherConfig)
        val configChanged = assertNotNull(store.tableOccupancy(snapshot.id))

        assertEquals(ClientTableOccupancyKind.GAME, rosterChanged.kind)
        assertEquals(ClientTableOccupancyKind.GAME, configChanged.kind)
        assertNotEquals(before, rosterChanged)
        assertNotEquals(before, configChanged)
        assertEquals(before.copy(gamePlayerIds = listOf(first.id, third.id)), rosterChanged)
        assertEquals(before, configChanged.copy(gameConfig = before.gameConfig))
    }

    /** 對局視圖把占用改成對局中，並帶入玩家順序、AI 與這一場的設定。 */
    @Test
    fun `a game view marks the occupancy as playing with its roster and config`() {
        val store = syncedStore()
        val human = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST, discardPile = RiichiDiscardPile())
        val ai = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH, discardPile = RiichiDiscardPile())
        val snapshot = FakeRiichiTableStateFactory.create(players = listOf(human, ai), config = RiichiRuleConfig())
            .toSnapshot(visibleHandPlayerIds = emptySet())
        store.apply(occupancy(snapshot.id))
        store.applyRoomView(roomSnapshot(snapshot.id, isInRoom = true), registries)

        store.applyGameView(snapshot, revision = 1L, registries = registries, aiPlayerIds = listOf(ai.id))

        val table = assertNotNull(store.tableOccupancy(snapshot.id))
        assertEquals(ClientTableOccupancyKind.GAME, table.kind)
        assertEquals(listOf(human.id, ai.id), table.gamePlayerIds)
        assertEquals(listOf(ai.id), table.gameAiPlayerIds)
        assertNotNull(table.gameConfig)
        assertNull(store.roomSnapshot(snapshot.id))
    }

    /** 房間視圖取代同桌的舊對局，占用改回房間並清掉對局欄位。 */
    @Test
    fun `a room view replaces the old game`() {
        val store = syncedStore()
        val game = gameSnapshot(Uuid.random())
        store.apply(occupancy(game.id))
        store.applyGameView(game, revision = 1L, registries = registries, handReadinessAnalysis = analysisA)
        val room = roomSnapshot(game.id, isInRoom = true)

        store.applyRoomView(room, registries)

        assertEquals(room, store.roomSnapshot(game.id))
        assertNull(store.gameSnapshot(game.id))
        assertNull(store.handReadinessAnalysis(game.id))
        assertNull(store.matchId(game.id))
        val table = assertNotNull(store.tableOccupancy(game.id))
        assertEquals(ClientTableOccupancyKind.ROOM, table.kind)
        assertEquals(emptyList(), table.gamePlayerIds)
        assertEquals(emptyList(), table.gameAiPlayerIds)
        assertNull(table.gameConfig)
    }

    /** 空桌視圖清掉房間與對局，占用改為空桌。 */
    @Test
    fun `a vacant view clears the room and marks the occupancy vacant`() {
        val store = syncedStore()
        val room = roomSnapshot(Uuid.random(), isInRoom = true)
        store.apply(occupancy(room.id))
        store.applyRoomView(room, registries)

        store.applyView(room.id, ObserverBaseDto.Vacant)

        assertNull(store.roomSnapshot(room.id))
        assertEquals(ClientTableOccupancyKind.VACANT, store.tableOccupancy(room.id)?.kind)
    }

    /** 開啟回覆只記下位置，不改動視圖保存的房間內容。 */
    @Test
    fun `an occupancy reply keeps the room content from the view`() {
        val store = syncedStore()
        val room = roomSnapshot(Uuid.random(), isInRoom = false)
        store.applyRoomView(room, registries)

        store.apply(occupancy(room.id))

        assertEquals(room, store.roomSnapshot(room.id))
        assertEquals(ClientTableOccupancyKind.ROOM, store.tableOccupancy(room.id)?.kind)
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
        assertEquals(analysisA.toDomain(), store.handReadinessAnalysis(table.id))
    }

    /** 手牌分析隨對局視圖整份取代：新視圖帶新分析，不帶分析時清除。 */
    @Test
    fun `hand analysis follows the latest game view`() {
        val store = syncedStore()
        val table = AnalysisTable()
        store.applyGameView(table.before, revision = 1L, registries = registries, handReadinessAnalysis = analysisA)
        assertEquals(analysisA.toDomain(), store.handReadinessAnalysis(table.id))

        store.applyGameView(table.afterOwnDraw, revision = 2L, registries = registries, handReadinessAnalysis = analysisB)
        assertEquals(analysisB.toDomain(), store.handReadinessAnalysis(table.id))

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
        val snapshot = FakeRiichiTableStateFactory.create(players = listOf(player), config = RiichiRuleConfig())
            .toSnapshot(visibleHandPlayerIds = emptySet())

        store.applyGameView(snapshot, revision = 1L, registries = registries)

        assertEquals(Tile.Honor.North, store.findManagedTileSnapshot(snapshot.id, TEST_MATCH_ID, north.id)?.tile)
    }

    /** 牌所屬的場次不是快照的場次時，同一個邏輯牌識別碼也不對應快照的牌。 */
    @Test
    fun `managed tile index ignores tiles of another match`() {
        val store = syncedStore()
        val north = IdentifiedTile(Uuid.random(), Tile.Honor.North)
        val player = FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile()).copy(
            tileAreas = PlayerTileAreas.EMPTY.withArea(RiichiPlayerTileAreaIds.NORTH, listOf(north)),
        )
        val snapshot = FakeRiichiTableStateFactory.create(players = listOf(player), config = RiichiRuleConfig())
            .toSnapshot(visibleHandPlayerIds = emptySet())

        store.applyGameView(snapshot, revision = 1L, registries = registries)

        assertEquals(Tile.Honor.North, store.findManagedTileSnapshot(snapshot.id, TEST_MATCH_ID, north.id)?.tile)
        assertNull(store.findManagedTileSnapshot(snapshot.id, Uuid.random(), north.id))
        assertNull(store.findManagedTileSnapshot(snapshot.id, null, north.id))
        assertNull(store.findManagedTileSnapshot(snapshot.id, TEST_MATCH_ID, null))
    }

    /** 移出區不代表牌面必定公開，客戶端不得自行補出已被伺服器隱藏的牌面。 */
    @Test
    fun `managed tile index keeps cropped set aside faces unknown`() {
        val store = syncedStore()
        val tileId = Uuid.random()
        val player = FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile())
        val original = FakeRiichiTableStateFactory.create(players = listOf(player), config = RiichiRuleConfig())
            .toSnapshot(visibleHandPlayerIds = emptySet())
        val snapshot = original.copy(
            players = original.players.map {
                it.copy(tileAreas = listOf(PlayerTileAreaSnapshot("test:private_area", listOf(IdentifiedTileSnapshot(tileId, face = null)))))
            },
        )
        store.applyGameView(snapshot, revision = 1L, registries = registries)

        val indexed = assertNotNull(store.findManagedTileSnapshot(snapshot.id, TEST_MATCH_ID, tileId))
        assertNull(indexed.face)
    }

    /** 已公開但仍在手牌中的牌對其他觀察者是隱藏的手牌，查表時以公開牌面為準。 */
    @Test
    fun `managed tile index reveals revealed hand tiles`() {
        val store = syncedStore()
        val north = IdentifiedTile(Uuid.random(), Tile.Honor.North)
        val puller = FakeMahjongPlayerFactory.create(hand = Hand(lastDrawn = north), discardPile = RiichiDiscardPile())
        val observer = FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile())
        val snapshot = FakeRiichiTableStateFactory.create(players = listOf(puller, observer), config = RiichiRuleConfig())
            .copy(publicTileEvidenceIds = setOf(north.id))
            .toSnapshot(visibleHandPlayerIds = setOf(observer.id))

        store.applyGameView(snapshot, revision = 1L, registries = registries)

        assertEquals(Tile.Honor.North, store.findManagedTileSnapshot(snapshot.id, TEST_MATCH_ID, north.id)?.tile)
    }

    /** 已開始 [TEST_EPOCH] 的客戶端儲存。 */
    private fun syncedStore() = ClientMahjongStateStore(registries).apply { beginEpoch(TEST_EPOCH) }

    /**
     * 建立位於 [TABLE_LOCATION] 的開啟回覆。
     *
     * @param tableId 桌子。
     * @return 開啟回覆。
     */
    private fun occupancy(tableId: Uuid) = TableOccupancyPayloadDto(
        tableId = tableId.toString(),
        dimensionId = TABLE_LOCATION.dimensionId,
        tableX = TABLE_LOCATION.x,
        tableY = TABLE_LOCATION.y,
        tableZ = TABLE_LOCATION.z,
        selectableRuleModuleIds = emptyList(),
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
    private fun gameSnapshot(tableId: Uuid): TableStateSnapshot = FakeRiichiTableStateFactory.create(id = tableId, players = listOf(FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile())), config = RiichiRuleConfig())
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
        private val base = FakeRiichiTableStateFactory.create(players = listOf(player, opponent), config = RiichiRuleConfig())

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

    private companion object {
        /** 測試用的桌子。 */
        val TABLE_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-0000000000a1")

        /** 開啟回覆帶來的桌子位置。 */
        val TABLE_LOCATION = TableLocation("minecraft:overworld", 1, 64, 2)
    }
}
