package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlin.time.Duration

/** 牌桌在一個遊戲刻取樣時的狀態。同一刻可以同時成立好幾個。 */
internal enum class AutotestTableFlag(val key: String) {
    /** 桌子正在播演出，或有尚未執行的呈現工作。 */
    PRESENTING("presenting"),

    /** 這一局的推進已登記，含排隊、AI 計算、套用操作與後續處理。 */
    ADVANCING("advancing"),

    /** 有座位的決策時間還在倒數。 */
    TIMER_RUNNING("timerRunning"),

    /** 有座位的決策時間已用完，還沒處理。 */
    TIMER_EXPIRED("timerExpired"),

    /** 最近一次查詢時，這一局沒有任何決策計時。 */
    NO_TIMER("noTimer"),

    /** 還沒查到、查詢太久以前，或這一局換過，決策計時狀態不明。 */
    TIMER_UNKNOWN("timerUnknown"),
}

/**
 * 一張牌桌在量測期間的時間線：逐刻累計各狀態的刻數與時間，以及記下的時刻（例如終局、回到房間、看到牌譜封存）。
 *
 * - 每個取樣刻把它與上一刻開始的間隔整段計入這一刻成立的狀態；取樣期間的時間是這些間隔的總和，沒有取樣的刻不計入。
 * - 「未歸因」是沒有演出、沒有推進、也沒有倒數中或已到期的決策計時的刻，包含決策計時狀態不明的刻。
 * - 只記觀察到的狀態：刻內開始又結束的工作不會出現。推進次數與局序號變化只算前後兩個取樣之間觀察到的轉換。
 *
 * @property name 量測對象的名稱。
 */
internal class AutotestTableTimeline(private val name: String) {
    /** 取樣的刻數。 */
    private var ticks = 0L

    /** 取樣期間的時間總和。 */
    private var elapsed = Duration.ZERO

    /** 各狀態的刻數。 */
    private val flagTicks = LongArray(AutotestTableFlag.entries.size)

    /** 各狀態的加權時間。 */
    private val flagElapsed = Array(AutotestTableFlag.entries.size) { Duration.ZERO }

    /** 未歸因的刻數。 */
    private var unattributedTicks = 0L

    /** 未歸因的加權時間。 */
    private var unattributedElapsed = Duration.ZERO

    /** 同時成立兩個以上主要狀態（演出、推進、計時）的組合與刻數。 */
    private val overlaps = sortedMapOf<String, Long>()

    /** 同時成立兩個以上主要狀態的組合與加權時間。 */
    private val overlapElapsed = sortedMapOf<String, Duration>()

    /** 觀察到推進從無到有的次數。 */
    private var advanceStarts = 0L

    /** 上一刻是否在推進。 */
    private var wasAdvancing = false

    /** 觀察到的局數變化次數。 */
    private var roundChanges = 0L

    /** 上一刻的局序號。還沒取樣時為 null。 */
    private var lastRound: Int? = null

    /** 終局、回到房間與看到牌譜封存的時刻，從量測開始算起。 */
    private val events = linkedMapOf<String, Duration>()

    /**
     * 記錄一刻的狀態。
     *
     * @param flags 這一刻成立的狀態。
     * @param interval 這一刻與上一刻開始的間隔。
     * @param round 這一刻的局序號。讀不到時為 null。
     */
    fun sample(flags: Set<AutotestTableFlag>, interval: Duration, round: Int?) {
        ticks++
        elapsed += interval
        flags.forEach { flag ->
            flagTicks[flag.ordinal]++
            flagElapsed[flag.ordinal] += interval
        }
        val attributed = flags.filter { it in ATTRIBUTED }
        if (attributed.isEmpty()) {
            unattributedTicks++
            unattributedElapsed += interval
        }
        if (attributed.size > 1) {
            val combination = attributed.joinToString("+") { it.key }
            overlaps.merge(combination, 1L, Long::plus)
            overlapElapsed.merge(combination, interval, Duration::plus)
        }
        val advancing = AutotestTableFlag.ADVANCING in flags
        if (advancing && !wasAdvancing && ticks > 1) advanceStarts++
        wasAdvancing = advancing
        if (round != null) {
            if (lastRound != null && round != lastRound) roundChanges++
            lastRound = round
        }
    }

    /**
     * 記下一個時刻。同名的時刻只記第一次。
     *
     * @param event 時刻的名稱，例如 `ended`、`returned`、`archiveObservedUpperBound`。
     * @param at 從量測開始算起的時間。
     */
    fun mark(event: String, at: Duration) {
        events.putIfAbsent(event, at)
    }

    /**
     * 是否已經記過 [event]。
     *
     * @param event 時刻的名稱。
     * @return 記過時為 `true`。
     */
    fun marked(event: String): Boolean = event in events

    /** @return 這張牌桌的量測值。 */
    fun timing(): AutotestTiming = AutotestTiming(
        name = name,
        values = buildMap {
            put("sampledTicks", ticks)
            put("sampledMillis", elapsed.inWholeMilliseconds)
            AutotestTableFlag.entries.forEach { flag ->
                put("${flag.key}Ticks", flagTicks[flag.ordinal])
                put("${flag.key}Millis", flagElapsed[flag.ordinal].inWholeMilliseconds)
            }
            put("unattributedTicks", unattributedTicks)
            put("unattributedMillis", unattributedElapsed.inWholeMilliseconds)
            put("advanceStartsCount", advanceStarts)
            put("roundChangesCount", roundChanges)
            overlaps.forEach { (combination, count) -> put("overlap:${combination}Ticks", count) }
            overlapElapsed.forEach { (combination, duration) -> put("overlap:${combination}Millis", duration.inWholeMilliseconds) }
            events.forEach { (event, at) -> put("${event}AtMillis", at.inWholeMilliseconds) }
        },
    )

    private companion object {
        /** 能說明桌子在等什麼的狀態。 */
        val ATTRIBUTED: Set<AutotestTableFlag> = setOf(
            AutotestTableFlag.PRESENTING,
            AutotestTableFlag.ADVANCING,
            AutotestTableFlag.TIMER_RUNNING,
            AutotestTableFlag.TIMER_EXPIRED,
        )
    }
}
