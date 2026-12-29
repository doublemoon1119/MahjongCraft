package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTickMode

/**
 * 各步驟預計的時間，分成幾份執行時用來讓各份的時間接近（[AutotestShard]）。
 *
 * - 時間取自 CI 的報告，只影響分配，不影響步驟能執行多久。
 * - 沒有列出的步驟以 [DEFAULT_SECONDS] 計算。新步驟不列出也會執行；超過十秒時列出，分配才平均。
 */
internal object AutotestStepDurations {
    /** 沒有列出的步驟的時間（秒）。 */
    private const val DEFAULT_SECONDS: Int = 5

    /** 各步驟的時間。 */
    private val durations: Map<String, Duration> = mapOf(
        "acceleration" to Duration(normal = 23, accelerated = 20),
        "screens" to Duration(normal = 16, accelerated = 15),
        "presentations" to Duration(normal = 341, accelerated = 53),
        "backgrounds" to Duration(normal = 82, accelerated = 33),
        "themes" to Duration(normal = 66, accelerated = 62),
        "theme-preview" to Duration(normal = 139, accelerated = 50),
        "table" to Duration(normal = 36, accelerated = 10),
        "scenes" to Duration(normal = 75, accelerated = 16),
        "stop-timeout" to Duration(normal = 12, accelerated = 12),
        "play" to Duration(normal = 173, accelerated = 23),
        "result-chat" to Duration(normal = 183, accelerated = 33),
        "match-settlement-reload" to Duration(normal = 235, accelerated = 55),
        "match-switch" to Duration(normal = 57, accelerated = 7),
        "wall-failure" to Duration(normal = 28, accelerated = 4),
        "opening-retirement" to Duration(normal = 31, accelerated = 8),
        "table-presentations" to Duration(normal = 197, accelerated = 35),
        "win-presentations" to Duration(normal = 482, accelerated = 98),
        "draw-presentations" to Duration(normal = 107, accelerated = 23),
        "hand-order-arrival" to Duration(normal = 14, accelerated = 6),
        "scenario-stress" to Duration(normal = 33, accelerated = 5),
        "commands" to Duration(normal = 42, accelerated = 4),
        "table-status-theme" to Duration(normal = 20, accelerated = 19),
        "mouse-mode" to Duration(normal = 47, accelerated = 27),
        "mouse-mode-settlement" to Duration(normal = 100, accelerated = 19),
        "mouse-mode-projection" to Duration(normal = 23, accelerated = 10),
        "mouse-mode-spectate" to Duration(normal = 38, accelerated = 25),
        "room-watch" to Duration(normal = 18, accelerated = 3),
        "dealer-flower" to Duration(normal = 26, accelerated = 5),
        "unsorted-hand-sort" to Duration(normal = 29, accelerated = 5),
        "flower-win-showcase" to Duration(normal = 89, accelerated = 12),
        "score-change" to Duration(normal = 12, accelerated = 2),
        "crowded-late-round" to Duration(normal = 33, accelerated = 4),
        "sichuan-opening" to Duration(normal = 63, accelerated = 11),
        "sichuan-continuing-win" to Duration(normal = 76, accelerated = 17),
        "guobiao-opening" to Duration(normal = 106, accelerated = 16),
        "replay" to Duration(normal = 161, accelerated = 115),
        "offline-pause" to Duration(normal = 15, accelerated = 3),
        "north-second-row" to Duration(normal = 11, accelerated = 12),
        "table-replacement" to Duration(normal = 51, accelerated = 12),
        "reopen-worlds" to Duration(normal = 10, accelerated = 8),
        "hongkong-opening" to Duration(normal = 100, accelerated = 17),
    )

    /** 列出時間的步驟的識別碼。 */
    val listedIds: Set<String> get() = durations.keys

    /**
     * 一個步驟預計的時間。
     *
     * @param stepId 步驟識別碼。
     * @param tickMode 這一輪的刻速。
     * @return 時間（秒）。
     */
    fun seconds(stepId: String, tickMode: AutotestTickMode): Int {
        val duration = durations[stepId] ?: return DEFAULT_SECONDS
        return if (tickMode == AutotestTickMode.NORMAL) duration.normal else duration.accelerated
    }

    /**
     * 一個步驟在 CI 上的時間（秒）。
     *
     * @property normal 原速的一輪。
     * @property accelerated 加速的一輪。
     */
    private data class Duration(val normal: Int, val accelerated: Int)
}
