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
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.PlayerTileAreaSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.PlayerTileAreas
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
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
        store.applyGameSnapshot(tableId, snapshot, emptySet())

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
                aiPlayerIds = listOf(ai.id.toString()),
                historyMatchId = null,
            ),
        )
        assertEquals(setOf(ai.id), store.gameAiPlayerIds(tableId))

        store.applyGameSnapshot(tableId, snapshot, aiPlayerIds = emptySet())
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

    /** 動作更新換掉本人手牌後，舊手牌的分析不再回報；對應的主動同步快照抵達後改回報新分析。 */
    @Test
    fun `hand analysis is withheld after a game update changes the local hand`() {
        val store = ClientMahjongStateStore(registries)
        val tableId = Uuid.random()
        val player = FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile())
        val before = analysisTestSnapshot(tableId, listOf(player), visiblePlayerId = player.id)
        val after = analysisTestSnapshot(
            tableId = tableId,
            players = listOf(player.copy(hand = Hand(lastDrawn = IdentifiedTile(Uuid.random(), Tile.Honor.North)))),
            visiblePlayerId = player.id,
        )
        store.applyGameSnapshot(tableId, before, aiPlayerIds = emptySet(), handReadinessAnalysis = analysisA)

        store.apply(gameUpdate(tableId, player.id, after))

        assertNull(store.handReadinessAnalysis(tableId), "An analysis of the previous hand must not be reported")
        assertEquals(after, store.gameSnapshot(tableId))

        store.applyGameSnapshot(tableId, after, aiPlayerIds = emptySet(), handReadinessAnalysis = analysisB)

        assertEquals(analysisB, store.handReadinessAnalysis(tableId))
    }

    /** 別家的動作只改變桌況、本人手牌不變時，依舊桌況算出的剩餘張數同樣不再回報。 */
    @Test
    fun `hand analysis is withheld after another player's action changes the table`() {
        val store = ClientMahjongStateStore(registries)
        val tableId = Uuid.random()
        val player = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST, discardPile = RiichiDiscardPile())
        val opponent = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH, discardPile = RiichiDiscardPile())
        val before = analysisTestSnapshot(tableId, listOf(player, opponent), visiblePlayerId = player.id)
        val opponentDrew = opponent.copy(hand = Hand(lastDrawn = IdentifiedTile(Uuid.random(), Tile.Honor.North)))
        val after = analysisTestSnapshot(tableId, listOf(player, opponentDrew), visiblePlayerId = player.id)
        store.applyGameSnapshot(tableId, before, aiPlayerIds = emptySet(), handReadinessAnalysis = analysisA)

        store.apply(gameUpdate(tableId, opponent.id, after))

        assertNull(store.handReadinessAnalysis(tableId))
    }

    /** 主動同步快照先於同一份桌況的動作更新抵達時，動作更新不會讓已是最新的分析消失。 */
    @Test
    fun `hand analysis that arrives before the matching game update stays reported`() {
        val store = ClientMahjongStateStore(registries)
        val tableId = Uuid.random()
        val player = FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile())
        val before = analysisTestSnapshot(tableId, listOf(player), visiblePlayerId = player.id)
        val after = analysisTestSnapshot(
            tableId = tableId,
            players = listOf(player.copy(hand = Hand(lastDrawn = IdentifiedTile(Uuid.random(), Tile.Honor.North)))),
            visiblePlayerId = player.id,
        )
        store.applyGameSnapshot(tableId, before, aiPlayerIds = emptySet(), handReadinessAnalysis = analysisA)
        store.applyGameSnapshot(tableId, after, aiPlayerIds = emptySet(), handReadinessAnalysis = analysisB)

        store.apply(gameUpdate(tableId, player.id, after))

        assertEquals(analysisB, store.handReadinessAnalysis(tableId))
    }

    /** 主動同步快照不帶分析時清除已保存的分析，之後的動作更新不會讓舊分析重新出現。 */
    @Test
    fun `a game snapshot without analysis clears the stored analysis`() {
        val store = ClientMahjongStateStore(registries)
        val tableId = Uuid.random()
        val player = FakeMahjongPlayerFactory.create(discardPile = RiichiDiscardPile())
        val snapshot = analysisTestSnapshot(tableId, listOf(player), visiblePlayerId = player.id)
        store.applyGameSnapshot(tableId, snapshot, aiPlayerIds = emptySet(), handReadinessAnalysis = analysisA)

        store.applyGameSnapshot(tableId, snapshot, aiPlayerIds = emptySet(), handReadinessAnalysis = null)
        store.apply(gameUpdate(tableId, player.id, snapshot))

        assertNull(store.handReadinessAnalysis(tableId))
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

        store.applyGameSnapshot(tableId, snapshot, aiPlayerIds = emptySet(), handReadinessAnalysis = null)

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
        store.applyGameSnapshot(tableId, snapshot, aiPlayerIds = emptySet(), handReadinessAnalysis = null)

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

        store.applyGameSnapshot(tableId, snapshot, aiPlayerIds = emptySet(), handReadinessAnalysis = null)

        assertEquals(Tile.Honor.North, store.findManagedTileSnapshot(tableId, north.id)?.tile)
    }

    /** 依舊桌況算出的手牌分析。 */
    private val analysisA = HandReadinessAnalysisDto("mahjongcraft:riichi", emptyList(), statusIndicatorId = "test:before")

    /** 依新桌況算出的手牌分析。 */
    private val analysisB = HandReadinessAnalysisDto("mahjongcraft:riichi", emptyList(), statusIndicatorId = "test:after")

    /**
     * 建立只公開 [visiblePlayerId] 手牌的對局快照。
     *
     * @param tableId 桌子 UUID。
     * @param players 對局玩家。
     * @param visiblePlayerId 看得到自己手牌的玩家。
     * @return 依該玩家視角裁切的快照。
     */
    private fun analysisTestSnapshot(tableId: Uuid, players: List<MahjongPlayer>, visiblePlayerId: Uuid) = FakeTableStateFactory.create(id = tableId, players = players, config = RiichiRuleConfig())
        .toSnapshot(visibleHandPlayerIds = setOf(visiblePlayerId))

    /**
     * 建立帶 [snapshot] 的摸牌動作更新。
     *
     * @param tableId 桌子 UUID。
     * @param actorId 動作執行者。
     * @param snapshot 動作完成後的快照。
     * @return 動作更新 payload。
     */
    private fun gameUpdate(tableId: Uuid, actorId: Uuid, snapshot: TableStateSnapshot) = GameUpdatePayloadDto(
        gameId = tableId.toString(),
        actorId = actorId.toString(),
        action = GameAction.Draw.toDto(registries),
        snapshot = snapshot.toDto(registries),
        aiPlayerIds = emptyList(),
        historyMatchId = null,
    )
}
