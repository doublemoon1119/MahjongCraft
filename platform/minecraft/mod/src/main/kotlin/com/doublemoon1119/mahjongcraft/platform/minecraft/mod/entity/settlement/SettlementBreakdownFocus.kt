package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

/**
 * 結算排名面板的明細區目前顯示的玩家，以及換人時的平滑過渡：新的玩家出現的同時，上一位消失。
 *
 * 只在用戶端畫面板時使用，每個面板一份。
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

    /** 目前展開的玩家是不是因為玩家看著而展開。 */
    private var followsGaze = false

    /**
     * 依自動輪流與玩家的視線決定這一刻展開誰，並回傳每位玩家的展開程度。
     *
     * - 輪流開始前（名次落定的閃爍結束前）全部收起，也不看視線。
     * - 之後玩家看著有明細的一行時展開那一行；看著明細區時留在目前的玩家；都沒有看著時照 [SettlementBreakdownTiming.autoTurn] 輪流。
     * - 自動輪流換人的時間以輪次開始的時間為準，不看面板上一次畫出來的時間，畫面更新得慢時展開進度也正確。
     *
     * @param elapsed 面板時間軸上目前的 tick。
     * @param settledTick 同一時間軸上名次落定的 tick。
     * @param turnOrder 依輪流順序排列的玩家與明細行數。
     * @param gazed 玩家正看著的那一行。沒有時為 null。
     * @param holding 玩家正看著明細區。
     * @return 有展開的玩家與展開程度（0 到 1）。
     */
    fun update(elapsed: Double, settledTick: Double, turnOrder: List<Pair<K, Int>>, gazed: K?, holding: Boolean = false): Map<K, Float> {
        val lineCounts = turnOrder.map { it.second }
        val auto = SettlementBreakdownTiming.autoTurn(elapsed, settledTick, lineCounts)
        val gazedTarget = (if (holding) current else gazed)?.takeIf { auto != null && turnOrder.any { (candidate, lineCount) -> candidate == it && lineCount > 0 } }
        val target = gazedTarget ?: auto?.let { turnOrder[it].first }
        if (target != current) {
            // 從自動輪流換到下一位時，換人時間是下一位輪次開始的時間；跟著視線或從視線回到自動輪流時是現在。
            val scheduled = gazedTarget == null && !followsGaze && auto != null
            val switchedAt = if (scheduled) minOf(elapsed, SettlementBreakdownTiming.turnStart(auto, settledTick, lineCounts)) else elapsed
            focus(switchedAt, target)
        }
        followsGaze = gazedTarget != null
        return levels(elapsed)
    }

    /**
     * 改成展開 [target]。跟目前相同時不變。
     *
     * @param elapsed 面板時間軸上目前的 tick。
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
}
