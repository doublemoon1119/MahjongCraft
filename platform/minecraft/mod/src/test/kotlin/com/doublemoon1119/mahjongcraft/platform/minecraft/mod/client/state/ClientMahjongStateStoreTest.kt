package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomSnapshot
import com.doublemoon1119.mahjongcraft.flow.network.dto.command.toDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.GameUpdatePayloadDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HandReadinessAnalysisDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.RoomUpdateEventDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.RoomUpdatePayloadDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.model.LeaveReasonDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.flow.network.dto.snapshot.toDto
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTileSnapshot
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.PlayerTileAreaSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.PlayerTileAreas
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyPayloadDto
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledNetworkDtos
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 驗證客戶端依桌子識別碼隔離快照，並正確更新玩家分析與公開牌面索引。 */
class ClientMahjongStateStoreTest {

    /** 登記內建規則的網路轉換集合。 */
    private val registries: NetworkDtoRegistries = DefaultNetworkDtoRegistries().apply {
        registerBundledNetworkDtos()
    }

    /** 驗證另一桌的對局更新不會覆蓋已保存的房間狀態。 */
    @Test
    fun `a game update for table B does not touch table A's already-stored lobby state`() {
        val store = ClientMahjongStateStore(registries)
        val tableAId = Uuid.random()
        val tableBId = Uuid.random()

        val occupancyA = TableOccupancyPayloadDto(tableId = tableAId.toString(), occupancy = TableOccupancyDto.ROOM, roomSnapshot = null, playingPlayerIds = emptyList(), playingAiPlayerIds = emptyList(), playingGameConfig = null, dimensionId = null, tableX = null, tableY = null, tableZ = null)
        store.apply(occupancyA)

        val playerB = FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile())
        val snapshotB = FakeTableStateFactory.create(id = tableBId, players = listOf(playerB), config = RiichiRuleConfig())
            .toSnapshot(visibleHandPlayerIds = emptySet())
        val gameUpdateB = GameUpdatePayloadDto(
            gameId = tableBId.toString(),
            actorId = playerB.id.toString(),
            action = GameAction.Draw.toDto(registries),
            snapshot = snapshotB.toDto(registries),
            revision = 1L,
            aiPlayerIds = emptyList(),
            historyMatchId = null,
        )
        store.apply(gameUpdateB)

        assertEquals(occupancyA, store.tableOccupancy(tableAId), "Table B's game update must not affect table A's lobby state")
        assertEquals(snapshotB, store.gameSnapshot(tableBId))
        assertNull(store.gameSnapshot(tableAId))
    }

    /** 真正移除桌子時，該桌的占用、快照與 managed tile 索引會一併移除，不留下 VACANT 假狀態。 */
    @Test
    fun `removing a table deletes its complete client state`() {
        val store = ClientMahjongStateStore(registries)
        val tableId = Uuid.random()
        val tile = IdentifiedTile(Uuid.random(), Tile.Honor.North)
        val player = FakeMahjongPlayerFactory.create(hand = Hand(lastDrawn = tile), discardPile = RiichiDiscardPile())
        val snapshot = FakeTableStateFactory.create(id = tableId, players = listOf(player), config = RiichiRuleConfig())
            .copy(publicTileEvidenceIds = setOf(tile.id))
            .toSnapshot(visibleHandPlayerIds = setOf(player.id))
        store.apply(TableOccupancyPayloadDto(tableId.toString(), TableOccupancyDto.GAME, null, listOf(player.id.toString()), emptyList(), null, null, null, null, null))
        store.applyGameSnapshot(tableId, snapshot, revision = 1L, aiPlayerIds = emptySet())

        store.removeTable(tableId)

        assertNull(store.tableOccupancy(tableId))
        assertNull(store.gameSnapshot(tableId))
        assertNull(store.findManagedTileSnapshot(tableId, tile.id))
    }

    /** 遊戲更新附帶的 AI 玩家清單會跟著快照一起保存，下一次更新會整份取代。 */
    @Test
    fun `game updates store and replace the ai player list alongside the snapshot`() {
        val store = ClientMahjongStateStore(registries)
        val tableId = Uuid.random()
        val human = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST, discardPile = RiichiDiscardPile())
        val ai = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH, discardPile = RiichiDiscardPile())
        val snapshot = FakeTableStateFactory.create(id = tableId, players = listOf(human, ai), config = RiichiRuleConfig())
            .toSnapshot(visibleHandPlayerIds = emptySet())

        store.apply(
            payload = GameUpdatePayloadDto(
                gameId = tableId.toString(),
                actorId = human.id.toString(),
                action = GameAction.Draw.toDto(registries),
                snapshot = snapshot.toDto(registries),
                revision = 1L,
                aiPlayerIds = listOf(ai.id.toString()),
                historyMatchId = null,
            ),
        )
        assertEquals(setOf(ai.id), store.gameAiPlayerIds(tableId))

        store.applyGameSnapshot(tableId, snapshot, revision = 1L, aiPlayerIds = emptySet())
        assertEquals(emptySet(), store.gameAiPlayerIds(tableId))
    }

    /** 驗證座位查詢只回傳玩家參與的桌子，不包含僅收到旁觀快照的桌子。 */
    @Test
    fun `findTableWhereSeated only matches the table the local player is actually a member of`() {
        val store = ClientMahjongStateStore(registries)
        val localPlayerId = Uuid.random()
        val seatedTableId = Uuid.random()
        val spectatedTableId = Uuid.random()

        store.applyRoomSnapshot(
            roomId = seatedTableId,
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
        )
        val otherPlayer = FakeMahjongPlayerFactory.create()
        store.applyGameSnapshot(
            gameId = spectatedTableId,
            snapshot = FakeTableStateFactory.create(id = spectatedTableId, players = listOf(otherPlayer), config = RiichiRuleConfig())
                .toSnapshot(visibleHandPlayerIds = emptySet()),
            revision = 1L,
            aiPlayerIds = emptySet(),
        )

        assertEquals(seatedTableId, store.findTableWhereSeated(localPlayerId))
    }

    /**
     * 解散事件附帶的是解散前的快照。保存它會讓畫面退回解散前的內容，因此這個事件必須清除已存的房間
     * 資料並把大廳狀態標為空桌。
     */
    @Test
    fun `a dissolved leave event clears the stored room instead of storing its stale snapshot`() {
        val store = ClientMahjongStateStore(registries)
        val tableId = Uuid.random()
        val hostId = Uuid.random()
        val memberId = Uuid.random()
        val snapshot = RoomSnapshot(
            id = tableId,
            hostId = hostId,
            gameConfig = GameConfig(RiichiRuleConfig()),
            playerIds = listOf(hostId, memberId),
            readyPlayerIds = emptyList(),
            aiPlayerIds = emptyList(),
            canStart = false,
            isHost = false,
            isInRoom = true,
        )
        store.apply(TableOccupancyPayloadDto(tableId.toString(), TableOccupancyDto.ROOM, snapshot.toDto(registries), playingPlayerIds = emptyList(), playingAiPlayerIds = emptyList(), playingGameConfig = null, dimensionId = null, tableX = null, tableY = null, tableZ = null))
        store.applyRoomSnapshot(tableId, snapshot)

        store.apply(
            payload = RoomUpdatePayloadDto(
                roomId = tableId.toString(),
                event = RoomUpdateEventDto.Leave(memberId.toString(), LeaveReasonDto.Dissolved),
                snapshot = snapshot.toDto(registries),
            ),
        )

        assertNull(store.roomSnapshot(tableId))
        assertEquals(TableOccupancyDto.VACANT, store.tableOccupancy(tableId)?.occupancy)
    }

    /** 房間已更新事件與其他房間事件一樣保存快照、切回房間並清除同桌的舊對局內容。 */
    @Test
    fun `a room updated event stores the room and clears the old game`() {
        val store = ClientMahjongStateStore(registries)
        val table = AnalysisTable()
        store.applyGameSnapshot(table.id, table.before, revision = 1L, aiPlayerIds = emptySet(), handReadinessAnalysis = analysisA)
        val snapshot = roomSnapshot(table.id, isInRoom = true)

        store.apply(RoomUpdatePayloadDto(roomId = table.id.toString(), event = RoomUpdateEventDto.Updated, snapshot = snapshot.toDto(registries)))

        assertEquals(snapshot, store.roomSnapshot(table.id))
        assertNull(store.gameSnapshot(table.id))
    }

    /** 離開者收到的最後房間內容照常保存，顯示自己已不在房內的房間。 */
    @Test
    fun `a departed member keeps the room view as a non-member`() {
        val store = ClientMahjongStateStore(registries)
        val tableId = Uuid.random()
        val snapshot = roomSnapshot(tableId, isInRoom = false)
        store.apply(occupancy(tableId, TableOccupancyDto.ROOM, roomSnapshot(tableId, isInRoom = true)))

        store.apply(
            payload = RoomUpdatePayloadDto(
                roomId = tableId.toString(),
                event = RoomUpdateEventDto.Leave(Uuid.random().toString(), LeaveReasonDto.Voluntary),
                snapshot = snapshot.toDto(registries),
            ),
        )

        assertEquals(false, store.roomSnapshot(tableId)?.isInRoom)
        assertEquals(TableOccupancyDto.ROOM, store.tableOccupancy(tableId)?.occupancy)
    }

    /** 解散後的清除與空桌占用回覆不論先後抵達，都不保留舊房間。 */
    @Test
    fun `a cleared venue and a vacant reply leave no stale room in either order`() {
        listOf(true, false).forEach { clearedFirst ->
            val store = ClientMahjongStateStore(registries)
            val tableId = Uuid.random()
            val room = roomSnapshot(tableId, isInRoom = true)
            store.apply(occupancy(tableId, TableOccupancyDto.ROOM, room))
            store.applyRoomSnapshot(tableId, room)
            val vacant = occupancy(tableId, TableOccupancyDto.VACANT, null)

            if (clearedFirst) {
                store.applySnapshotCleared(tableId)
                store.apply(vacant)
            } else {
                store.apply(vacant)
                store.applySnapshotCleared(tableId)
            }

            assertNull(store.roomSnapshot(tableId), "clearedFirst=$clearedFirst")
            assertEquals(TableOccupancyDto.VACANT, store.tableOccupancy(tableId)?.occupancy, "clearedFirst=$clearedFirst")
        }
    }

    /**
     * 建立桌級占用封包。
     *
     * @param tableId 桌子。
     * @param occupancy 占用狀態。
     * @param room 內嵌的房間快照。
     * @return 占用封包。
     */
    private fun occupancy(tableId: Uuid, occupancy: TableOccupancyDto, room: RoomSnapshot?) = TableOccupancyPayloadDto(
        tableId = tableId.toString(),
        occupancy = occupancy,
        roomSnapshot = room?.toDto(registries),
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

    /** 動作更新帶來較新版本的桌況後，舊版本的分析不再回報；同一版本的主動同步快照抵達後改回報新分析。 */
    @Test
    fun `hand analysis is withheld after a newer game update`() {
        val store = ClientMahjongStateStore(registries)
        val table = AnalysisTable()
        store.applyGameSnapshot(table.id, table.before, revision = 1L, aiPlayerIds = emptySet(), handReadinessAnalysis = analysisA)

        store.apply(gameUpdate(table.id, table.player.id, table.afterOwnDraw, revision = 2L))

        assertNull(store.handReadinessAnalysis(table.id), "An analysis of an earlier revision must not be reported")
        assertEquals(table.afterOwnDraw, store.gameSnapshot(table.id))

        store.applyGameSnapshot(table.id, table.afterOwnDraw, revision = 2L, aiPlayerIds = emptySet(), handReadinessAnalysis = analysisB)

        assertEquals(analysisB, store.handReadinessAnalysis(table.id))
    }

    /**
     * 補登本局結算時桌況不變而版本前進：較新版本的動作更新先到就不再回報舊分析，晚到的舊版本同步不會恢復它，
     * 之後同版本、不帶分析的同步也維持沒有分析。
     */
    @Test
    fun `a settlement on the same table withholds the earlier analysis`() {
        val store = ClientMahjongStateStore(registries)
        val table = AnalysisTable()
        store.applyGameSnapshot(table.id, table.before, revision = 1L, aiPlayerIds = emptySet(), handReadinessAnalysis = analysisA)
        assertEquals(analysisA, store.handReadinessAnalysis(table.id))

        store.apply(gameUpdate(table.id, table.player.id, table.before, revision = 2L))
        assertNull(store.handReadinessAnalysis(table.id), "A newer update on the same table must withhold the earlier analysis")

        store.applyGameSnapshot(table.id, table.before, revision = 1L, aiPlayerIds = emptySet(), handReadinessAnalysis = analysisA)
        assertNull(store.handReadinessAnalysis(table.id), "A late snapshot of the earlier revision must not restore the analysis")

        store.applyGameSnapshot(table.id, table.before, revision = 2L, aiPlayerIds = emptySet(), handReadinessAnalysis = null)
        assertNull(store.handReadinessAnalysis(table.id))
        assertEquals(table.before, store.gameSnapshot(table.id))
    }

    /** 別家的動作讓版本前進時，本人手牌沒變也不再回報依舊版本算出的剩餘張數。 */
    @Test
    fun `hand analysis is withheld after another player's action`() {
        val store = ClientMahjongStateStore(registries)
        val table = AnalysisTable()
        store.applyGameSnapshot(table.id, table.before, revision = 1L, aiPlayerIds = emptySet(), handReadinessAnalysis = analysisA)

        store.apply(gameUpdate(table.id, table.opponent.id, table.afterOpponentDraw, revision = 2L))

        assertNull(store.handReadinessAnalysis(table.id))
    }

    /** 主動同步快照先於同一版本的動作更新抵達時，動作更新不會讓已是最新的分析消失。 */
    @Test
    fun `hand analysis that arrives before the matching game update stays reported`() {
        val store = ClientMahjongStateStore(registries)
        val table = AnalysisTable()
        store.applyGameSnapshot(table.id, table.before, revision = 1L, aiPlayerIds = emptySet(), handReadinessAnalysis = analysisA)
        store.applyGameSnapshot(table.id, table.afterOwnDraw, revision = 2L, aiPlayerIds = emptySet(), handReadinessAnalysis = analysisB)

        store.apply(gameUpdate(table.id, table.player.id, table.afterOwnDraw, revision = 2L))

        assertEquals(analysisB, store.handReadinessAnalysis(table.id))
    }

    /**
     * 分析以版本配對，不比較桌況內容。同一版本的動作更新各自解碼出內容不同的實例（例如擴充設定沒有值相等）時，分析仍然回報。
     */
    @Test
    fun `hand analysis pairs by revision rather than by snapshot content`() {
        val store = ClientMahjongStateStore(registries)
        val table = AnalysisTable()
        store.applyGameSnapshot(table.id, table.afterOwnDraw, revision = 2L, aiPlayerIds = emptySet(), handReadinessAnalysis = analysisB)

        store.apply(gameUpdate(table.id, table.player.id, table.afterOpponentDraw, revision = 2L))

        assertEquals(analysisB, store.handReadinessAnalysis(table.id))
    }

    /** 較舊版本的動作更新晚到時，不覆蓋已收到的較新桌況，分析照常回報。 */
    @Test
    fun `an older game update does not replace a newer snapshot`() {
        val store = ClientMahjongStateStore(registries)
        val table = AnalysisTable()
        store.applyGameSnapshot(table.id, table.afterOwnDraw, revision = 3L, aiPlayerIds = emptySet(), handReadinessAnalysis = analysisB)

        store.apply(gameUpdate(table.id, table.opponent.id, table.before, revision = 2L))
        store.applyGameSnapshot(table.id, table.before, revision = 1L, aiPlayerIds = emptySet(), handReadinessAnalysis = analysisA)

        assertEquals(table.afterOwnDraw, store.gameSnapshot(table.id))
        assertEquals(analysisB, store.handReadinessAnalysis(table.id))
    }

    /** 回到等待室後清除版本，下一場對局從較小的版本開始也照常套用。 */
    @Test
    fun `returning to the room forgets the game revision`() {
        val store = ClientMahjongStateStore(registries)
        val table = AnalysisTable()
        store.applyGameSnapshot(table.id, table.afterOwnDraw, revision = 5L, aiPlayerIds = emptySet())

        store.applySnapshotCleared(table.id)
        store.applyGameSnapshot(table.id, table.before, revision = 1L, aiPlayerIds = emptySet())

        assertEquals(table.before, store.gameSnapshot(table.id))
    }

    /** 主動同步快照不帶分析時清除已保存的分析，之後的動作更新不會讓舊分析重新出現。 */
    @Test
    fun `a game snapshot without analysis clears the stored analysis`() {
        val store = ClientMahjongStateStore(registries)
        val table = AnalysisTable()
        store.applyGameSnapshot(table.id, table.before, revision = 1L, aiPlayerIds = emptySet(), handReadinessAnalysis = analysisA)

        store.applyGameSnapshot(table.id, table.before, revision = 1L, aiPlayerIds = emptySet(), handReadinessAnalysis = null)
        store.apply(gameUpdate(table.id, table.player.id, table.before, revision = 1L))

        assertNull(store.handReadinessAnalysis(table.id))
    }

    /** 移出手牌、公開擺在桌上的牌也查得到牌面，不會畫成未知牌。 */
    @Test
    fun `managed tile index resolves set aside tiles`() {
        val store = ClientMahjongStateStore(registries)
        val tableId = Uuid.random()
        val north = IdentifiedTile(Uuid.random(), Tile.Honor.North)
        val player = FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile()).copy(
            tileAreas = PlayerTileAreas.EMPTY.withArea(RiichiPlayerTileAreaIds.NORTH, listOf(north)),
        )
        val snapshot = FakeTableStateFactory.create(id = tableId, players = listOf(player), config = RiichiRuleConfig())
            .toSnapshot(visibleHandPlayerIds = emptySet())

        store.applyGameSnapshot(tableId, snapshot, revision = 1L, aiPlayerIds = emptySet(), handReadinessAnalysis = null)

        assertEquals(Tile.Honor.North, store.findManagedTileSnapshot(tableId, north.id)?.tile)
    }

    /** 移出區不代表牌面必定公開，客戶端不得自行補出已被伺服器隱藏的牌面。 */
    @Test
    fun `managed tile index keeps cropped set aside faces unknown`() {
        val store = ClientMahjongStateStore(registries)
        val tableId = Uuid.random()
        val tileId = Uuid.random()
        val player = FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile())
        val original = FakeTableStateFactory.create(id = tableId, players = listOf(player), config = RiichiRuleConfig())
            .toSnapshot(visibleHandPlayerIds = emptySet())
        val snapshot = original.copy(
            players = original.players.map {
                it.copy(tileAreas = listOf(PlayerTileAreaSnapshot("test:private_area", listOf(IdentifiedTileSnapshot(tileId, face = null)))))
            },
        )
        store.applyGameSnapshot(tableId, snapshot, revision = 1L, aiPlayerIds = emptySet(), handReadinessAnalysis = null)

        val indexed = assertNotNull(store.findManagedTileSnapshot(tableId, tileId))
        assertNull(indexed.face)
    }

    /** 已公開但仍在手牌中的牌對其他觀察者是隱藏的手牌，查表時以公開牌面為準。 */
    @Test
    fun `managed tile index reveals revealed hand tiles`() {
        val store = ClientMahjongStateStore(registries)
        val tableId = Uuid.random()
        val north = IdentifiedTile(Uuid.random(), Tile.Honor.North)
        val puller = FakeMahjongPlayerFactory.create(hand = Hand(lastDrawn = north), discardPile = RiichiDiscardPile())
        val observer = FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile())
        val snapshot = FakeTableStateFactory.create(id = tableId, players = listOf(puller, observer), config = RiichiRuleConfig())
            .copy(publicTileEvidenceIds = setOf(north.id))
            .toSnapshot(visibleHandPlayerIds = setOf(observer.id))

        store.applyGameSnapshot(tableId, snapshot, revision = 1L, aiPlayerIds = emptySet(), handReadinessAnalysis = null)

        assertEquals(Tile.Honor.North, store.findManagedTileSnapshot(tableId, north.id)?.tile)
    }

    /** 依舊桌況算出的手牌分析。 */
    private val analysisA = HandReadinessAnalysisDto("mahjongcraft:riichi", emptyList(), statusIndicatorId = "test:before")

    /** 依新桌況算出的手牌分析。 */
    private val analysisB = HandReadinessAnalysisDto("mahjongcraft:riichi", emptyList(), statusIndicatorId = "test:after")

    /**
     * 分析測試共用的兩人桌況。各份快照都從同一張桌子只改要測的部分，牌山不變。
     */
    private class AnalysisTable {
        /** 看得到自己手牌的玩家。 */
        val player = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST, discardPile = RiichiDiscardPile())

        /** 另一位玩家。 */
        val opponent = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH, discardPile = RiichiDiscardPile())

        /** 共用的權威桌況。 */
        private val base = FakeTableStateFactory.create(players = listOf(player, opponent), config = RiichiRuleConfig())

        /** 從共用牌山摸出的下一張牌與摸牌後的牌山。 */
        private val draw = base.tileWall.draw()

        /** 摸出的那張牌。 */
        private val drawnTile = checkNotNull(draw.tile)

        /** 桌子 UUID。 */
        val id: Uuid = base.id

        /** 變動前的快照。 */
        val before: TableStateSnapshot = view(base)

        /** 本人從同一副牌山摸進一張牌後的快照。 */
        val afterOwnDraw: TableStateSnapshot = view(
            state = base.copy(
                players = base.players.map { if (it.id == player.id) it.copy(hand = Hand(lastDrawn = drawnTile)) else it },
                tileWall = draw.wall,
                turnPhase = TurnPhase.AwaitingAction,
            ),
        )

        /** 輪到別家、別家從同一副牌山摸進一張牌，本人手牌不變的快照。 */
        val afterOpponentDraw: TableStateSnapshot = view(
            state = base.copy(
                players = base.players.map { if (it.id == opponent.id) it.copy(hand = Hand(lastDrawn = drawnTile)) else it },
                tileWall = draw.wall,
                currentPlayerIndex = base.players.indexOfFirst { it.id == opponent.id },
                turnPhase = TurnPhase.AwaitingAction,
            ),
        )

        /**
         * 以本人的視角裁切桌況。
         *
         * @param state 權威桌況。
         * @return 只公開本人手牌的快照。
         */
        private fun view(state: TableState): TableStateSnapshot = state.toSnapshot(visibleHandPlayerIds = setOf(player.id))
    }

    /**
     * 建立帶 [snapshot] 的摸牌動作更新。
     *
     * @param tableId 桌子 UUID。
     * @param actorId 動作執行者。
     * @param snapshot 動作完成後的快照。
     * @param revision 快照的權威對局版本。
     * @return 動作更新 payload。
     */
    private fun gameUpdate(tableId: Uuid, actorId: Uuid, snapshot: TableStateSnapshot, revision: Long) = GameUpdatePayloadDto(
        gameId = tableId.toString(),
        actorId = actorId.toString(),
        action = GameAction.Draw.toDto(registries),
        snapshot = snapshot.toDto(registries),
        revision = revision,
        aiPlayerIds = emptyList(),
        historyMatchId = null,
    )
}
