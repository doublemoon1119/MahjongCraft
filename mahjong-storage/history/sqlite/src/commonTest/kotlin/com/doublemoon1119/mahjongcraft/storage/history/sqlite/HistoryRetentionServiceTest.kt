package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionPolicy
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionService
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.storage.common.testing.createTestDirectory
import com.doublemoon1119.mahjongcraft.storage.common.testing.resolve
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** 保留服務的 SQL、權威保護名單與政策發布整合測試。 */
class HistoryRetentionServiceTest {
    /** 新完成資料先保存，再依場數移除最舊紀錄。preview 不寫入 tombstone。 */
    @Test
    fun `test preview is read only and run retains newest completed match`() = runTest {
        val database = database()
        val old = archive(Uuid.random(), 100L)
        val newest = archive(Uuid.random(), 200L)
        database.archive(old)
        database.archive(newest)
        val store = AuthoritativeStateStore()
        val service = HistoryRetentionService(store, fixedClock())
        val preview = service.preview(database, policy())
        assertEquals(setOf(old.matchId), preview.removals.keys)
        assertTrue(database.readTombstones().isEmpty())
        val result = service.run(database, policy())
        assertEquals(1, result.removedMatches)
        assertEquals(setOf(newest.matchId), database.readReplayIds())
        assertEquals(setOf(old.matchId), database.readTombstones())
        assertTrue(result.storageAvailable)
    }

    /**
     * 清理只替仍然有效的連線動手：
     *
     * - 開始刪除前連線已失效時，不刪除任何紀錄。
     * - 刪除提交後連線才失效時，資料庫留下清理收據，權威狀態的場次資料不確認，留給下一次對帳；刪除留下的空頁也不再回收。
     */
    @Test
    fun `test cleanup for an ended session neither deletes nor acknowledges`() = runTest {
        val database = database()
        // 刪除後留下的空頁少於一批回收的頁數，回收過就不會剩下。
        val old = archive(Uuid.random(), 100L, payloadBytes = SMALL_FREE_PAGES_PAYLOAD_BYTES)
        database.archive(old)
        database.archive(archive(Uuid.random(), 200L))
        val oldId = Uuid.parse(old.matchId)
        val store = AuthoritativeStateStore()
        store.load(AuthoritativeStateSnapshot(historyRecordingState = HistoryRecordingState(nextSequenceByMatchId = mapOf(oldId to 4L))))
        val service = HistoryRetentionService(store, fixedClock())

        assertEquals(0, service.run(database, policy(), isCurrentSession = { false }).removedMatches)
        assertTrue(old.matchId in database.readReplayIds())
        assertTrue(database.readTombstones().isEmpty())

        var current = true
        val removed = service.run(database, policy(), onCommitted = { current = false }, isCurrentSession = { current }).removedMatches
        assertEquals(1, removed)
        assertEquals(setOf(old.matchId), database.readTombstones())
        assertEquals(4L, store.snapshot().historyRecordingState.nextSequenceByMatchId[oldId])
        assertTrue(database.recoverDiskSpace().freePagesBefore > 0, "Disk space must not be reclaimed for an ended session")
    }

    /** 刪除提交後連線失效、資料庫隨即關閉時，清理照常結束，停止時的用量沿用同一工作最近一次的量測。 */
    @Test
    fun `test cleanup ending with a closed database reports the last measured usage`() = runTest {
        val database = database()
        database.archive(archive(Uuid.random(), 100L))
        database.archive(archive(Uuid.random(), 200L))
        val service = HistoryRetentionService(AuthoritativeStateStore(), fixedClock())
        var ended = false

        val result = service.run(
            database = database,
            policy = policy(),
            onCommitted = { ended = true },
            isCurrentSession = {
                // 連線結束時資料庫跟著關閉，之後的量測要求都會被拒絕。
                if (ended) database.close()
                !ended
            },
        )

        assertEquals(1, result.removedMatches)
        assertEquals(result.diskBefore, result.diskAfter)
    }

    /** 回復的可接續 Game 優先於資料庫摘要，不得因場數限制刪除。 */
    @Test
    fun `test active match is protected even when archive exists`() = runTest {
        val game = Game(FakeTableStateFactory.create(), GameFlowConfig())
        val database = database()
        database.archive(archive(game.matchId, 100L))
        val other = archive(Uuid.random(), 200L)
        database.archive(other)
        val store = AuthoritativeStateStore()
        store.load(AuthoritativeStateSnapshot(games = mapOf(game.id to game)))
        val result = HistoryRetentionService(store, fixedClock()).run(database, policy())
        assertEquals(0, result.removedMatches)
        assertEquals(setOf(game.matchId.toString(), other.matchId), database.readReplayIds())
        assertEquals(game, store.getGame(game.id))
    }

    /** 只有受保護資料時容量暫停不刪除 Game。提高限制後解除暫停。 */
    @Test
    fun `test protected data pauses recording and recovers after limit increase`() = runTest {
        val game = Game(FakeTableStateFactory.create(), GameFlowConfig())
        val database = database()
        database.archive(archive(game.matchId, 100L))
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        store.load(
            state = AuthoritativeStateSnapshot(
                games = mapOf(game.id to game),
                historyRecordingState = HistoryRecordingState(nextSequenceByMatchId = mapOf(game.matchId to 2L)),
            ),
        )
        val service = HistoryRetentionService(store, fixedClock())
        val stopped = service.run(database, policy().copy(maxDiskBytes = 1))
        assertFalse(stopped.storageAvailable)
        assertFalse(store.isHistoryStorageAvailable)
        assertTrue(store.isHistoryRecordingEnabled)
        assertEquals(game, store.getGame(game.id))
        assertTrue(database.readTombstones().isEmpty())
        assertTrue(service.run(database, policy()).storageAvailable)
        assertTrue(store.isHistoryStorageAvailable)
    }

    /** 刪除到期的大牌譜後，先回收它留下的空頁；回到上限內時不刪除期限內的牌譜。 */
    @Test
    fun `test cleanup reclaims free pages before removing matches within retention`() = runTest {
        val database = database()
        val expired = archive(Uuid.random(), 100L, payloadBytes = LARGE_PAYLOAD_BYTES)
        val kept = archive(Uuid.random(), 900L)
        database.archive(expired)
        database.archive(kept)
        val store = AuthoritativeStateStore()
        val result = HistoryRetentionService(store, fixedClock()).run(database, diskLimitPolicy())
        assertEquals(1, result.removedMatches)
        assertEquals(setOf(kept.matchId), database.readReplayIds())
        assertEquals(setOf(expired.matchId), database.readTombstones())
        assertTrue(result.storageAvailable)
        assertFalse(result.recoveryIncomplete)
        assertTrue(result.diskAfter.totalBytes <= DISK_LIMIT_BYTES)
    }

    /** 沒有到期的對局、回收完空頁仍超過上限時，從最舊的對局開始刪除，回到上限內就停止。 */
    @Test
    fun `test cleanup removes the oldest matches while the disk limit is exceeded`() = runTest {
        val database = database()
        val oldest = archive(Uuid.random(), 600L, payloadBytes = LARGE_PAYLOAD_BYTES)
        val older = archive(Uuid.random(), 700L, payloadBytes = LARGE_PAYLOAD_BYTES)
        val kept = archive(Uuid.random(), 900L)
        listOf(oldest, older, kept).forEach { database.archive(it) }

        val result = HistoryRetentionService(AuthoritativeStateStore(), fixedClock()).run(database, diskLimitPolicy())

        assertEquals(2, result.removedMatches)
        assertEquals(setOf(kept.matchId), database.readReplayIds())
        assertEquals(setOf(oldest.matchId, older.matchId), database.readTombstones())
        assertTrue(result.storageAvailable)
    }

    /** 回收批數用完時暫停新增且不刪除其他牌譜，之後的維護接續回收直到回到上限內。 */
    @Test
    fun `test cleanup continues reclaiming in later runs when the batch limit is reached`() = runTest {
        val database = database()
        val expired = archive(Uuid.random(), 100L, payloadBytes = LARGE_PAYLOAD_BYTES)
        val kept = archive(Uuid.random(), 900L)
        database.archive(expired)
        database.archive(kept)
        val store = AuthoritativeStateStore()
        val service = HistoryRetentionService(store, fixedClock(), maxRecoveryBatches = 1)
        val first = service.run(database, diskLimitPolicy())
        assertTrue(first.recoveryIncomplete)
        assertFalse(first.storageAvailable)
        assertFalse(store.isHistoryStorageAvailable)
        var result = first
        repeat(MAX_FOLLOW_UP_RUNS) {
            if (result.storageAvailable) return@repeat
            result = service.run(database, diskLimitPolicy())
        }
        assertTrue(result.storageAvailable)
        assertFalse(result.recoveryIncomplete)
        assertTrue(store.isHistoryStorageAvailable)
        assertEquals(setOf(kept.matchId), database.readReplayIds())
        assertEquals(setOf(expired.matchId), database.readTombstones())
    }

    /** 政策 reload 等待正在執行的 lease，不讓舊政策越過發布完成邊界。 */
    @Test
    fun `test policy update waits for active cleanup lease`() = runTest {
        val coordinator = HistoryRetentionCoordinator(historySettings().retention)
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val current = policy()
        coordinator.apply(current)
        val maintenance = async {
            coordinator.withPolicy { snapshot ->
                assertEquals(current, snapshot)
                started.complete(Unit)
                finish.await()
            }
        }
        started.await()
        val next = current.copy(maxMatches = 2)
        val reload = async { coordinator.apply(next) }
        assertFalse(reload.isCompleted)
        finish.complete(Unit)
        maintenance.await()
        reload.await()
        coordinator.withPolicy { assertEquals(next, it) }
    }

    /** 建立只存於暫存目錄的受測資料庫。 */
    private suspend fun database(): SqliteHistoryStore = openHistory(createTestDirectory("history-maintenance-").resolve("history.sqlite"))

    /** 固定評估時刻，避免到期測試受真實時間影響。 */
    private fun fixedClock(): Clock = object : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(1_000L)
    }

    /** 保留一場且不按天數清理的安全預設測試政策。 */
    private fun policy(): HistoryRetentionPolicy = HistoryRetentionPolicy(false, 1, Duration.ZERO, Long.MAX_VALUE)

    /** 不限場數、在固定時刻讓結束於 500 毫秒前的對局到期，並以 [DISK_LIMIT_BYTES] 為磁碟上限的測試政策。 */
    private fun diskLimitPolicy(): HistoryRetentionPolicy = HistoryRetentionPolicy(
        includeInterruptedMatches = false,
        maxMatches = 0,
        retentionDuration = 500.milliseconds,
        maxDiskBytes = DISK_LIMIT_BYTES,
    )

    /**
     * 建立已驗證封存邊界的最小 SQL 測試資料，不作為正式對局生成器。
     *
     * @param id 對局 ID。
     * @param ended 結束 UTC 時間。
     * @param payloadBytes 回放內容中隨機資料的位元組數。隨機資料以 Base64 存入，壓縮後大小仍接近原本位元組數。0 時使用最小內容。
     * @return 受測封存紀錄。
     */
    private fun archive(id: Uuid, ended: Long, payloadBytes: Int = 0): HistoryArchiveRecord = HistoryArchiveRecord(
        matchId = id.toString(), tableId = Uuid.random().toString(), ruleId = "test:rule", dimensionId = null, startedAtEpochMillis = 0L, endedAtEpochMillis = ended,
        participants = emptyList(), rounds = emptyList(), replayPayload = if (payloadBytes == 0) "{}" else "{\"padding\":\"${Base64.encode(Random(id.hashCode()).nextBytes(payloadBytes))}\"}",
    )

    private companion object {
        /** 磁碟上限測試使用的上限。 */
        const val DISK_LIMIT_BYTES = 2L * 1024 * 1024

        /** 到期大牌譜回放中的隨機資料大小，刪除後留下的空頁遠超過一批回收量。 */
        const val LARGE_PAYLOAD_BYTES = 5 * 1024 * 1024

        /** 刪除後留下幾十頁空頁的牌譜大小，少於一批回收的頁數。 */
        const val SMALL_FREE_PAGES_PAYLOAD_BYTES = 200 * 1024

        /** 回收批數上限為 1 時，接續回收最多執行的維護次數。 */
        const val MAX_FOLLOW_UP_RUNS = 20
    }
}
