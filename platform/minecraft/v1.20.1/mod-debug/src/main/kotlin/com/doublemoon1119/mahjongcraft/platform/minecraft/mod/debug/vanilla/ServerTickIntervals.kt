package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla

import kotlin.math.max

/**
 * 伺服器主迴圈刻間隔的換算與取樣，供除錯模組的主迴圈 mixin 使用。
 *
 * - 主迴圈每一輪開頭取樣一次設定的間隔，這一輪的落後計算、下一刻的排程與延後工作的期限都用同一個值。
 * - 間隔改變時，以這一輪的「現在」把下一刻的排程時間拉到不早於現在：丟掉之前以另一個間隔累積的落後，不補跑。
 */
object ServerTickIntervals {
    /** 原版每刻的毫秒數。 */
    const val NORMAL_MILLIS: Long = 50L

    /** 一秒的毫秒數。 */
    private const val MILLIS_PER_SECOND = 1_000L

    /**
     * 把每秒刻數換算成每刻毫秒數。只接受能整除一秒的正整數刻速，例如 20 → 50、1000 → 1。
     *
     * @param ticksPerSecond 每秒刻數。
     * @return 每刻毫秒數；不是有限的正整數、大於 1000 或不能整除 1000 時為 null。
     */
    fun millisFor(ticksPerSecond: Float): Long? {
        if (!ticksPerSecond.isFinite() || ticksPerSecond <= 0f || ticksPerSecond > MILLIS_PER_SECOND) return null
        val whole = ticksPerSecond.toLong()
        if (whole.toFloat() != ticksPerSecond || MILLIS_PER_SECOND % whole != 0L) return null
        return MILLIS_PER_SECOND / whole
    }

    /**
     * 把每刻毫秒數換算成每秒刻數。
     *
     * @param millis 每刻毫秒數，必須為正。
     * @return 每秒刻數。
     */
    fun ticksPerSecond(millis: Long): Float = MILLIS_PER_SECOND.toFloat() / millis

    /**
     * 主迴圈一輪開頭取樣後的下一刻排程時間。
     *
     * @param previousInterval 上一輪用的間隔。
     * @param interval 這一輪取樣到的間隔。
     * @param nextTickTime 目前排定的下一刻時間。
     * @param now 這一輪的「現在」。
     * @return 間隔改變時為 `max(nextTickTime, now)`；沒有改變時為原本的排程時間。
     */
    @JvmStatic
    fun nextTickTimeAfterSample(previousInterval: Long, interval: Long, nextTickTime: Long, now: Long): Long = if (interval != previousInterval) max(nextTickTime, now) else nextTickTime
}
