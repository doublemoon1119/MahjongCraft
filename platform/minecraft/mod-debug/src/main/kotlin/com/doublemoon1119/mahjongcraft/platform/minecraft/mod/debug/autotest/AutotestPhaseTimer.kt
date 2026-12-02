package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlin.time.Duration
import kotlin.time.TimeSource

/**
 * 把一個步驟的時間依段落累計：每段的總時間與次數，其餘時間另記。
 *
 * - 呼叫端須讓段落互斥：只量最內層的動作，不巢狀呼叫 [measure]；這個類別不檢查重疊。
 * - 段落拋出例外時，已經過的時間照樣計入。
 *
 * @property name 量測對象的名稱。
 * @property timeSource 量測實際時間的時鐘。
 */
internal class AutotestPhaseTimer(
    private val name: String,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    /** 量測開始的時刻。 */
    private val startedAt = timeSource.markNow()

    /** 各段的總時間，依第一次出現的順序。 */
    private val elapsed = linkedMapOf<String, Duration>()

    /** 各段的次數。 */
    private val counts = mutableMapOf<String, Long>()

    /**
     * 執行 [block]，把耗時計入 [phase]。
     *
     * @param T 結果型別。
     * @param phase 段落名稱。
     * @param block 這一段的動作。
     * @return [block] 的結果。
     */
    suspend fun <T> measure(phase: String, block: suspend () -> T): T {
        val mark = timeSource.markNow()
        try {
            return block()
        } finally {
            add(phase, mark.elapsedNow())
        }
    }

    /**
     * 把一段時間計入 [phase]。
     *
     * @param phase 段落名稱。
     * @param duration 這一段的耗時。
     */
    fun add(phase: String, duration: Duration) {
        elapsed[phase] = (elapsed[phase] ?: Duration.ZERO) + duration
        counts[phase] = (counts[phase] ?: 0L) + 1
    }

    /** @return 各段的時間與次數，以及沒有計入任何一段的其餘時間。 */
    fun timing(): AutotestTiming {
        val total = startedAt.elapsedNow()
        return AutotestTiming(
            name = name,
            values = buildMap {
                put("totalMillis", total.inWholeMilliseconds)
                elapsed.forEach { (phase, duration) ->
                    put("${phase}Millis", duration.inWholeMilliseconds)
                    put("${phase}Count", counts.getValue(phase))
                }
                put("otherMillis", (total - elapsed.values.fold(Duration.ZERO, Duration::plus)).inWholeMilliseconds)
            },
        )
    }
}
