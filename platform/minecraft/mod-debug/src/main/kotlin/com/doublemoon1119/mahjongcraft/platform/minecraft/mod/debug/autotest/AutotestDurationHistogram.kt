package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlin.time.Duration

/**
 * 記錄一連串耗時的有界直方圖，用來算分位數。
 *
 * - 以 [BUCKET_MICROS] 微秒為一格，涵蓋 0 到未滿 [LIMIT_MICROS] 微秒；[LIMIT_MICROS] 以上只計入超出數，最大值另外保留。
 * - 範圍內的分位數取所在格的上界（不超過最大值），最多高估一格；落在超出範圍的分位數無法估計，不回報。
 * - 不是執行緒安全的；同一個直方圖只在一條執行緒上使用。
 */
internal class AutotestDurationHistogram {
    /** 每一格的筆數。 */
    private val buckets = LongArray((LIMIT_MICROS / BUCKET_MICROS).toInt())

    /** 全部筆數。 */
    private var count = 0L

    /** 超出 [LIMIT_MICROS] 的筆數。 */
    private var overflow = 0L

    /** 最大值（微秒）。 */
    private var maxMicros = 0L

    /**
     * 記錄一筆耗時。負值當作 0。
     *
     * @param duration 耗時。
     */
    fun record(duration: Duration) {
        val micros = duration.inWholeMicroseconds.coerceAtLeast(0)
        count++
        if (micros > maxMicros) maxMicros = micros
        if (micros >= LIMIT_MICROS) overflow++ else buckets[(micros / BUCKET_MICROS).toInt()]++
    }

    /**
     * 以 [prefix] 開頭的量測值：筆數、超出數、最大值，以及落在範圍內的 p50、p90、p99（微秒）。
     *
     * @param prefix 量測值名稱的開頭。
     * @return 量測值。沒有任何資料時只有筆數。
     */
    fun values(prefix: String): Map<String, Long> = buildMap {
        put("${prefix}Count", count)
        if (count == 0L) return@buildMap
        put("${prefix}OverflowCount", overflow)
        quantile(P50)?.let { put("${prefix}P50Micros", it) }
        quantile(P90)?.let { put("${prefix}P90Micros", it) }
        quantile(P99)?.let { put("${prefix}P99Micros", it) }
        put("${prefix}MaxMicros", maxMicros)
    }

    /**
     * 第 [permille]／1000 分位數（微秒），取所在格的上界，不超過最大值。
     *
     * @param permille 分位，以千分比表示。
     * @return 分位數；落在超出範圍時為 null。
     */
    private fun quantile(permille: Int): Long? {
        val rank = (count * permille + PERMILLE - 1) / PERMILLE
        var seen = 0L
        buckets.forEachIndexed { index, bucketCount ->
            seen += bucketCount
            if (seen >= rank) return minOf((index + 1) * BUCKET_MICROS, maxMicros)
        }
        return null
    }

    private companion object {
        /** 一格的寬度（微秒）。 */
        const val BUCKET_MICROS = 100L

        /** 直方圖涵蓋的上限（微秒）。 */
        const val LIMIT_MICROS = 2_000_000L

        /** 千分比的分母。 */
        const val PERMILLE = 1000L

        /** 中位數。 */
        const val P50 = 500

        /** 第 90 百分位。 */
        const val P90 = 900

        /** 第 99 百分位。 */
        const val P99 = 990
    }
}
