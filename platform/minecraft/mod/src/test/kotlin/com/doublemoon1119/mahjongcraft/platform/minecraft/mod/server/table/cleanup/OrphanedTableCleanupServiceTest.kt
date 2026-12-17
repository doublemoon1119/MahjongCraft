package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.result.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.event.v0.MinecraftMatchAbortReasonIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.OrphanedTablePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TablePropRestoreDebts
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.testServerSessionAuthority
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [OrphanedTableCleanupService] 的政策、場地歸屬與 revision 測試。 */
class OrphanedTableCleanupServiceTest {
    /** REMOVE_ALL 應移除 Room、membership 與位置；移除通知只給追蹤者與房間中的真人。 */
    @Test
    fun `test remove all clears room and derived state`() = runTest {
        val fixture = Fixture(OrphanedTablePolicy.REMOVE_ALL)
        val playerId = Uuid.random()
        val room = Room(
            id = fixture.tableId,
            hostId = playerId,
            gameConfig = GameConfig(FakeMahjongRuleConfig()),
            playerIds = listOf(playerId),
        )
        fixture.roomRepository.setRoom(room)
        fixture.memberships.claim(playerId, fixture.tableId)
        val trackingObserverId = Uuid.random()
        fixture.removalNotifier.trackingObserverIds = setOf(trackingObserverId)

        val result = fixture.service.cleanupMissing(fixture.entry)

        assertEquals(OrphanedTableCleanupResult.REMOVED_ROOM, result)
        assertNull(fixture.roomRepository.getRoom(fixture.tableId))
        assertEquals(emptyList(), fixture.presentation.getRemovedMatchClears(fixture.tableId))
        assertNull(fixture.memberships.getVenueId(playerId))
        assertNull(fixture.locations.get(fixture.tableId))
        assertEquals(
            expected = setOf(trackingObserverId, playerId),
            actual = fixture.removalNotifier.completedObserverIds.single(),
            message = "only trackers and the removed room's humans are notified",
        )
    }

    /** KEEP_AND_WARN 應保留進行中的 Game、membership 與位置。 */
    @Test
    fun `test keep and warn retains game and location`() = runTest {
        val fixture = Fixture(OrphanedTablePolicy.KEEP_AND_WARN)
        val player = FakeMahjongPlayerFactory.create()
        val game = FakeTableStateFactory.create(id = fixture.tableId, players = listOf(player))
        fixture.gameRepository.setTableState(game)
        fixture.memberships.claim(player.id, fixture.tableId)

        val result = fixture.service.cleanupMissing(fixture.entry)

        assertEquals(OrphanedTableCleanupResult.RETAINED, result)
        assertNotNull(fixture.gameRepository.getTableState(fixture.tableId))
        assertEquals(fixture.tableId, fixture.memberships.getVenueId(player.id))
        assertNotNull(fixture.locations.get(fixture.tableId))
    }

    /** 位置刪除時還清這張桌子欠的桌面物件重擺；保留位置時債務也保留。 */
    @Test
    fun `test removing the location settles the table prop restore debt`() = runTest {
        val kept = Fixture(OrphanedTablePolicy.KEEP_AND_WARN)
        kept.gameRepository.setTableState(FakeTableStateFactory.create(id = kept.tableId))
        kept.restoreDebts.owe(kept.tableId, Uuid.random())
        val removed = Fixture(OrphanedTablePolicy.REMOVE_ALL)
        removed.restoreDebts.owe(removed.tableId, Uuid.random())

        assertEquals(OrphanedTableCleanupResult.RETAINED, kept.service.cleanupMissing(kept.entry))
        assertEquals(OrphanedTableCleanupResult.REMOVED_LOCATION, removed.service.cleanupMissing(removed.entry))

        assertTrue(kept.restoreDebts.hasDebt())
        assertFalse(removed.restoreDebts.hasDebt())
    }

    /** REMOVE_WAITING_ROOM 不得移除進行中的 Game。 */
    @Test
    fun `test remove waiting room retains game`() = runTest {
        val fixture = Fixture(OrphanedTablePolicy.REMOVE_WAITING_ROOM)
        val game = FakeTableStateFactory.create(id = fixture.tableId)
        fixture.gameRepository.setTableState(game)

        val result = fixture.service.cleanupMissing(fixture.entry)

        assertEquals(OrphanedTableCleanupResult.RETAINED, result)
        assertNotNull(fixture.gameRepository.getTableState(fixture.tableId))
        assertNotNull(fixture.locations.get(fixture.tableId))
    }

    /** REMOVE_WAITING_ROOM 應移除等待中的 Room。 */
    @Test
    fun `test remove waiting room clears room`() = runTest {
        val fixture = Fixture(OrphanedTablePolicy.REMOVE_WAITING_ROOM)
        val room = Room(fixture.tableId, Uuid.random(), GameConfig(FakeMahjongRuleConfig()))
        fixture.roomRepository.setRoom(room)

        val result = fixture.service.cleanupMissing(fixture.entry)

        assertEquals(OrphanedTableCleanupResult.REMOVED_ROOM, result)
        assertNull(fixture.roomRepository.getRoom(fixture.tableId))
        assertNull(fixture.locations.get(fixture.tableId))
    }

    /** 玩家已獲准破壞時應略過 KEEP_AND_WARN 並移除 Game。 */
    @Test
    fun `test player break overrides orphan retention policy`() = runTest {
        val fixture = Fixture(OrphanedTablePolicy.KEEP_AND_WARN)
        fixture.gameRepository.setTableState(FakeTableStateFactory.create(id = fixture.tableId))
        fixture.captureCommittedFacts()

        val result = fixture.service.cleanupPlayerBroken(fixture.entry)

        assertEquals(OrphanedTableCleanupResult.REMOVED_GAME, result)
        assertNull(fixture.gameRepository.getTableState(fixture.tableId))
        assertNull(fixture.locations.get(fixture.tableId))
        assertEquals(
            expected = listOf(HistoryFact.MatchAborted(MinecraftMatchAbortReasonIds.TABLE_BROKEN_BY_PLAYER)),
            actual = fixture.committedFacts.single().facts.map { it.fact },
        )
    }

    /** 缺失桌子移除未完成對局時，應在同一交易提交一次中途終止事實；清桌在仍持有場地時交出，同一場地排隊的寫入等到之後。 */
    @Test
    fun `test missing table emits one aborted fact for unfinished game`() = runTest {
        val fixture = Fixture(OrphanedTablePolicy.REMOVE_ALL, recordHistory = true)
        val game = FakeTableStateFactory.create(id = fixture.tableId).let { tableState ->
            Game(
                tableState = tableState,
                flowConfig = GameFlowConfig(),
            )
        }
        fixture.gameRepository.updateGame(
            gameId = fixture.tableId,
            history = { _, _, _ ->
                listOf(HistoryEventDraft(null, HistoryFact.MatchStarted(game.tableState, game.flowConfig, emptyMap())))
            },
        ) { game to Unit }
        fixture.captureCommittedFacts()
        var writer: Job? = null
        fixture.presentation.onRemovedMatchCleared = {
            val queued = launch(start = CoroutineStart.UNDISPATCHED) { fixture.gameRepository.updateGame(fixture.tableId) { it to Unit } }
            assertTrue(queued.isActive, "The clear is submitted while the cleanup still holds the venue")
            writer = queued
        }

        val result = fixture.service.cleanupMissing(fixture.entry)
        checkNotNull(writer).join()

        assertEquals(OrphanedTableCleanupResult.REMOVED_GAME, result)
        assertEquals(1, fixture.committedFacts.size)
        assertEquals(
            expected = HistoryFact.MatchAborted(MinecraftMatchAbortReasonIds.TABLE_MISSING),
            actual = fixture.committedFacts.single().facts.single().fact,
        )
        assertEquals(fixture.tableId, fixture.committedFacts.single().venueId)
        val recording = fixture.store.snapshot().historyRecordingState
        assertEquals(
            expected = listOf(HistoryFact.MatchStarted(game.tableState, game.flowConfig, emptyMap()), HistoryFact.MatchAborted(MinecraftMatchAbortReasonIds.TABLE_MISSING)),
            actual = recording.pendingEvents.map { it.fact },
        )
        assertEquals(false, recording.terminalByMatchId[game.matchId]?.completed)
        assertEquals(listOf(game.matchId), fixture.presentation.getRemovedMatchClears(fixture.tableId))
    }

    /** 移除對局之後才發現請求過期（membership 釋放失敗）時，被移除的那一場仍恰好交出一次清除。 */
    @Test
    fun `test a removed game is handed to cleanup even when a later step fails`() = runTest {
        val fixture = Fixture(OrphanedTablePolicy.REMOVE_ALL)
        val tableState = FakeTableStateFactory.create(id = fixture.tableId)
        fixture.gameRepository.setTableState(tableState)
        val matchId = checkNotNull(fixture.gameRepository.getGame(fixture.tableId)).matchId
        val playerId = tableState.players.first().id
        fixture.memberships.claim(playerId, fixture.tableId)
        fixture.memberships.releaseFailure = IllegalStateException("test membership release failure")

        assertFailsWith<IllegalStateException> { fixture.service.cleanupMissing(fixture.entry) }

        assertNull(fixture.gameRepository.getGame(fixture.tableId))
        assertEquals(listOf(matchId), fixture.presentation.getRemovedMatchClears(fixture.tableId))
    }

    /** 移除對局時清桌丟出一般失敗、取消或嚴重錯誤：對局已移除，失敗原樣丟出，位置、成員與移除通知都不處理。 */
    @Test
    fun `test a failed table clear is thrown before the location is removed`() = runTest {
        listOf(IllegalStateException("test clear failure"), CancellationException("test clear cancelled"), TableClearFatalError()).forEach { clearFailure ->
            val fixture = Fixture(OrphanedTablePolicy.REMOVE_ALL, clearFailure = clearFailure)
            val tableState = FakeTableStateFactory.create(id = fixture.tableId)
            fixture.gameRepository.setTableState(tableState)
            val playerId = tableState.players.first().id
            fixture.memberships.claim(playerId, fixture.tableId)

            val thrown = assertFailsWith<Throwable> { fixture.service.cleanupMissing(fixture.entry) }

            assertEquals(clearFailure::class, thrown::class)
            assertEquals(clearFailure.message, thrown.message)
            assertNull(fixture.gameRepository.getGame(fixture.tableId))
            assertSame(fixture.entry, fixture.locations.get(fixture.tableId))
            assertEquals(fixture.tableId, fixture.memberships.getVenueId(playerId))
            assertTrue(fixture.removalNotifier.begunTableIds.isEmpty())
        }
    }

    /** 測試用的嚴重錯誤，不屬於可隔離的失敗。 */
    private class TableClearFatalError : Error("test clear fatal error")

    /** 清理已正常結束的對局時，不得重複產生中途終止事實。 */
    @Test
    fun `test cleanup of completed game does not emit aborted fact`() = runTest {
        val fixture = Fixture(OrphanedTablePolicy.REMOVE_ALL)
        fixture.gameRepository.setTableState(FakeTableStateFactory.create(id = fixture.tableId))
        fixture.gameRepository.updateGame(fixture.tableId) { game -> checkNotNull(game).copy(isMatchOver = true) to Unit }
        fixture.captureCommittedFacts()

        val result = fixture.service.cleanupMissing(fixture.entry)

        assertEquals(OrphanedTableCleanupResult.REMOVED_GAME, result)
        assertEquals(emptyList(), fixture.committedFacts)
    }

    /** 過期的位置項目不得清除已移動桌子的狀態。 */
    @Test
    fun `test stale entry does not remove moved table`() = runTest {
        val fixture = Fixture(OrphanedTablePolicy.REMOVE_ALL)
        val oldEntry = fixture.entry
        fixture.locations.put(fixture.tableId, TableLocation("minecraft:overworld", 32, 64, 0))
        val room = Room(fixture.tableId, Uuid.random(), GameConfig(FakeMahjongRuleConfig()))
        fixture.roomRepository.setRoom(room)

        val result = fixture.service.cleanupMissing(oldEntry)

        assertEquals(OrphanedTableCleanupResult.STALE_REQUEST, result)
        assertNotNull(fixture.roomRepository.getRoom(fixture.tableId))
        assertNotNull(fixture.locations.get(fixture.tableId))
    }

    /** 後續缺失桌子清理應讀取熱重載後的政策。 */
    @Test
    fun `test cleanup uses replaced config`() = runTest {
        val fixture = Fixture(OrphanedTablePolicy.KEEP_AND_WARN)
        fixture.roomRepository.setRoom(
            room = Room(fixture.tableId, Uuid.random(), GameConfig(FakeMahjongRuleConfig())),
        )
        fixture.configState.replace(MinecraftServerConfig(orphanedTablePolicy = OrphanedTablePolicy.REMOVE_ALL))

        val result = fixture.service.cleanupMissing(fixture.entry)

        assertEquals(OrphanedTableCleanupResult.REMOVED_ROOM, result)
    }

    /** 清理進行中對局時，一次通知追蹤者與座位上的真人，並釋放真人的 membership。 */
    @Test
    fun `test removal notification includes trackers and seated humans`() = runTest {
        val fixture = Fixture(OrphanedTablePolicy.REMOVE_ALL)
        val player = FakeMahjongPlayerFactory.create()
        val trackingObserver = Uuid.random()
        val game = FakeTableStateFactory.create(id = fixture.tableId, players = listOf(player))
        fixture.gameRepository.setTableState(game)
        fixture.memberships.claim(player.id, fixture.tableId)
        fixture.removalNotifier.trackingObserverIds = setOf(trackingObserver)

        val result = fixture.service.cleanupPlayerBroken(fixture.entry)

        assertEquals(OrphanedTableCleanupResult.REMOVED_GAME, result)
        assertEquals(1, fixture.removalNotifier.completed.size)
        assertEquals(
            expected = setOf(trackingObserver, player.id),
            actual = fixture.removalNotifier.completedObserverIds.single(),
        )
        assertNull(fixture.memberships.getVenueId(player.id))
    }

    /** 沒有 Room／Game 時仍應通知已追蹤原位置的觀察者。 */
    @Test
    fun `test location only removal still notifies tracking observers`() = runTest {
        val fixture = Fixture(OrphanedTablePolicy.REMOVE_ALL)
        val trackingObserver = Uuid.random()
        fixture.removalNotifier.trackingObserverIds = setOf(trackingObserver)

        val result = fixture.service.cleanupMissing(fixture.entry)

        assertEquals(OrphanedTableCleanupResult.REMOVED_LOCATION, result)
        assertEquals(1, fixture.removalNotifier.completed.size)
        assertEquals(setOf(trackingObserver), fixture.removalNotifier.completedObserverIds.single())
    }

    /** 保留政策不得開始或完成桌子移除通知。 */
    @Test
    fun `test retained cleanup does not notify`() = runTest {
        val fixture = Fixture(OrphanedTablePolicy.KEEP_AND_WARN)
        fixture.gameRepository.setTableState(FakeTableStateFactory.create(id = fixture.tableId))

        val result = fixture.service.cleanupMissing(fixture.entry)

        assertEquals(OrphanedTableCleanupResult.RETAINED, result)
        assertTrue(fixture.removalNotifier.begunTableIds.isEmpty())
        assertTrue(fixture.removalNotifier.completed.isEmpty())
    }

    /** 同一個位置只能完成一次通知。第二次清理會因位置已消失而失效。 */
    @Test
    fun `test duplicate cleanup notifies only once`() = runTest {
        val fixture = Fixture(OrphanedTablePolicy.REMOVE_ALL)

        assertEquals(
            expected = OrphanedTableCleanupResult.REMOVED_LOCATION,
            actual = fixture.service.cleanupMissing(fixture.entry),
        )
        assertEquals(
            expected = OrphanedTableCleanupResult.STALE_REQUEST,
            actual = fixture.service.cleanupMissing(fixture.entry),
        )
        assertEquals(1, fixture.removalNotifier.completed.size)
    }

    /** 捕捉通知後位置被同 revision 重新建立時，也不得清理新位置。 */
    @Test
    fun `test location replaced after capture is stale`() = runTest {
        val fixture = Fixture(OrphanedTablePolicy.REMOVE_ALL)
        fixture.removalNotifier.onCaptured = {
            fixture.locations.remove(fixture.tableId, fixture.entry.revision)
            fixture.locations.put(fixture.tableId, TableLocation("minecraft:overworld", 8, 64, 8))
        }

        val result = fixture.service.cleanupMissing(fixture.entry)

        assertEquals(OrphanedTableCleanupResult.STALE_REQUEST, result)
        assertTrue(fixture.removalNotifier.completed.isEmpty())
        assertNotNull(fixture.locations.get(fixture.tableId))
    }

    /** 同一桌移除後在原位置重新登記時，revision 從頭計算而與舊項目相同，舊請求仍不得清理新來源。 */
    @Test
    fun `test re-registration with equal revision is stale`() = runTest {
        val fixture = Fixture(OrphanedTablePolicy.REMOVE_ALL)
        val oldEntry = fixture.entry
        fixture.locations.remove(fixture.tableId, oldEntry.revision)
        val newEntry = fixture.locations.put(fixture.tableId, fixture.location)
        val player = FakeMahjongPlayerFactory.create()
        fixture.roomRepository.setRoom(Room(fixture.tableId, player.id, GameConfig(FakeMahjongRuleConfig())))
        fixture.memberships.claim(player.id, fixture.tableId)

        val result = fixture.service.cleanupPlayerBroken(oldEntry)

        assertEquals(oldEntry, newEntry)
        assertEquals(OrphanedTableCleanupResult.STALE_REQUEST, result)
        assertNotNull(fixture.roomRepository.getRoom(fixture.tableId))
        assertEquals(fixture.tableId, fixture.memberships.getVenueId(player.id))
        assertSame(newEntry, fixture.locations.get(fixture.tableId))
        assertTrue(fixture.removalNotifier.completed.isEmpty())
    }

    /** 釋放 membership 失敗時，不回復已提交狀態但應釋放移除標記。 */
    @Test
    fun `test membership release failure cancels pending notification`() = runTest {
        val fixture = Fixture(OrphanedTablePolicy.REMOVE_ALL)
        val playerId = Uuid.random()
        fixture.roomRepository.setRoom(Room(fixture.tableId, playerId, GameConfig(FakeMahjongRuleConfig()), listOf(playerId)))
        fixture.memberships.claim(playerId, fixture.tableId)
        fixture.memberships.releaseFailure = IllegalStateException("test membership release failure")

        assertFailsWith<IllegalStateException> {
            fixture.service.cleanupMissing(fixture.entry)
        }

        assertNull(fixture.roomRepository.getRoom(fixture.tableId))
        assertEquals(listOf(fixture.tableId), fixture.removalNotifier.cancelledTableIds)
        assertTrue(fixture.removalNotifier.completed.isEmpty())
    }

    /** 清理通知取得執行權時來源已被重用：不得釋放新桌子的 membership 或移除新位置。 */
    @Test
    fun `test replacement before removal claim preserves new source`() = runTest {
        val fixture = Fixture(OrphanedTablePolicy.REMOVE_ALL)
        val oldPlayerId = Uuid.random()
        val newPlayerId = Uuid.random()
        fixture.roomRepository.setRoom(Room(fixture.tableId, oldPlayerId, GameConfig(FakeMahjongRuleConfig()), listOf(oldPlayerId)))
        fixture.memberships.claim(oldPlayerId, fixture.tableId)
        fixture.removalNotifier.onBeginRemoval = {
            fixture.locations.remove(fixture.tableId, fixture.entry.revision)
            fixture.locations.put(fixture.tableId, TableLocation("minecraft:overworld", 16, 64, 16))
            runBlocking { fixture.openReplacementRoom(newPlayerId) }
        }

        val result = fixture.service.cleanupMissing(fixture.entry)

        assertEquals(OrphanedTableCleanupResult.STALE_REQUEST, result)
        assertNotNull(fixture.locations.get(fixture.tableId))
        assertNotNull(fixture.roomRepository.getRoom(fixture.tableId))
        assertEquals(fixture.tableId, fixture.memberships.getVenueId(newPlayerId))
        assertTrue(fixture.removalNotifier.completed.isEmpty())
    }

    /** 等待釋放 membership 時來源已被重用：歸屬鎖內的重驗失敗，不得移除新位置、新房間或新通知。 */
    @Test
    fun `test membership guard preserves replacement source`() = runTest {
        val fixture = Fixture(OrphanedTablePolicy.REMOVE_ALL)
        val oldPlayerId = Uuid.random()
        val newPlayerId = Uuid.random()
        fixture.roomRepository.setRoom(Room(fixture.tableId, oldPlayerId, GameConfig(FakeMahjongRuleConfig()), listOf(oldPlayerId)))
        fixture.memberships.claim(oldPlayerId, fixture.tableId)
        var replaced = false
        fixture.memberships.beforeReleaseIf = {
            if (!replaced) {
                replaced = true
                fixture.locations.remove(fixture.tableId, fixture.entry.revision)
                fixture.locations.put(fixture.tableId, TableLocation("minecraft:overworld", 24, 64, 24))
                fixture.openReplacementRoom(newPlayerId)
            }
        }

        val result = fixture.service.cleanupMissing(fixture.entry)

        assertTrue(replaced)
        assertEquals(OrphanedTableCleanupResult.STALE_REQUEST, result)
        assertNotNull(fixture.locations.get(fixture.tableId))
        assertNotNull(fixture.roomRepository.getRoom(fixture.tableId))
        assertEquals(fixture.tableId, fixture.memberships.getVenueId(newPlayerId))
        assertEquals(fixture.tableId, fixture.memberships.getVenueId(oldPlayerId))
        assertTrue(fixture.removalNotifier.completed.isEmpty())
        assertEquals(listOf(fixture.tableId), fixture.removalNotifier.cancelledTableIds)
    }

    /**
     * 建立單一政策測試所需的共用 repository 與位置。
     *
     * @param policy 測試使用的缺失桌子清理政策。
     * @param recordHistory 是否啟用歷史記錄資格以驗證待寫事件與終止狀態。
     * @param clearFailure 清桌時丟出的失敗。null 時照常清桌。
     */
    private class Fixture(
        policy: OrphanedTablePolicy,
        recordHistory: Boolean = false,
        clearFailure: Throwable? = null,
    ) {
        /** 測試桌子 UUID。 */
        val tableId: Uuid = Uuid.random()

        /** 共用權威狀態。 */
        val store = AuthoritativeStateStore(historyRecordingEnabled = recordHistory, enforcesVenueWriteProofs = true)

        /** Room repository。 */
        val roomRepository = RoomRepositoryImpl(store)

        /** Game repository。 */
        val gameRepository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)

        /** 玩家 membership repository，可在條件釋放前插入其他提交或失敗。 */
        val memberships = HookedMemberships()

        /** 桌子位置索引。 */
        val locations = TableLocationRegistry()

        /** 可在測試中模擬熱重載的設定 state。 */
        val configState = MinecraftServerConfigState(MinecraftServerConfig(orphanedTablePolicy = policy))

        /** 記錄桌子移除通知生命週期。 */
        val removalNotifier = RecordingTableRemovalNotifier(locations)

        /** 初始位置。 */
        val location = TableLocation("minecraft:overworld", 0, 64, 0)

        /** 初始位置索引項目。 */
        val entry: TableLocationEntry = locations.put(tableId, location)

        /** 欠桌面物件重擺的桌子。 */
        val restoreDebts = TablePropRestoreDebts()

        /** 收到清除被移除場次的呈現出口。 */
        val presentation = FakeGamePresentationPublisher()

        /** 受測清理服務。 */
        val service = OrphanedTableCleanupService(
            authority = testServerSessionAuthority(store, memberships),
            locations = locations,
            configState = configState,
            removalNotifier = removalNotifier,
            restoreDebts = restoreDebts,
            presentation = object : GamePresentationPublisher by presentation {
                override fun clearRemovedMatch(venueId: Uuid, matchId: Uuid) {
                    clearFailure?.let { throw it }
                    presentation.clearRemovedMatch(venueId, matchId)
                }
            },
        )

        /** 已提交交易的事實通知。 */
        val committedFacts = mutableListOf<CommittedGameFacts>()

        /**
         * 在同一場地建立新房間，並讓 [playerId] 歸屬這張桌子，模擬來源被重用。
         *
         * @param playerId 新房間的房主。
         */
        suspend fun openReplacementRoom(playerId: Uuid) {
            roomRepository.setRoom(Room(tableId, playerId, GameConfig(FakeMahjongRuleConfig()), listOf(playerId)))
            memberships.claim(playerId, tableId)
        }

        /** 記錄本測試 fixture 的權威事實通知。 */
        fun captureCommittedFacts() {
            store.setCommittedFactsListener(
                listener = object : CommittedFactsListener {
                    override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                        committedFacts += facts
                    }

                    override fun onReleased(sequence: Long) = Unit
                },
            )
        }
    }

    /**
     * 條件釋放前先執行 [beforeReleaseIf]，或丟出 [releaseFailure]，其餘照 [delegate] 處理。
     *
     * @property delegate 實際保存歸屬的 repository。
     */
    private class HookedMemberships(
        private val delegate: PlayerMembershipRepository = PlayerMembershipRepositoryImpl(),
    ) : PlayerMembershipRepository by delegate {
        /** 條件釋放前執行的動作，可插入其他提交。 */
        var beforeReleaseIf: (suspend () -> Unit)? = null

        /** 條件釋放時丟出的失敗。null 時照常釋放。 */
        var releaseFailure: Throwable? = null

        override suspend fun releaseIf(playerId: Uuid, venueId: Uuid, isStillValid: () -> Boolean): Boolean {
            releaseFailure?.let { throw it }
            beforeReleaseIf?.invoke()
            return delegate.releaseIf(playerId, venueId, isStillValid)
        }
    }
}
