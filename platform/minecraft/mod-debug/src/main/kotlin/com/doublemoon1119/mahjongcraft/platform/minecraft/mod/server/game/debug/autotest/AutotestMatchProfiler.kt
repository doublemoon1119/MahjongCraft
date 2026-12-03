@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestDurationHistogram
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTableFlag
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTableTimeline
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTiming
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

/**
 * 伺服器自動測試的牌局量測：逐刻記下各張追蹤中的牌桌在等什麼，以及每刻的耗時，寫進步驟報告。只量專用伺服器的牌局步驟。
 *
 * - 每刻結束時對每張牌桌取樣一次：是否在演出、是否在推進，以及最近一次查到的決策計時狀態；狀態的意義見 [AutotestTableFlag]。
 *   開始量測後第一次刻開始回呼作為起點，從下一刻起才取樣，所以每個取樣的刻間隔都在量測範圍內。
 *   回到房間或換成別場之後的刻不計入該桌的取樣時間；`measuredMillis` 與各桌 `sampledMillis` 的差即未取樣的時間。
 * - 決策計時每 [TIMER_POLL_TICKS] 刻在伺服器主執行緒的協程查一次全部對局，同一次量測最多一筆在途；查詢可能掛起等計時器的鎖。
 *   結果的採用規則見 [AutotestTimerCache]。
 * - 終局時刻由測試的終局事件入口呼叫 [mark] 記下；回到房間是取樣時看到房間存在而且沒有牌局。
 *   牌桌換成別場牌局時停止取樣並記下 [SUPERSEDED]。
 * - 每刻的耗時取本量測的刻開始回呼到刻結束回呼（取樣之前）之間，刻間隔取相鄰兩次刻開始回呼之間；兩者都只涵蓋回呼所在位置之間的時間。
 *   刻結束回呼內同步取樣的耗時（不含查詢）、每次查詢從送出到完成的時間，以及取樣採用的查詢結果年齡分開記錄。
 *   結束量測時還沒完成的查詢不計入延遲，只記筆數（`timerPollsPendingCount`）。
 * - 存檔清理後不再取樣，已累計的資料保留到 [stop]。
 * - 所有方法都在伺服器主執行緒上呼叫。
 *
 * @property enabled 是否量測。關閉時 [attach] 不登記任何監聽器，[stop] 回傳空清單。
 * @property timeSource 量測實際時間的時鐘。
 */
internal class AutotestMatchProfiler(
    private val enabled: Boolean,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    /**
     * 一張要追蹤的牌桌。
     *
     * @property name 量測對象的名稱。
     * @property tableId 牌桌。
     * @property matchId 這張牌桌進行中的場次。
     */
    data class Target(val name: String, val tableId: Uuid, val matchId: Uuid)

    /** 追蹤中的牌桌與它的時間線。 */
    private class Tracked(val target: Target, val timeline: AutotestTableTimeline) {
        /** 是否已停止取樣（回到房間或換成別場牌局）。 */
        var finished = false
    }

    /** 記錄查詢決策計時的失敗。 */
    private val logger = mahjongCraftLogger(AutotestMatchProfiler::class)

    /** 綁定的存檔服務。還沒綁定或存檔清理後為 null。 */
    private var services: WorldEntryServices? = null

    /** 追蹤中的牌桌。沒有在量測時為 null。 */
    private var tracked: List<Tracked>? = null

    /** 量測開始的時刻。 */
    private var startedAt: TimeMark = timeSource.markNow()

    /** 這一刻開始的時刻。還沒經過刻開始時為 null。 */
    private var tickStartedAt: TimeMark? = null

    /** 這一刻與上一刻開始的間隔。只經過一次刻開始時為 null。 */
    private var tickInterval: Duration? = null

    /** 綁定後經過的刻數。 */
    private var tickCount = 0L

    /** 開始量測後是否已經過起點（第一次刻開始回呼）。 */
    private var baselineTaken = false

    /** 取樣採用的查詢結果年齡（刻）總和。 */
    private var timerAgeTicksSum = 0L

    /** 採用了查詢結果的取樣數。 */
    private var timerAgeSamples = 0L

    /** 取樣採用的查詢結果最大年齡（刻）。 */
    private var timerAgeTicksMax = 0L

    /** 每刻的耗時。 */
    private var tickDurations = AutotestDurationHistogram()

    /** 刻間隔。 */
    private var tickIntervals = AutotestDurationHistogram()

    /** 刻結束回呼內同步取樣的耗時。 */
    private var samplingDurations = AutotestDurationHistogram()

    /** 每次查詢決策計時從送出到完成的時間。 */
    private var pollDurations = AutotestDurationHistogram()

    /** 決策計時的查詢結果。 */
    private val timers = AutotestTimerCache(maxAgeTicks = TIMER_POLL_TICKS * 2)

    /**
     * 綁定這次開啟的存檔並登記刻的監聽器。存檔清理時解除綁定，已累計的資料保留。
     *
     * @param runtime 正在組裝的存檔執行環境。
     */
    fun attach(runtime: WorldRuntime) {
        if (!enabled) return
        services = runtime.services
        runtime.events.onServerTickStart { onTickStart() }
        runtime.events.onServerTickEnd { onTickEnd() }
        runtime.resources.onReleased { services = null }
    }

    /**
     * 開始量測 [targets]。之前的量測還沒結束時丟棄。
     *
     * @param targets 要追蹤的牌桌。
     */
    fun start(targets: List<Target>) {
        if (!enabled || services == null) return
        tracked = targets.map { Tracked(it, AutotestTableTimeline(it.name)) }
        startedAt = timeSource.markNow()
        baselineTaken = false
        tickDurations = AutotestDurationHistogram()
        tickIntervals = AutotestDurationHistogram()
        samplingDurations = AutotestDurationHistogram()
        pollDurations = AutotestDurationHistogram()
        timerAgeTicksSum = 0
        timerAgeSamples = 0
        timerAgeTicksMax = 0
        timers.reset()
    }

    /**
     * 記下 [matchId] 那張牌桌的一個時刻，例如收到終局事件或看到牌譜封存。不在量測中或不是追蹤中的場次時不做事。
     *
     * @param matchId 場次。
     * @param event 時刻的名稱。
     */
    fun mark(matchId: Uuid, event: String) {
        tracked?.firstOrNull { it.target.matchId == matchId }?.timeline?.mark(event, startedAt.elapsedNow())
    }

    /**
     * 結束量測。
     *
     * @return 各張牌桌與伺服器刻的量測值。沒有在量測時為空。
     */
    fun stop(): List<AutotestTiming> {
        val tables = tracked ?: return emptyList()
        tracked = null
        val ticks = AutotestTiming(
            name = "server ticks",
            values = tickDurations.values("tick") + tickIntervals.values("interval") + samplingDurations.values("sampling") +
                pollDurations.values("timerPoll") + timerAgeValues() +
                mapOf(
                    "timerPollsPendingCount" to if (timers.polling) 1L else 0L,
                    "measuredMillis" to startedAt.elapsedNow().inWholeMilliseconds,
                ),
        )
        return tables.map { it.timeline.timing() } + ticks
    }

    /** @return 取樣採用的查詢結果年齡：採用次數、平均與最大（刻）。 */
    private fun timerAgeValues(): Map<String, Long> = buildMap {
        put("timerAgeSamplesCount", timerAgeSamples)
        if (timerAgeSamples > 0) {
            put("timerAgeMeanTicks", timerAgeTicksSum / timerAgeSamples)
            put("timerAgeMaxTicks", timerAgeTicksMax)
        }
    }

    /** 刻開始：記下時刻與刻間隔。量測中第一次刻開始作為起點，沒有間隔。 */
    private fun onTickStart() {
        val now = timeSource.markNow()
        tickInterval = if (tracked != null && !baselineTaken) {
            baselineTaken = true
            null
        } else {
            tickStartedAt?.elapsedNow()
        }
        tickStartedAt = now
        tickCount++
    }

    /** 刻結束：在量測中而且已過起點時，記錄這一刻的耗時並對每張牌桌取樣，之後視需要查詢決策計時。 */
    private fun onTickEnd() {
        val tables = tracked ?: return
        val world = services ?: return
        if (!baselineTaken) return
        val tickDuration = tickStartedAt?.elapsedNow() ?: return
        val interval = tickInterval ?: return
        val sampling = timeSource.markNow()
        tickDurations.record(tickDuration)
        tickIntervals.record(interval)
        val state = world.authoritativeStore.state.value
        tables.filterNot { it.finished }.forEach { table ->
            val target = table.target
            val game = state.games[target.tableId]
            when {
                game == null && state.rooms[target.tableId] != null -> {
                    table.timeline.mark(RETURNED, startedAt.elapsedNow())
                    table.finished = true
                }
                game != null && game.matchId != target.matchId -> {
                    table.timeline.mark(SUPERSEDED, startedAt.elapsedNow())
                    table.finished = true
                }
                else -> {
                    val flags = buildSet {
                        if (world.presentationBusyTracker.isBusy(target.tableId)) add(AutotestTableFlag.PRESENTING)
                        if (game != null && world.advanceManager.isAdvancing(game.id)) add(AutotestTableFlag.ADVANCING)
                        addAll(if (game == null) setOf(AutotestTableFlag.TIMER_UNKNOWN) else timerFlags(game.id))
                    }
                    table.timeline.sample(flags, interval, game?.tableState?.roundSerial)
                }
            }
        }
        samplingDurations.record(sampling.elapsedNow())
        if (tickCount % TIMER_POLL_TICKS == 0L) pollTimers(world)
    }

    /**
     * 一局的決策計時狀態，並記下採用的查詢結果年齡。
     *
     * @param gameId 對局。
     * @return 取樣狀態。
     */
    private fun timerFlags(gameId: Uuid): Set<AutotestTableFlag> {
        timers.ageTicks(tickCount)?.let { age ->
            timerAgeTicksSum += age
            timerAgeSamples++
            if (age > timerAgeTicksMax) timerAgeTicksMax = age
        }
        return timers.flags(gameId, tickCount)
    }

    /**
     * 在伺服器主執行緒的協程查一次全部對局的決策計時。這次量測已有查詢還沒完成時不再查。
     *
     * @param world 存檔服務。
     */
    private fun pollTimers(world: WorldEntryServices) {
        val token = timers.beginPoll() ?: return
        val sent = timeSource.markNow()
        // 量測開始時換成新的直方圖；這筆查詢的延遲只記在送出時那一次量測的直方圖。
        val durations = pollDurations
        world.appScope.launch(world.dispatchers.main) {
            val result = try {
                world.decisionTimerManager.getAllStatuses()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                logger.warn("Autotest profiler could not read the decision timers", error)
                null
            }
            if (timers.complete(token, result, tickCount)) durations.record(sent.elapsedNow())
        }
    }

    companion object {
        /** 查詢決策計時的間隔（刻）。 */
        const val TIMER_POLL_TICKS = 20L

        /** 收到終局事件的時刻名稱。 */
        const val ENDED = "ended"

        /** 取樣時看到牌局回到房間的時刻名稱。 */
        const val RETURNED = "returned"

        /** 取樣時看到牌桌換成別場牌局的時刻名稱。 */
        const val SUPERSEDED = "superseded"

        /** 測試看到牌譜封存回執的時刻名稱。由逐桌輪詢觀察，是實際封存時刻的上界；前一桌等得越久，誤差越大。 */
        const val ARCHIVE_OBSERVED_UPPER_BOUND = "archiveObservedUpperBound"
    }
}
