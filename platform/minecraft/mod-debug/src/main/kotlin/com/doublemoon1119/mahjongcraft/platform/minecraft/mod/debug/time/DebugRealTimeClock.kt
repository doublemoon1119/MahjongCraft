package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.time

import java.time.Clock
import java.time.LocalDateTime
import kotlin.time.TimeSource

/**
 * 除錯工具量測真實時間的時鐘：自動測試、展示場景與壓力測試的報告耗時、壓力測試的 tick 量測、報告與資料檔名中的日期時間，以及紀錄檔的時間戳。
 *
 * - 這些工具量的就是機器實際花的時間，所以使用系統時間；對局與自動測試的結果不得依它判斷。
 * - 除錯工具不直接讀取系統時間，一律經過這裡。
 */
@Suppress("DirectSystemTime")
object DebugRealTimeClock {
    /** 量測經過時間的單調時間來源。 */
    val elapsed: TimeSource.WithComparableMarks = TimeSource.Monotonic

    /** 記錄紀錄檔時間戳的 UTC 時鐘。 */
    val utc: Clock = Clock.systemUTC()

    /** @return 目前的當地日期時間。 */
    fun localNow(): LocalDateTime = LocalDateTime.now()
}
