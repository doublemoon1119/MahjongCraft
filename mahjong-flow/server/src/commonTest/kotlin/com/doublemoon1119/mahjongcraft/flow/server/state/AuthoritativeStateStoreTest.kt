package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableChange
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.EndedMatchEvidence
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatorHandVisibility
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.result.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.flow.server.state.result.openGame
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.module.RevealedHandSettlement
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 驗證 Room 與 Game 共用狀態儲存的交易與 dirty tracking。 */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthoritativeStateStoreTest {
    /** 確認舊快照只移除已提交的鍵，不會刪掉其後新增事件或清除缺口。 */
    @Test
    fun `history acknowledgement preserves later events and gaps`() = runTest {
        val store = AuthoritativeStateStore()
        val matchId = Uuid.random()
        val venueId = Uuid.random()
        val first = HistoryOutboxEvent(matchId, venueId, 1, 1, 1, 100L, null, HistoryFact.ReturnedToRoom)
        val second = first.copy(sequence = 2)
        store.load(
            state = AuthoritativeStateSnapshot(
                historyRecordingState = HistoryRecordingState(
                    nextSequenceByMatchId = mapOf(matchId to 4L),
                    pendingEvents = listOf(first),
                    firstMissingSequenceByMatchId = mapOf(matchId to 3L),
                ),
            ),
        )
        val batchIds = setOf(matchId to 1L)
        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(historyRecordingState = state.historyRecordingState.copy(pendingEvents = listOf(first, second))),
                result = Unit,
            )
        }

        assertEquals(1, store.acknowledgeHistoryEvents(batchIds))
        assertEquals(0, store.acknowledgeHistoryEvents(batchIds))
        val recording = store.snapshot().historyRecordingState
        assertEquals(listOf(second), recording.pendingEvents)
        assertEquals(4L, recording.nextSequenceByMatchId[matchId])
        assertEquals(3L, recording.firstMissingSequenceByMatchId[matchId])
    }

    /** 同筆交易有多個語意事實時，只在最後保存一次可還原的桌況差異。 */
    @Test
    fun `multiple facts in one transaction share one table change`() = runTest {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val before = FakeTableStateFactory.create()
        val after = before.copy(
            players = before.players.mapIndexed { index, player ->
                if (index == 0) player.copy(score = player.score + 100) else player
            },
            tileWall = before.tileWall.draw().wall,
            currentPlayerIndex = 1,
            revealedHandSettlements = listOf(
                element = RevealedHandSettlement(
                    playerId = before.players.first().id,
                    waitingTiles = setOf(Tile.Honor.North),
                ),
            ),
        )
        val game = store.openGame(before)

        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(games = state.games + (game.id to game.copy(tableState = after))),
                result = Unit,
                historyDraftsByVenueId = mapOf(
                    pair = game.id to listOf(
                        HistoryEventDraft(null, HistoryFact.ReturnedToRoom),
                        HistoryEventDraft(null, HistoryFact.ReturnedToRoom),
                    ),
                ),
            )
        }

        val events = store.snapshot().historyRecordingState.pendingEvents.filterNot { it.fact is HistoryFact.MatchStarted }
        assertEquals(listOf(2L, 3L, 4L), events.map { it.sequence })
        assertEquals(listOf(2L, 2L, 2L), events.map { it.transactionFirstSequence })
        val result = assertIs<HistoryTableResult.Change>(assertIs<HistoryFact.TableChanged>(events.last().fact).result)
        assertEquals(after, result.change.applyTo(before))
        assertEquals(after.revealedHandSettlements, result.change.revealedHandSettlements)
        assertEquals(1, events.count { it.fact is HistoryFact.TableChanged })
    }

    /** 未支援的桌況欄位變更必須留下標示原因的檢查點。 */
    @Test
    fun `unsupported table change uses one explicit checkpoint`() {
        val before = FakeTableStateFactory.create()
        val after = before.copy(comboCount = 1)

        assertNull(HistoryTableChange.between(before, after))
    }

    /** 玩家動作紀錄只保存新增部分，仍可還原完整累積紀錄。 */
    @Test
    fun `player history change appends actions without repeating the prefix`() {
        val before = FakeTableStateFactory.create().let { state ->
            state.copy(
                players = state.players.mapIndexed { index, player ->
                    if (index == 0) player.copy(actionHistory = listOf(GameAction.Draw)) else player
                },
            )
        }
        val after = before.copy(
            players = before.players.mapIndexed { index, player ->
                if (index == 0) player.copy(actionHistory = player.actionHistory + GameAction.Draw) else player
            },
        )

        val change = checkNotNull(HistoryTableChange.between(before, after))
        assertEquals(1, change.changedPlayers.single().retainedActionCount)
        assertEquals(listOf(GameAction.Draw), change.changedPlayers.single().appendedActions)
        assertEquals(after, change.applyTo(before))
    }

    /** 驗證兩個 repository 透過同一個 store 完成基本新增、讀取與刪除。 */
    @Test
    fun `room and game repositories share one store`() = runTest {
        val store = AuthoritativeStateStore()
        val roomRepository = RoomRepositoryImpl(store)
        val gameRepository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val room = createRoom()
        val game = FakeTableStateFactory.create()

        roomRepository.setRoom(room)
        gameRepository.setTableState(game)

        assertEquals(room, roomRepository.getRoom(room.id))
        assertEquals(game, gameRepository.getTableState(game.id))
        assertEquals(setOf(room.id), store.snapshot().rooms.keys)
        assertEquals(setOf(game.id), store.snapshot().games.keys)

        roomRepository.removeRoom(room.id)
        gameRepository.removeTableState(game.id)

        assertNull(roomRepository.getRoom(room.id))
        assertNull(gameRepository.getTableState(game.id))
    }

    /** 驗證純讀取與無實際變更的交易不會標記 dirty 或通知 listener。 */
    @Test
    fun `reads and unchanged updates remain clean`() = runTest {
        val store = AuthoritativeStateStore()
        var notifications = 0
        store.installRecordingSaveTarget { notifications++ }

        store.getRoom(Uuid.random())
        store.snapshot()
        store.update { state -> AuthoritativeStateUpdate(state, Unit) }

        assertFalse(store.isDirty())
        assertEquals(0, notifications)
    }

    /** 驗證每次實際變更都標記 dirty 並通知已註冊的 listener。 */
    @Test
    fun `mutations mark dirty and notify listener`() = runTest {
        val store = AuthoritativeStateStore()
        val repository = RoomRepositoryImpl(store)
        var notifications = 0
        store.installRecordingSaveTarget { notifications++ }

        repository.setRoom(createRoom())

        assertTrue(store.isDirty())
        assertEquals(1, notifications)

        store.markClean()

        assertFalse(store.isDirty())
    }

    /** 驗證載入存檔會整批替換狀態且維持 clean。 */
    @Test
    fun `load replaces all state without marking dirty`() = runTest {
        val store = AuthoritativeStateStore()
        val oldRoom = createRoom()
        RoomRepositoryImpl(store).setRoom(oldRoom)
        val loadedRoom = createRoom()
        val loadedGame = FakeTableStateFactory.create()

        store.load(
            state = AuthoritativeStateSnapshot(
                rooms = mapOf(loadedRoom.id to loadedRoom),
                games = mapOf(loadedGame.id to Game(loadedGame, GameFlowConfig())),
            ),
        )

        assertFalse(store.isDirty())
        assertNull(store.getRoom(oldRoom.id))
        assertEquals(loadedRoom, store.getRoom(loadedRoom.id))
        assertEquals(loadedGame, store.getGame(loadedGame.id)?.tableState)
    }

    /** 驗證 Room → Game 能在單次交易中完成且只通知一次。 */
    @Test
    fun `room to game transition commits atomically`() = runTest {
        val store = AuthoritativeStateStore()
        val room = createRoom()
        store.load(AuthoritativeStateSnapshot(rooms = mapOf(room.id to room)))
        val tableState = FakeTableStateFactory.create(id = room.id)
        val game = Game(tableState, GameFlowConfig())
        var notifications = 0
        store.installRecordingSaveTarget { notifications++ }

        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(
                    rooms = state.rooms - room.id,
                    games = state.games + (game.id to game),
                ),
                result = Unit,
            )
        }

        val snapshot = store.snapshot()
        assertTrue(snapshot.rooms.isEmpty())
        assertEquals(game, snapshot.games[room.id])
        assertEquals(1, notifications)
    }

    /** 驗證相同場地 ID 不可透過不同 repository 同時保存為 Room 與 Game。 */
    @Test
    fun `same venue ID cannot be stored as room and game`() = runTest {
        val store = AuthoritativeStateStore()
        val room = createRoom()
        RoomRepositoryImpl(store).setRoom(room)

        assertFailsWith<IllegalArgumentException> {
            componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry).setTableState(FakeTableStateFactory.create(id = room.id))
        }
    }

    /** 驗證 repository 可原子更新完整 Game 的流程 runtime 狀態。 */
    @Test
    fun `game repository updates remaining reserve time atomically`() = runTest {
        val store = AuthoritativeStateStore()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val playerId = Uuid.random()
        val tableState = FakeTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
        )
        repository.setTableState(tableState)

        repository.updateGame(tableState.id) { game ->
            game?.copy(remainingReserveByPlayerId = mapOf(playerId to 12_345.milliseconds)) to Unit
        }

        assertEquals(12_345.milliseconds, repository.getGame(tableState.id)?.remainingReserveByPlayerId?.get(playerId))
    }

    /** 驗證歷史 outbox 與遊戲狀態在同一筆 store 交易中一起提交。 */
    @Test
    fun `history outbox commits atomically with game state`() = runTest {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val game = store.openGame(FakeTableStateFactory.create())

        store.update { state ->
            val nextGame = game.copy(
                remainingReserveByPlayerId = game.tableState.players.associate { player ->
                    player.id to 1_000.milliseconds
                },
            )
            AuthoritativeStateUpdate(
                state = state.copy(games = state.games + (game.id to nextGame)),
                result = Unit,
                historyDraftsByVenueId = mapOf(
                    pair = game.id to listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)),
                ),
            )
        }

        val snapshot = store.snapshot()
        assertEquals(
            expected = setOf(1_000.milliseconds),
            actual = snapshot.games.getValue(game.id).remainingReserveByPlayerId.values.toSet(),
        )
        val event = snapshot.historyRecordingState.pendingEvents.last()
        assertEquals(2L, event.sequence)
        assertEquals(game.matchId, event.matchId)
        assertEquals(HistoryFact.ReturnedToRoom, event.fact)
    }

    /** 驗證預設關閉時不會在權威狀態中累積歷史 outbox。 */
    @Test
    fun `history recording is disabled by default`() = runTest {
        val store = AuthoritativeStateStore()
        val tableState = FakeTableStateFactory.create()
        componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry).setTableState(tableState)
        val game = store.getGame(tableState.id)!!

        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(
                    games = state.games + (
                        game.id to game.copy(
                            remainingReserveByPlayerId = game.tableState.players.associate { player ->
                                player.id to 1_000.milliseconds
                            },
                        )
                        ),
                ),
                result = Unit,
                historyDraftsByVenueId = mapOf(
                    pair = game.id to listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)),
                ),
            )
        }

        assertTrue(store.snapshot().historyRecordingState.pendingEvents.isEmpty())
    }

    /** 驗證事件容量耗盡時保留穩定序號缺口，而不阻塞狀態交易。 */
    @Test
    fun `history recording records sequence gap when pending capacity is exhausted`() = runTest {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true, maxPendingHistoryEvents = 2)
        val game = store.openGame(FakeTableStateFactory.create())
        val drafts = listOf(
            HistoryEventDraft(null, HistoryFact.ReturnedToRoom),
            HistoryEventDraft(null, HistoryFact.ReturnedToRoom),
        )

        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(
                    games = state.games + (
                        game.id to game.copy(
                            remainingReserveByPlayerId = game.tableState.players.associate { player ->
                                player.id to 1_000.milliseconds
                            },
                        )
                        ),
                ),
                result = Unit,
                historyDraftsByVenueId = mapOf(game.id to drafts),
            )
        }

        val recording = store.snapshot().historyRecordingState
        assertEquals(listOf(1L, 2L), recording.pendingEvents.map { it.sequence })
        assertEquals(4L, recording.nextSequenceByMatchId.getValue(game.matchId))
        assertEquals(3L, recording.firstMissingSequenceByMatchId.getValue(game.matchId))
    }

    /** 歷史記錄函式失敗不能撤銷已接受的權威變更，且須留下可查的缺口。 */
    @Test
    fun `history extractor failure does not block game update`() = runTest {
        val reporter = RecordingFailureReporter()
        val store = AuthoritativeStateStore(historyRecordingEnabled = true, failureReporter = reporter)
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val game = store.openGame(FakeTableStateFactory.create())

        repository.updateGame(
            gameId = game.id,
            history = { _, _, _ -> error(HISTORY_FAILURE_MESSAGE) },
        ) { current ->
            current!!.copy(
                remainingReserveByPlayerId = current.tableState.players.associate { it.id to 1_000.milliseconds },
            ) to Unit
        }

        val snapshot = store.snapshot()
        assertEquals(setOf(1_000.milliseconds), snapshot.games.getValue(game.id).remainingReserveByPlayerId.values.toSet())
        assertEquals(listOf(1L), snapshot.historyRecordingState.pendingEvents.map { it.sequence })
        assertEquals(2L, snapshot.historyRecordingState.firstMissingSequenceByMatchId.getValue(game.matchId))
        assertEquals(3L, snapshot.historyRecordingState.nextSequenceByMatchId.getValue(game.matchId))
        assertEquals(
            expected = listOf(game.matchId to HISTORY_FAILURE_MESSAGE),
            actual = reporter.historyFailures.map { (matchId, failure) -> matchId to failure.message },
        )
    }

    /** 同一場地重開須用新的場次身分。同筆交易內的事件依提交順序取得序號。 */
    @Test
    fun `history sequences are scoped to match rather than table`() = runTest {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val tableState = FakeTableStateFactory.create()
        val firstGame = store.openGame(tableState)

        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(games = state.games + (firstGame.id to firstGame.copy(isMatchOver = true))),
                result = Unit,
                historyDraftsByVenueId = mapOf(
                    pair = firstGame.id to listOf(
                        HistoryEventDraft(null, HistoryFact.ReturnedToRoom),
                        HistoryEventDraft(null, HistoryFact.ReturnedToRoom),
                    ),
                ),
            )
        }
        val secondGame = firstGame.copy(matchId = Uuid.random())
        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(games = state.games + (secondGame.id to secondGame)),
                result = Unit,
                historyDraftsByVenueId = mapOf(
                    pair = secondGame.id to listOf(
                        HistoryEventDraft(null, HistoryFact.MatchStarted(secondGame.tableState, secondGame.flowConfig, secondGame.aiPlayerStrategyKeys)),
                        HistoryEventDraft(null, HistoryFact.ReturnedToRoom),
                    ),
                ),
            )
        }

        val events = store.snapshot().historyRecordingState.pendingEvents
        assertEquals(listOf(1L, 2L, 3L), events.filter { it.matchId == firstGame.matchId }.map { it.sequence })
        assertEquals(listOf(1L, 2L), events.filter { it.matchId == secondGame.matchId }.map { it.sequence })
        assertEquals(setOf(tableState.id), events.map { it.venueId }.toSet())
    }

    /** 倉庫拒絕或無變更的交易不得產生歷史事件。 */
    @Test
    fun `unchanged game update does not invoke history recording`() = runTest {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val tableState = FakeTableStateFactory.create()
        repository.setTableState(tableState)

        repository.updateGame(
            gameId = tableState.id,
            history = { _, _, _ -> error("History extractor must not run for unchanged state") },
        ) { game -> game to Unit }

        assertTrue(store.snapshot().historyRecordingState.pendingEvents.isEmpty())
        assertTrue(store.snapshot().historyRecordingState.firstMissingSequenceByMatchId.isEmpty())
    }

    /** 關閉歷史記錄時仍會建立並送出已提交事實，但不寫入歷史待寫佇列。 */
    @Test
    fun `committed facts are published even when history recording is disabled`() = runTest {
        val store = AuthoritativeStateStore(historyRecordingEnabled = false)
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val tableState = FakeTableStateFactory.create()
        repository.setTableState(tableState)
        val before = store.getGame(tableState.id)!!
        val received = mutableListOf<CommittedGameFacts>()
        store.setCommittedFactsListener(recordingListener { _, facts -> received += facts })

        repository.updateGame(
            gameId = before.id,
            history = { _, _, _ -> listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)) },
        ) { current -> current!!.copy(isMatchOver = true) to Unit }
        runCurrent()

        val facts = received.single()
        assertEquals(before.id, facts.venueId)
        assertEquals(before, facts.previousGame)
        assertEquals(store.getGame(before.id), facts.game)
        assertEquals(listOf(HistoryFact.ReturnedToRoom), facts.facts.map { it.fact })
        assertTrue(store.snapshot().historyRecordingState.pendingEvents.isEmpty())
    }

    /** 失敗的交易不會提交，也不會送出事實。 */
    @Test
    fun `failed transactions publish no committed facts`() = runTest {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val tableState = FakeTableStateFactory.create()
        repository.setTableState(tableState)
        val received = mutableListOf<CommittedGameFacts>()
        store.setCommittedFactsListener(recordingListener { _, facts -> received += facts })

        assertFailsWith<IllegalStateException> {
            repository.updateGame(
                gameId = tableState.id,
                history = { _, _, _ -> listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)) },
            ) { _ -> error("rejected") }
        }
        runCurrent()

        assertTrue(received.isEmpty())
    }

    /** 沒有改變對局的交易不會送出事實。 */
    @Test
    fun `unchanged game updates publish no committed facts`() = runTest {
        val store = AuthoritativeStateStore()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val tableState = FakeTableStateFactory.create()
        repository.setTableState(tableState)
        val received = mutableListOf<CommittedGameFacts>()
        store.setCommittedFactsListener(recordingListener { _, facts -> received += facts })

        repository.updateGame(
            gameId = tableState.id,
            history = { _, _, _ -> listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)) },
        ) { game -> game to Unit }
        runCurrent()

        assertTrue(received.isEmpty())
    }

    /** 每筆提交的交易依提交順序通知一次。 */
    @Test
    fun `committed facts reach the listener in commit order`() = runTest {
        val store = AuthoritativeStateStore()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val tableState = FakeTableStateFactory.create()
        repository.setTableState(tableState)
        val received = mutableListOf<CommittedGameFacts>()
        store.setCommittedFactsListener(recordingListener { _, facts -> received += facts })

        listOf(1, 2, 3).forEach { round ->
            repository.updateGame(
                gameId = tableState.id,
                history = { _, _, _ -> listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)) },
            ) { current ->
                current!!.copy(tableState = current.tableState.copy(players = current.tableState.players.map { it.copy(score = round) })) to Unit
            }
        }

        assertEquals(listOf(1, 2, 3), received.map { it.game!!.tableState.players.first().score })
    }

    /** 同一交易的不同場地共用一個提交序號。 */
    @Test
    fun `multiple venues in one transaction share a sequence`() = runTest {
        val store = AuthoritativeStateStore()
        val first = store.openGame(FakeTableStateFactory.create())
        val second = store.openGame(FakeTableStateFactory.create())
        val received = mutableListOf<Pair<Long, Uuid>>()
        store.setCommittedFactsListener(
            listener = recordingListener { sequence, facts -> received += sequence to facts.venueId },
        )

        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(
                    games = state.games +
                        (first.id to first.copy(automaticControlRevision = 1L)) +
                        (second.id to second.copy(automaticControlRevision = 1L)),
                ),
                result = Unit,
                historyDraftsByVenueId = mapOf(
                    first.id to listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)),
                    second.id to listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)),
                ),
            )
        }

        assertEquals(listOf(first.id, second.id), received.map { it.second })
        assertEquals(1, received.map { it.first }.distinct().size)
        assertTrue(received.first().first > 0)
    }

    /** 交付完成通知在交易鎖外執行，通知時可以讀取最新狀態。 */
    @Test
    fun `release notification can read committed state`() = runTest {
        val store = AuthoritativeStateStore()
        val tableState = FakeTableStateFactory.create()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        repository.setTableState(tableState)
        var releasedState: AuthoritativeStateSnapshot? = null
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = Unit

                override fun onReleased(sequence: Long) {
                    releasedState = store.state.value
                }
            },
        )

        repository.updateGame(
            gameId = tableState.id,
            history = { _, _, _ -> listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)) },
        ) { current -> current!!.copy(isMatchOver = true) to Unit }

        assertTrue(releasedState!!.games.getValue(tableState.id).isMatchOver)
    }

    /** listener 替換後，既有交易的提交與釋放通知仍交給同一個 listener。 */
    @Test
    fun `listener replacement does not split a transaction notification`() = runTest {
        val store = AuthoritativeStateStore()
        val tableState = FakeTableStateFactory.create()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        repository.setTableState(tableState)
        val notifications = mutableListOf<String>()
        val replacement = object : CommittedFactsListener {
            override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                notifications += "replacement-committed"
            }

            override fun onReleased(sequence: Long) {
                notifications += "replacement-released"
            }
        }
        val original = object : CommittedFactsListener {
            override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                notifications += "original-committed"
                store.setCommittedFactsListener(replacement)
            }

            override fun onReleased(sequence: Long) {
                notifications += "original-released"
            }
        }
        store.setCommittedFactsListener(original)

        repeat(2) {
            repository.updateGame(
                gameId = tableState.id,
                history = { _, _, _ -> listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)) },
            ) { current -> current!!.copy(automaticControlRevision = current.automaticControlRevision + 1L) to Unit }
        }

        assertEquals(
            expected = listOf("original-committed", "original-released", "replacement-committed", "replacement-released"),
            actual = notifications,
        )
    }

    /** 下一筆交易只能在前一筆提交通知完成後開始。 */
    @Test
    fun `committed notifications preserve transaction order`() = runTest {
        val store = AuthoritativeStateStore()
        val tableState = FakeTableStateFactory.create()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        repository.setTableState(tableState)
        val events = mutableListOf<String>()
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                    events += "committed-$sequence"
                }

                override fun onReleased(sequence: Long) {
                    events += "released-$sequence"
                }
            },
        )

        repeat(2) {
            repository.updateGame(
                gameId = tableState.id,
                history = { _, _, _ -> listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)) },
            ) { current -> current!!.copy(automaticControlRevision = current.automaticControlRevision + 1L) to Unit }
        }

        assertEquals(listOf("committed-1", "released-1", "committed-2", "released-2"), events)
    }

    /** 單一場地 listener 失敗時，其他場地與交易釋放通知仍會繼續。 */
    @Test
    fun `listener failure is isolated per venue`() = runTest {
        val store = AuthoritativeStateStore()
        val first = store.openGame(FakeTableStateFactory.create())
        val second = store.openGame(FakeTableStateFactory.create())
        val received = mutableListOf<Uuid>()
        var released = false
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                    if (facts.venueId == first.id) error("first venue listener failed")
                    received += facts.venueId
                }

                override fun onReleased(sequence: Long) {
                    released = true
                }
            },
        )

        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(
                    games = state.games +
                        (first.id to first.copy(automaticControlRevision = 1L)) +
                        (second.id to second.copy(automaticControlRevision = 1L)),
                ),
                result = Unit,
                historyDraftsByVenueId = mapOf(
                    first.id to listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)),
                    second.id to listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)),
                ),
            )
        }

        assertEquals(listOf(second.id), received)
        assertTrue(released)
    }

    /** 對局只有本身變動時才取得新版本，其他對局或只改紀錄狀態的提交不改變它的版本。版本取自整個 store 遞增的序號。 */
    @Test
    fun `a game revision advances only when that game changes`() = runTest {
        val store = AuthoritativeStateStore()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val first = FakeTableStateFactory.create()
        val second = FakeTableStateFactory.create()
        repository.setTableState(first)
        repository.setTableState(second)
        val initial = store.state.value.gameRevisions.getValue(first.id)

        repository.updateGame(gameId = second.id) { current -> current!!.copy(isMatchOver = true) to Unit }
        store.acknowledgeHistoryEvents(setOf(first.id to 0L))
        assertEquals(initial, store.state.value.gameRevisions.getValue(first.id))

        repository.updateGame(gameId = first.id) { current -> current!!.copy(isMatchOver = true) to Unit }
        val changed = store.state.value.gameRevisions.getValue(first.id)
        assertTrue(changed > initial)
        assertTrue(changed > store.state.value.gameRevisions.getValue(second.id))
    }

    /**
     * 只改本人才看得到的資料時版本不變，只換 AI 策略而 AI 名單不變時也不變。
     * 場次、桌況、AI 名單、對局設定、本局結算摘要或整場是否結束任一項改變時版本前進。
     */
    @Test
    fun `a game revision follows only the content every observer sees`() = runTest {
        val store = AuthoritativeStateStore()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val tableState = FakeTableStateFactory.create()
        repository.setTableState(tableState)
        val playerId = tableState.players.first().id

        /** 目前的對局版本。 */
        fun revision() = store.state.value.gameRevisions.getValue(tableState.id)

        /**
         * 以 [transform] 改寫對局並確認確實提交了新狀態。
         *
         * @param transform 對局的改寫方式。
         */
        suspend fun change(transform: (Game) -> Game) {
            val before = store.getGame(tableState.id)
            repository.updateGame(gameId = tableState.id) { current -> transform(current!!) to Unit }
            assertTrue(store.getGame(tableState.id) != before, "The update must publish a new game state")
        }

        var current = revision()
        change { it.copy(forcedAutoPlayPlayerIds = setOf(playerId)) }
        change { it.copy(automaticControlRevision = it.automaticControlRevision + 1) }
        change { it.copy(offlinePauseElapsed = 1.milliseconds) }
        assertEquals(current, revision(), "Private changes keep the revision")

        change { it.copy(aiPlayerStrategyKeys = mapOf(playerId to "mahjongcraft:random")) }
        assertTrue(revision() > current, "A new AI player advances the revision")
        current = revision()
        change { it.copy(aiPlayerStrategyKeys = mapOf(playerId to "mahjongcraft:other")) }
        assertEquals(current, revision(), "A new strategy for the same AI player keeps the revision")

        listOf<Pair<String, (Game) -> Game>>(
            "table state" to { it.copy(tableState = it.tableState.copy(comboCount = it.tableState.comboCount + 1)) },
            "match" to { it.copy(matchId = Uuid.random()) },
            "flow config" to { it.copy(flowConfig = it.flowConfig.copy(spectatorHandVisibility = SpectatorHandVisibility.HIDDEN)) },
            "round completion" to { game ->
                game.copy(
                    roundCompletion = RoundCompletionSummary(
                        outcomeId = "test:exhaustive",
                        classification = RoundCompletionClassification.EXHAUSTIVE_DRAW,
                        beneficiaryPlayerIds = emptySet(),
                        transitionDirective = RoundTransitionDirective.PassToNextSeat,
                        settledScoresByPlayerId = game.tableState.players.associate { it.id to it.score },
                        nextComboCountOverride = null,
                    ),
                )
            },
            "match end" to { it.copy(isMatchOver = true) },
        ).forEach { (name, transform) ->
            change(transform)
            assertTrue(revision() > current, "A $name change advances the revision")
            current = revision()
        }
    }

    /** 接收者丟出例外時，交易照常提交，並回報接收者的失敗。 */
    @Test
    fun `a failing listener does not undo the transaction`() = runTest {
        val reporter = RecordingFailureReporter()
        val store = AuthoritativeStateStore(failureReporter = reporter)
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val tableState = FakeTableStateFactory.create()
        repository.setTableState(tableState)
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = error(LISTENER_FAILURE_MESSAGE)

                override fun onReleased(sequence: Long) = Unit
            },
        )

        repository.updateGame(
            gameId = tableState.id,
            history = { _, _, _ -> listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)) },
        ) { current -> current!!.copy(isMatchOver = true) to Unit }

        assertTrue(store.getGame(tableState.id)!!.isMatchOver)
        assertEquals(listOf(LISTENER_FAILURE_MESSAGE), reporter.listenerFailures.map { it.message })
    }

    /** 回報接收者失敗時回報器本身丟出取消例外，交易照常完成，不往外丟。 */
    @Test
    fun `a reporter cancellation while reporting a listener failure does not escape the transaction`() = runTest {
        val reporter = object : AuthoritativeStateFailureReporter {
            override fun onHistoryRecordingFailed(matchId: Uuid, failure: Throwable) = Unit

            override fun onHistoryTableChangeUnavailable(matchId: Uuid, failure: Throwable) = Unit

            override fun onCommitCallbackFailed(callback: CommitCallback, failure: Throwable) = throw CancellationException("reporter cancelled")
        }
        val store = AuthoritativeStateStore(failureReporter = reporter)
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val tableState = FakeTableStateFactory.create()
        repository.setTableState(tableState)
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = error(LISTENER_FAILURE_MESSAGE)

                override fun onReleased(sequence: Long) = Unit
            },
        )

        repository.updateGame(
            gameId = tableState.id,
            history = { _, _, _ -> listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)) },
        ) { current -> current!!.copy(isMatchOver = true) to Unit }

        assertTrue(store.getGame(tableState.id)!!.isMatchOver)
    }

    /** 在延後提交後錯誤的情境中，接收者的嚴重錯誤不打斷交易：交易照常回傳，錯誤在情境結束時才丟出。 */
    @Test
    fun `a fatal listener failure is rethrown after the deferring block finishes`() = runTest {
        val store = AuthoritativeStateStore()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val tableState = FakeTableStateFactory.create()
        repository.setTableState(tableState)
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = throw TestFatalError()

                override fun onReleased(sequence: Long) = Unit
            },
        )
        var finishedAfterCommit = false

        assertFailsWith<TestFatalError> {
            deferringCommitFailures {
                repository.updateGame(
                    gameId = tableState.id,
                    history = { _, _, _ -> listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)) },
                ) { current -> current!!.copy(isMatchOver = true) to Unit }
                finishedAfterCommit = true
            }
        }

        assertTrue(finishedAfterCommit, "Work after the commit must run before the failure is rethrown")
        assertTrue(store.getGame(tableState.id)!!.isMatchOver)
    }

    /** 接收者丟出嚴重錯誤時不吞掉：交易已提交，錯誤往外傳，解鎖通知照常送出。 */
    @Test
    fun `a fatal listener failure propagates after the commit`() = runTest {
        val reporter = RecordingFailureReporter()
        val store = AuthoritativeStateStore(failureReporter = reporter)
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val tableState = FakeTableStateFactory.create()
        repository.setTableState(tableState)
        var released = false
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = throw TestFatalError()

                override fun onReleased(sequence: Long) {
                    released = true
                }
            },
        )

        assertFailsWith<TestFatalError> {
            repository.updateGame(
                gameId = tableState.id,
                history = { _, _, _ -> listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)) },
            ) { current -> current!!.copy(isMatchOver = true) to Unit }
        }

        assertTrue(store.getGame(tableState.id)!!.isMatchOver)
        assertTrue(released)
        assertTrue(reporter.listenerFailures.isEmpty())
    }

    /** 測試用的嚴重錯誤，不屬於可隔離的失敗。 */
    private class TestFatalError : Error("test fatal error")

    /** 對局中途出現、沒有開局事實的新場次不從中途建立歷史。 */
    @Test
    fun `new match without an opening fact is not recorded`() = runTest {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val game = store.openGame(FakeTableStateFactory.create())
        val replaced = game.copy(matchId = Uuid.random(), automaticControlRevision = 1L)

        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(games = state.games + (replaced.id to replaced)),
                result = Unit,
                historyDraftsByVenueId = mapOf(replaced.id to listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom))),
            )
        }

        val recording = store.snapshot().historyRecordingState
        assertEquals(HistoryRecordingDecision.EXCLUDED_NO_OPENING, recording.decisionsByMatchId[replaced.matchId])
        assertTrue(recording.pendingEvents.none { it.matchId == replaced.matchId })
    }

    /** 開局事實與新場次同筆提交時照記錄政策記錄，開局事實為序號 1。 */
    @Test
    fun `new match with an opening fact is recorded from sequence one`() = runTest {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)

        val game = store.openGame(FakeTableStateFactory.create())

        val recording = store.snapshot().historyRecordingState
        assertEquals(HistoryRecordingDecision.RECORDING, recording.decisionsByMatchId[game.matchId])
        val opening = recording.pendingEvents.single()
        assertEquals(1L, opening.sequence)
        assertIs<HistoryFact.MatchStarted>(opening.fact)
    }

    /** 停止記錄後保留缺口，之後的交易不再追加事件。 */
    @Test
    fun `stopping history recording leaves a gap and ignores later facts`() = runTest {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val game = store.openGame(FakeTableStateFactory.create())

        store.stopHistoryRecording(game.matchId)
        store.update { state ->
            AuthoritativeStateUpdate(
                state = state.copy(games = state.games + (game.id to game.copy(automaticControlRevision = 1L))),
                result = Unit,
                historyDraftsByVenueId = mapOf(game.id to listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom))),
            )
        }

        val recording = store.snapshot().historyRecordingState
        assertEquals(HistoryRecordingDecision.STOPPED_EXTERNALLY_MODIFIED, recording.decisionsByMatchId[game.matchId])
        assertEquals(listOf(1L), recording.pendingEvents.map { it.sequence })
        assertEquals(2L, recording.firstMissingSequenceByMatchId[game.matchId])
    }

    /** 沒在記錄的場次不受停止記錄影響。 */
    @Test
    fun `stopping history recording keeps an excluded decision`() = runTest {
        val store = AuthoritativeStateStore()
        val game = store.openGame(FakeTableStateFactory.create())

        store.stopHistoryRecording(game.matchId)

        val recording = store.snapshot().historyRecordingState
        assertEquals(HistoryRecordingDecision.EXCLUDED_CONFIG_DISABLED, recording.decisionsByMatchId[game.matchId])
        assertNull(recording.firstMissingSequenceByMatchId[game.matchId])
    }

    /** 對局終局的那次提交記下參與者與記錄資格；之後仍在終局狀態的提交不重記，同一桌的下一場終局另外記下。 */
    @Test
    fun `a match ending records its evidence once per match`() = runTest {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val game = store.openGame(FakeTableStateFactory.create())
        val participants = game.tableState.players.mapTo(mutableSetOf()) { it.id }
        val ended = game.copy(isMatchOver = true)
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to ended)), Unit) }
        val evidence = EndedMatchEvidence(participants, HistoryRecordingDecision.RECORDING)
        assertEquals(mapOf(game.matchId to evidence), store.snapshot().historyRecordingState.endedMatches)
        val other = store.openGame(FakeTableStateFactory.create())
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (other.id to other.copy(isMatchOver = true))), Unit) }

        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to ended.copy(automaticControlRevision = 1L))), Unit) }
        assertEquals(listOf(game.matchId, other.matchId), store.snapshot().historyRecordingState.endedMatches.keys.toList())
        val next = ended.copy(matchId = Uuid.random(), isMatchOver = false)
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to next)), Unit) }
        assertEquals(2, store.snapshot().historyRecordingState.endedMatches.size)
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to next.copy(isMatchOver = true))), Unit) }

        val recording = store.snapshot().historyRecordingState
        assertEquals(listOf(game.matchId, other.matchId, next.matchId), recording.endedMatches.keys.toList())
        assertEquals(participants, recording.endedMatches.getValue(next.matchId).participantIds)
    }

    /** 終局證據只保留最近的場數，重記的場次移到最後。 */
    @Test
    fun `ended match evidence keeps only the most recent matches`() {
        val evidence = EndedMatchEvidence(emptySet(), null)
        val matchIds = List(HistoryRecordingState.ENDED_MATCH_LIMIT) { Uuid.random() }
        val full = matchIds.fold(HistoryRecordingState()) { state, id -> state.recordEndedMatch(id, evidence) }
        val newest = Uuid.random()

        val refreshed = full.recordEndedMatch(matchIds.first(), evidence).recordEndedMatch(newest, evidence)

        assertEquals(matchIds.drop(2) + matchIds.first() + newest, refreshed.endedMatches.keys.toList())
    }

    /** 退休之後交易被拒絕，狀態與 dirty 都不變，也不再恢復可用。 */
    @Test
    fun `retired store rejects transactions`() = runTest {
        val store = AuthoritativeStateStore()
        val room = createRoom()
        store.retire()

        assertFailsWith<AuthoritativeRuntimeEndedException> {
            store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = mapOf(room.id to room)), Unit) }
        }

        assertFalse(store.isAvailable)
        assertTrue(store.snapshot().rooms.isEmpty())
        assertFalse(store.isDirty())
    }

    /** 不經 [AuthoritativeStateStore.update] 的歷史寫入同樣被拒絕，撤銷之前的待寫事件保持原樣。 */
    @Test
    fun `revoked store rejects history writes outside transactions`() = runTest {
        val store = AuthoritativeStateStore()
        val event = HistoryOutboxEvent(Uuid.random(), Uuid.random(), 1, 1, 1, 100L, null, HistoryFact.ReturnedToRoom)
        store.load(AuthoritativeStateSnapshot(historyRecordingState = HistoryRecordingState(pendingEvents = listOf(event))))
        assertTrue(store.revokeWrites(1.seconds))

        assertFailsWith<AuthoritativeRuntimeEndedException> {
            store.acknowledgeHistoryEvents(setOf(event.matchId to event.sequence))
        }

        assertEquals(listOf(event), store.snapshot().historyRecordingState.pendingEvents)
    }

    /**
     * 建立只記錄提交事實、不處理交易釋放的 listener。
     *
     * @param onCommitted 接收提交序號與事實的回呼。
     * @return 將提交通知轉交給指定回呼的 listener。
     */
    private fun recordingListener(onCommitted: (Long, CommittedGameFacts) -> Unit): CommittedFactsListener = object : CommittedFactsListener {
        override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = onCommitted(sequence, facts)

        override fun onReleased(sequence: Long) = Unit
    }

    /**
     * 建立最小等待階段 Room。
     *
     * @return 僅包含房主的測試房間。
     */
    private fun createRoom(): Room {
        val hostId = Uuid.random()
        return Room(
            id = Uuid.random(),
            hostId = hostId,
            gameConfig = GameConfig(FakeMahjongRuleConfig()),
            playerIds = listOf(hostId),
        )
    }

    /**
     * 記下收到的失敗，供測試檢查回報內容。
     *
     * @property historyFailures 收到的牌譜記錄失敗與所屬場次。
     * @property listenerFailures 收到的提交後通知失敗。
     * @property failedCallbacks 丟出這些失敗的通知，順序與 [listenerFailures] 相同。
     */
    private class RecordingFailureReporter : AuthoritativeStateFailureReporter {
        val historyFailures = mutableListOf<Pair<Uuid, Throwable>>()
        val listenerFailures = mutableListOf<Throwable>()
        val failedCallbacks = mutableListOf<CommitCallback>()

        override fun onHistoryRecordingFailed(matchId: Uuid, failure: Throwable) {
            historyFailures += matchId to failure
        }

        override fun onHistoryTableChangeUnavailable(matchId: Uuid, failure: Throwable) = Unit

        override fun onCommitCallbackFailed(callback: CommitCallback, failure: Throwable) {
            failedCallbacks += callback
            listenerFailures += failure
        }
    }

    /** 測試使用的失敗訊息。 */
    private companion object {
        /** 牌譜事件產生失敗時的訊息。 */
        const val HISTORY_FAILURE_MESSAGE = "history recording failed"

        /** 提交通知接收者失敗時的訊息。 */
        const val LISTENER_FAILURE_MESSAGE = "listener failed"
    }
}
