package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy

/**
 * 一個呈現來源讓牌桌忙碌的一段時間。
 *
 * - 在 [dimensionId] 已發布的遊戲時間 `t` 符合 `from - 1 <= t < until` 時生效。
 *   已發布的時間最多落後實際時間一個 tick，所以開始提早一個 tick 算，結束自然晚一個 tick，兩端都不會比實際短。
 * - 該維度沒有發布遊戲時間（維度沒有載入）時不生效，與找不到世界時不算忙碌相同。
 *
 * @property kind 忙碌的種類。
 * @property dimensionId 來源所在維度的識別碼，用來取得比較用的遊戲時間。
 * @property from 開始生效的絕對遊戲時間（含）。沒有開始時間時為 [Long.MIN_VALUE]。
 * @property until 結束的絕對遊戲時間（不含）。
 */
data class TableBusyContribution(
    val kind: TableBusyKind,
    val dimensionId: String,
    val from: Long = Long.MIN_VALUE,
    val until: Long = Long.MAX_VALUE,
) {
    /**
     * 在已發布的遊戲時間下是否生效。
     *
     * @param gameTimes 各維度已發布的遊戲時間。
     * @return 生效時為 true。
     */
    fun isActive(gameTimes: Map<String, Long>): Boolean {
        val now = gameTimes[dimensionId] ?: return false
        return (now >= from || now + 1 == from) && now < until
    }
}
