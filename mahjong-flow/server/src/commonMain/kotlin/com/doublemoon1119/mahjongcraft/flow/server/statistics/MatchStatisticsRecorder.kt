package com.doublemoon1119.mahjongcraft.flow.server.statistics

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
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
 * @property clock 對局結束時間的來源。
 * @property retryDelay 寫入失敗後重試的間隔。
 */
@MahjongCraftPlatformApi
class MatchStatisticsRecorder(
    private val projector: MatchStatisticsProjector,
    private val isExcluded: (Uuid) -> Boolean,
    private val onFailure: (Exception) -> Unit,
    private val clock: Clock = Clock.System,
    private val retryDelay: Duration = 5.seconds,
) {
    /** 還沒寫入的更新，依提交順序排列。 */
    private val pending = Channel<PendingUpdate>(Channel.UNLIMITED)

    /**
     * 收下一次權威交易的事實。必須依提交順序呼叫。與對局數據無關的事實與 [close] 之後的事實直接略過。
     *
     * @param facts 已提交的事實。
     */
    fun onCommitted(facts: CommittedGameFacts) {
        val update = projector.project(facts) ?: return
        val recorded = if (isExcluded(facts.matchId)) update.copy(win = null, contributions = emptyList(), ending = MatchStatisticsEnding.Aborted) else update
        pending.trySend(PendingUpdate(recorded, clock.now().toEpochMilliseconds()))
    }

    /**
     * 立即不列入進行中的對局，不等下一次提交：對局可能在那之前就跟著存檔關閉，下次開啟時不再知道它要排除。必須與 [onCommitted] 依序呼叫。
     *
     * @param game 目前的對局。
     */
    fun exclude(game: Game) {
        pending.trySend(PendingUpdate(projector.abort(game), clock.now().toEpochMilliseconds()))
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
    private suspend fun write(store: MatchStatisticsStore, entry: PendingUpdate) {
        var reported = false
        while (true) {
            try {
                store.record(entry.update, entry.committedAtEpochMillis)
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

    /**
     * 等待寫入的更新。
     *
     * @property update 對局數據內容。
     * @property committedAtEpochMillis 收下時的 UTC 毫秒時間戳。
     */
    private class PendingUpdate(val update: MatchStatisticsUpdate, val committedAtEpochMillis: Long)
}
