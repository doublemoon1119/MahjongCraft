package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

/**
 * 結算排名面板的明細區目前顯示的玩家，以及換人時的平滑過渡：新的玩家出現的同時，上一位消失。
 *
 * 有明細的玩家像輪播一樣輪流顯示，每位輪到 [SettlementBreakdownTiming.turnTicks] 的播放時間，最後一位之後回到第一位：
 * - 玩家蹲下看著有明細的一行時跳到那一行，播放時間從 0 開始。
 * - 玩家蹲下看著某一行或看著明細區時暫停，播放時間停住不走。
 * - 滑鼠模式中點一位玩家就停在那一位，再點一次或點其他地方才繼續輪流。
 * - 視線離開後從停住的地方繼續，播完換下一位。
 * - 面板不在畫面上時沒有被畫出來，玩家也不可能看著它；兩次畫面之間隔超過 [OFF_SCREEN_GAP_TICKS] 時，
 *   這段時間照常播放，不因為離開畫面前的暫停而停住。
 *
 * 只在用戶端畫面板時使用，每個面板一份；暫停只影響輪流，面板何時消失仍由伺服器決定。
 *
 * @param K 玩家的識別方式。
 */
class SettlementBreakdownFocus<K : Any> {
    /** 目前展開的玩家。 */
    private var current: K? = null

    /** 換人當下目前這位已有的展開程度，例如換回剛收起一半的玩家時從一半繼續展開。 */
    private var currentStart = 0f

    /** 上一位展開、正在收起的玩家。 */
    private var previous: K? = null

    /** 換人當下上一位的展開程度。 */
    private var previousLevel = 0f

    /** 換人的時間。 */
    private var changedAt = Double.NEGATIVE_INFINITY

    /** 目前這位已經播放的時間，暫停時不增加。 */
    private var played = 0.0

    /** 上一次更新的時間。輪流還沒開始時為 null。 */
    private var lastElapsed: Double? = null

    /** 上一次更新時是否暫停。 */
    private var paused = false

    /** 上一次看到的點擊次數。不在滑鼠模式中時為 null。 */
    private var seenClicks: Int? = null

    /** 點擊後停住的玩家。沒有停住時為 null。 */
    var pinned: K? = null
        private set

    /** 這一刻的指示器。輪流還沒開始或只有一位玩家有明細時為 null。 */
    var indicator: SettlementBreakdownIndicator? = null
        private set

    /**
     * 處理滑鼠模式中的點擊：停在點到的玩家，再點同一位或點其他地方時取消。每次畫面在 [update] 之前呼叫。
     *
     * @param count 點過結算面板幾次，和上一次不同才算點了一次。不在滑鼠模式中時為 null，不停住任何人。
     * @param target 游標所在那一行的玩家。沒有時為 null。
     * @param turnOrder 依輪流順序排列的玩家與明細行數。沒有明細的玩家視同其他地方。
     */
    fun click(count: Int?, target: K?, turnOrder: List<Pair<K, Int>>) {
        val seen = seenClicks
        seenClicks = count
        if (count == null) {
            pinned = null
        } else if (seen != null && seen != count) {
            pinned = target?.takeIf { key -> key != pinned && turnOrder.any { it.first == key && it.second > 0 } }
        }
    }

    /**
     * 依輪播與玩家的視線決定這一刻展開誰，並回傳每位玩家的展開程度。
     *
     * - 輪流開始前（名次落定的閃爍結束前）全部收起，也不看視線。
     * - 播放時間照面板時間軸上經過的時間累計，畫面更新得慢時換人的時間與展開進度也正確。
     *
     * @param elapsed 面板時間軸上目前的 tick。
     * @param settledTick 同一時間軸上名次落定的 tick。
     * @param turnOrder 依輪流順序排列的玩家與明細行數。
     * @param gazed 玩家正看著的那一行。沒有時為 null。
     * @param holding 玩家正看著明細區。
     * @return 有展開的玩家與展開程度（0 到 1）。
     */
    fun update(elapsed: Double, settledTick: Double, turnOrder: List<Pair<K, Int>>, gazed: K?, holding: Boolean = false): Map<K, Float> {
        val players = turnOrder.filter { it.second > 0 }
        val start = settledTick + SettlementBreakdownTiming.EXPAND_DELAY_TICKS
        if (elapsed < start || players.isEmpty()) {
            focus(elapsed, null)
            lastElapsed = null
            indicator = null
            return levels(elapsed)
        }
        val last = lastElapsed
        if (last == null || players.none { it.first == current }) {
            // 輪流從開始的時間算起，第一次畫出來時已經過的時間也算進去。
            focus(start, players.first().first)
            played = elapsed - start
        } else {
            val gap = (elapsed - last).coerceAtLeast(0.0)
            if (!paused || gap > OFF_SCREEN_GAP_TICKS) played += gap
        }
        lastElapsed = elapsed
        val gazedPlayer = (pinned ?: gazed)?.takeIf { key -> players.any { it.first == key } }
        if (gazedPlayer != null && gazedPlayer != current) {
            focus(elapsed, gazedPlayer)
            played = 0.0
        }
        paused = gazedPlayer != null || holding
        var index = players.indexOfFirst { it.first == current }
        while (!paused && played >= SettlementBreakdownTiming.turnTicks(players[index].second)) {
            played -= SettlementBreakdownTiming.turnTicks(players[index].second)
            index = (index + 1) % players.size
            // 換人的時間是上一位播完的時間，不是這一幀。
            focus(elapsed - played, players[index].first)
        }
        indicator = if (players.size > 1) {
            SettlementBreakdownIndicator(
                count = players.size,
                current = index,
                progress = (played / SettlementBreakdownTiming.turnTicks(players[index].second)).toFloat().coerceIn(0f, 1f),
            )
        } else {
            null
        }
        return levels(elapsed)
    }

    /**
     * 改成展開 [target]。跟目前相同時不變。
     *
     * @param elapsed 面板時間軸上換人的 tick。
     * @param target 要展開的玩家。為 null 時全部收起。
     */
    fun focus(elapsed: Double, target: K?) {
        if (target == current) return
        val targetLevel = level(target, elapsed)
        val currentLevel = level(current, elapsed)
        previous = current
        previousLevel = currentLevel
        current = target
        currentStart = targetLevel
        changedAt = elapsed
    }

    /**
     * 目前看得到明細的玩家。換人途中是比較清楚的那一位。
     *
     * @param elapsed 面板時間軸上目前的 tick。
     * @return 玩家。沒有展開任何人時為 null。
     */
    fun shownAt(elapsed: Double): K? = levels(elapsed).entries.firstOrNull { it.value > 0.5f }?.key

    /**
     * 每位玩家目前的展開程度。
     *
     * @param elapsed 面板時間軸上目前的 tick。
     * @return 有展開的玩家與展開程度（0 到 1）。沒有列出的玩家完全收起。
     */
    fun levels(elapsed: Double): Map<K, Float> = buildMap {
        previous?.let { put(it, level(it, elapsed)) }
        current?.let { put(it, level(it, elapsed)) }
    }

    /**
     * 一位玩家目前的展開程度。
     *
     * @param key 玩家。
     * @param elapsed 面板時間軸上目前的 tick。
     * @return 展開程度。
     */
    private fun level(key: K?, elapsed: Double): Float {
        val progress = SettlementBreakdownTiming.smoothProgress(elapsed - changedAt)
        return when (key) {
            null -> 0f
            current -> currentStart + (1f - currentStart) * progress
            previous -> previousLevel * (1f - progress)
            else -> 0f
        }
    }

    private companion object {
        /** 兩次畫面之間超過這個 tick 數就當作面板曾離開畫面。正常畫面之間遠小於這個間隔。 */
        const val OFF_SCREEN_GAP_TICKS = 5.0
    }
}
