package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryTransferResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryListRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryAccess
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryScope
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundPosition
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryManagementResult
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.Slf4jStorageLog
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.StorageLogger
import kotlinx.coroutines.runBlocking
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.TimeSource
import kotlin.uuid.Uuid
/**
 * 驗證歷史生成工具使用真實 Flow、正式 writer 與 SQLite 邊界。
 *
 * 這些測試刻意不使用平台玩家集合或測試用對局 fixture，確保生成場次不會污染線上遊戲與房間狀態。
 */
class HistoryGenerationIntegrationTest {
    /** 生成歷史記錄的正式流程。時鐘從固定時刻開始，每次讀取前進一毫秒，結束時間的先後不受真實時間影響。 */
    private val fixture = HistoryGenerationFixture()

    /** 測試用 logger。壓力測試只輸出彙總，不逐事件污染測試 log。 */
    private val logger = StorageLogger(Slf4jStorageLog, "HistoryGenerationIntegrationTest")

    /** 驗證東風戰完整生成超過有界佇列容量後，SQLite replay 仍連續且沒有序號缺口。 */
    @Test
    fun `real east generation archives more than bounded queue without gaps`() = runBlocking<Unit> {
        val runtime = fixture.randomMoveRuntime(MATCH_SEED)
        val liveStore = fixture.liveStore()
        val path = createTempDirectory("mahjongcraft-history-generation-").resolve("history.sqlite")
        val writer = fixture.writer(liveStore)
        var acknowledged = 0
        try {
            writer.attach(path)
            val session = checkNotNull(writer.currentSessionId)
            acknowledged = fixture.generate(runtime, writer, liveStore, path, session)

            val matchId = runtime.matchId().toString()
            assertTrue(acknowledged > 256, "The real match should produce more than the bounded queue capacity.")
            assertTrue(liveStore.snapshot().games.isEmpty(), "History generation must not add a live game.")
            assertTrue(liveStore.snapshot().rooms.isEmpty(), "History generation must not add a live room.")
            withDatabase(path) { database ->
                assertTrue(database.readReplayIds().contains(matchId), "The completed match must have a replay.")
                assertTrue(database.readPending(matchId).isEmpty(), "The writer must drain the source outbox.")
                assertTrue(matchId !in database.readGaps(), "The completed match must not have a sequence gap.")
                assertEveryArchivedRoundReadable(writer, database, session, runtime.matchId())
            }
        } finally {
            writer.detach()
        }
    }

    /**
     * 確認封存局列表中的每一局都能經由正式查詢路徑讀出事件與開局牌面。
     *
     * @param writer 已附加資料庫的正式 writer。
     * @param database writer 所附加的 SQLite 資料庫。
     * @param session writer session 識別碼。
     * @param matchId 已封存的對局。
     */
    private suspend fun assertEveryArchivedRoundReadable(
        writer: HistoryOutboxWriter,
        database: SqliteHistoryStore,
        session: Uuid,
        matchId: Uuid,
    ) {
        val access = HistoryQueryAccess(Uuid.random(), isAdministrator = true)
        val entry = checkNotNull(
            database.readHistoryQueryPage(
                query = HistoryListRequest(scope = HistoryQueryScope.ALL, pageSize = 1).toSqliteQuery(access, emptySet()).copy(matchId = matchId.toString()),
            ).entries.singleOrNull(),
        )
        assertTrue(entry.rounds.size > 1, "The generated match should archive more than one round.")
        entry.rounds.forEach { round ->
            val events = writer.queryRoundEvents(access, matchId, HistoryQueryScope.ALL, round.roundNumber, 0, 1, session)
            val state = writer.queryRoundStates(access, matchId, HistoryQueryScope.ALL, round.roundNumber, HistoryRoundPosition.Initial, 1, session)
            assertIs<HistoryQueryResult.Success<*>>(assertIs<HistoryManagementResult.Success<*>>(events).value, "Round ${round.roundNumber} events must be readable.")
            assertIs<HistoryQueryResult.Success<*>>(assertIs<HistoryManagementResult.Success<*>>(state).value, "Round ${round.roundNumber} state must be readable.")
        }
    }

    /** 在明確環境變數啟用時，實際寫入一百場並記錄 SQLite 主檔與 sidecar 用量。 */
    @Test
    fun `opt in one hundred match SQLite history stress`() = runBlocking<Unit> {
        if (System.getenv("MAHJONGCRAFT_HISTORY_STRESS") != "true") return@runBlocking
        val liveStore = fixture.liveStore()
        val path = createTempDirectory("mahjongcraft-history-stress-").resolve("history.sqlite")
        val writer = fixture.writer(
            store = liveStore,
            historyConfig = historySettings(includeAiMatches = true, maxMatches = 100),
        )
        var events = 0
        var replayBytes = 0L
        var largestReplayBytes = 0L
        val generatedMatchIds = mutableSetOf<String>()
        val started = TimeSource.Monotonic.markNow()
        try {
            writer.attach(path)
            val session = checkNotNull(writer.currentSessionId)
            repeat(100) {
                val generatedRuntime = fixture.runtime(MATCH_SEED)
                events += fixture.generate(generatedRuntime, writer, liveStore, path, session)
                val receipt = checkNotNull(writer.generationReceipt(setOf(generatedRuntime.matchId()), session) as? HistoryManagementResult.Success)
                val bytes = receipt.value.replayBytes[generatedRuntime.matchId().toString()] ?: 0L
                generatedMatchIds += generatedRuntime.matchId().toString()
                replayBytes += bytes
                largestReplayBytes = maxOf(largestReplayBytes, bytes)
            }
            val usage = withDatabase(path) { it.measureDiskUsage() }
            val archived = withDatabase(path) { it.readReplayIds() }
            assertEquals(100, generatedMatchIds.size, "Exactly 100 matches should be generated.")
            assertTrue(generatedMatchIds.all { it in archived }, "Every generated match should be archived.")
            logger.info(
                message = "History stress completed: matches=100, events=$events, elapsedMs=${started.elapsedNow().inWholeMilliseconds}, " +
                    "avgReplayBytes=${replayBytes / 100}, largestReplayBytes=$largestReplayBytes, " +
                    "dbBytes=${usage.dbBytes}, walBytes=${usage.walBytes}, shmBytes=${usage.shmBytes}",
            )
        } finally {
            writer.detach()
        }
    }

    /** 驗證 AI 對局在停用 AI 記錄政策時被拒絕，且不會寫入生成資料。 */
    @Test
    fun `real writer rejects AI generation when policy excludes AI matches`() = runBlocking<Unit> {
        val runtime = fixture.runtime(MATCH_SEED)
        val liveStore = fixture.liveStore()
        val path = createTempDirectory("mahjongcraft-history-ai-policy-").resolve("history.sqlite")
        val writer = fixture.writer(
            store = liveStore,
            historyConfig = historySettings(includeAiMatches = false),
        )
        try {
            writer.attach(path)
            val session = checkNotNull(writer.currentSessionId)
            val result = writer.beginGeneration(checkNotNull(runtime.currentGame()), session)

            val outcome = checkNotNull(result as? HistoryManagementResult.Success)
            assertEquals(false, outcome.value)
            assertTrue(withDatabase(path) { it.readReplayIds().isEmpty() })
        } finally {
            writer.detach()
        }
    }

    /** 驗證小容量保留政策實際清理舊 replay，且兩場生成均無序號缺口或 live 狀態污染。 */
    @Test
    fun `real SQLite retention prunes the oldest match at max matches one`() = runBlocking<Unit> {
        val liveStore = fixture.liveStore()
        val path = createTempDirectory("mahjongcraft-history-retention-").resolve("history.sqlite")
        val writer = fixture.writer(liveStore, historySettings(includeAiMatches = true, maxMatches = 1))
        try {
            writer.attach(path)
            val session = checkNotNull(writer.currentSessionId)
            val first = fixture.randomMoveRuntime(MATCH_SEED)
            val second = fixture.randomMoveRuntime(MATCH_SEED + 1)
            fixture.generate(first, writer, liveStore, path, session)
            fixture.generate(second, writer, liveStore, path, session)

            val firstId = first.matchId().toString()
            val secondId = second.matchId().toString()
            withDatabase(path) { database ->
                val replayIds = database.readReplayIds()
                assertEquals(1, replayIds.size, "The max-matches policy should retain one replay.")
                assertTrue(secondId in replayIds, "The newest replay should remain stored.")
                assertTrue(firstId !in replayIds, "The oldest replay should be pruned.")
                assertTrue(firstId in database.readTombstones(), "Pruning must leave a durable tombstone.")
                assertTrue(firstId !in database.readGaps(), "Pruning must not create a sequence gap.")
            }
            assertTrue(liveStore.snapshot().games.isEmpty(), "Retention must not create live games.")
            assertTrue(liveStore.snapshot().rooms.isEmpty(), "Retention must not create live rooms.")
        } finally {
            writer.detach()
        }
    }

    /** 驗證轉移只確認 writer 實際接受的事件，未保存批次仍留在隔離來源 outbox。 */
    @Test
    fun `partial generation transfer acknowledges only events accepted by writer`() = runBlocking<Unit> {
        val runtime = fixture.runtime(MATCH_SEED)
        val liveStore = fixture.liveStore()
        val path = createTempDirectory("mahjongcraft-history-partial-").resolve("history.sqlite")
        val writer = fixture.writer(liveStore)
        try {
            writer.attach(path)
            val session = checkNotNull(writer.currentSessionId)
            val game = checkNotNull(runtime.currentGame())
            assertTrue((writer.beginGeneration(game, session) as HistoryManagementResult.Success).value)

            val before = runtime.store.snapshot().historyRecordingState.pendingEvents
            assertTrue(before.isNotEmpty(), "A started generation should have a source event.")
            val first = before.first()
            val transaction = before.takeWhile { it.transactionFirstSequence == first.transactionFirstSequence }
            val result = writer.appendGeneration(first.matchId, transaction, session)
            val outcome = checkNotNull(result as? HistoryManagementResult.Success)
            assertEquals(HistoryTransferResult.ACCEPTED, outcome.value)
            assertTrue(liveStore.snapshot().historyRecordingState.pendingEvents.isEmpty(), "Writer acknowledgement must follow SQLite commit.")
            runtime.store.acknowledgeHistoryEvents(transaction.map { it.matchId to it.sequence }.toSet())
            assertTrue(
                actual = runtime.store.snapshot().historyRecordingState.pendingEvents.none { it.sequence == first.sequence },
                message = "The source event may be removed only after writer acceptance.",
            )
        } finally {
            writer.detach()
        }
    }

    /** 驗證 writer 中止時會清除轉移並保留不可完成的中止證據。 */
    @Test
    fun `detaching active generation marks interrupted transfer`() = runBlocking<Unit> {
        val runtime = fixture.runtime(MATCH_SEED)
        val liveStore = fixture.liveStore()
        val path = createTempDirectory("mahjongcraft-history-detach-").resolve("history.sqlite")
        val writer = fixture.writer(liveStore)
        var detached = false
        try {
            writer.attach(path)
            val session = checkNotNull(writer.currentSessionId)
            val game = checkNotNull(runtime.currentGame())
            val result = checkNotNull(writer.beginGeneration(game, session) as? HistoryManagementResult.Success)
            assertTrue(result.value, "The active generation must be accepted before detaching.")
            assertTrue(
                actual = liveStore.snapshot().historyRecordingState.transfersByMatchId.containsKey(game.matchId),
                message = "The generation must remain active until detach.",
            )

            writer.detach()
            detached = true

            val recording = liveStore.snapshot().historyRecordingState
            assertTrue(recording.transfersByMatchId.isEmpty(), "Detach must remove active transfer metadata.")
            withDatabase(path) { database ->
                assertTrue(game.matchId.toString() in database.readTerminalPartialIds(), "Interrupted terminal evidence must be durably saved as partial.")
                assertEquals("PARTIAL_TRANSFER_INTERRUPTED", database.readRecordingStops()[game.matchId.toString()], "Detach must durably preserve the interrupted-transfer decision.")
                assertTrue(database.readReplayIds().isEmpty(), "An interrupted transfer must not become a complete replay.")
            }
        } finally {
            if (!detached) writer.detach()
        }
    }

    /** 測試固定使用的種子。 */
    private companion object {
        /** 決定對局種子的數字。 */
        const val MATCH_SEED = 1
    }
}
