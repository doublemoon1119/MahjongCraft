package com.doublemoon1119.mahjongcraft.flow.server.statistics

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CompletedMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsEnding
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsProjector
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsUpdate
import com.doublemoon1119.mahjongcraft.flow.server.statistics.storage.MatchStatisticsStore
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * 把提交的對局事實依序寫入對局數據，寫入不佔用提交事實的執行緒。
 *
 * - [onCommitted] 只取出對局數據需要的內容並排隊；[writeAll] 依提交順序寫入，兩者可以在不同執行緒。
 * - 寫入失敗時回報一次，隔一段時間重試同一筆，之後的更新等它寫入，因此不會漏掉中間的內容。
 *
 * @property projector 由事實取得對局數據需要的內容。
 * @property isExcluded 判斷場次是否不列入對局數據，例如用過除錯工具的對局。這種對局視為中途終止。
 * @property onFailure 一筆更新第一次寫入失敗時呼叫。
 * @property onCompleted 一場對局列入查詢之後呼叫，與寫入在同一個協程。不得丟出例外。
 * @property isRecording 目前是否記錄對局數據。不記錄時丟棄對局已經記下的內容，避免留下缺少一段的對局。
 * @property clock 對局結束時間的來源。
 * @property retryDelay 寫入失敗後重試的間隔。
 */
@MahjongCraftPlatformApi
class MatchStatisticsRecorder(
    private val projector: MatchStatisticsProjector,
    private val isExcluded: (Uuid) -> Boolean,
    private val onFailure: (Exception) -> Unit,
    private val onCompleted: (CompletedMatchStatistics) -> Unit = {},
    private val isRecording: () -> Boolean = { true },
    private val clock: Clock = Clock.System,
    private val retryDelay: Duration = 5.seconds,
) {
    /** 還沒寫入的更新，依提交順序排列。 */
    private val pending = Channel<PendingChange>(Channel.UNLIMITED)

    /**
     * 收下一次權威交易的事實。必須依提交順序呼叫。與對局數據無關的事實與 [close] 之後的事實直接略過。
     *
     * @param facts 已提交的事實。
     */
    fun onCommitted(facts: CommittedGameFacts) {
        val update = projector.project(facts) ?: return
        val change = when {
            isExcluded(facts.matchId) -> PendingChange.Record(
                update = update.copy(win = null, contributions = emptyList(), winRecords = emptyList(), ending = MatchStatisticsEnding.Aborted),
                committedAtEpochMillis = clock.now().toEpochMilliseconds(),
            )
            isRecording() -> PendingChange.Record(update = update, committedAtEpochMillis = clock.now().toEpochMilliseconds())
            else -> PendingChange.Discard(facts.matchId)
        }
        pending.trySend(change)
    }

    /**
     * 立即不列入進行中的對局，不等下一次提交：對局可能在那之前就跟著存檔關閉，下次開啟時不再知道它要排除。必須與 [onCommitted] 依序呼叫。
     *
     * @param game 目前的對局。
     */
    fun exclude(game: Game) {
        pending.trySend(PendingChange.Record(update = projector.abort(game), committedAtEpochMillis = clock.now().toEpochMilliseconds()))
    }

    /** 不再收下更新。已經排隊的更新仍由 [writeAll] 寫完。 */
    fun close() {
        pending.close()
    }

    /**
     * 依序寫入更新，直到 [close] 之後全部寫完。同時只能有一個呼叫。
     *
     * @param store 對局數據的儲存。
     */
    suspend fun writeAll(store: MatchStatisticsStore) {
        for (entry in pending) write(store, entry)
    }

    /**
     * 寫入一筆更新，失敗時重試到成功為止。
     *
     * @param store 對局數據的儲存。
     * @param entry 要寫入的更新。
     */
    private suspend fun write(store: MatchStatisticsStore, entry: PendingChange) {
        var reported = false
        while (true) {
            try {
                val completed = when (entry) {
                    is PendingChange.Record -> store.record(entry.update, entry.committedAtEpochMillis)
                    is PendingChange.Discard -> {
                        store.discard(entry.matchId)
                        null
                    }
                }
                completed?.let(onCompleted)
                return
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (!reported) onFailure(failure)
                reported = true
            }
            delay(retryDelay)
        }
    }

    /** 等待寫入的更新。 */
    private sealed interface PendingChange {
        /**
         * 記下一次提交。
         *
         * @property update 對局數據內容。
         * @property committedAtEpochMillis 收下時的 UTC 毫秒時間戳。
         */
        class Record(val update: MatchStatisticsUpdate, val committedAtEpochMillis: Long) : PendingChange

        /**
         * 丟棄一場對局記下的內容。
         *
         * @property matchId 場次 UUID。
         */
        class Discard(val matchId: Uuid) : PendingChange
    }
}
