package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.time

import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import kotlin.time.Duration
import kotlin.time.TimeSource

/**
 * 跟著真實時間前進的客戶端 [MonotonicClock]。
 *
 * - 每次讀取都取當下的時間，不會停在上一個客戶端 tick，遊戲暫停時也照常前進。
 * - 伺服器以真實時間量測的限制，例如歷史查詢的最短間隔，客戶端要用它來計算，兩邊量到的間隔才會一致。
 */
@Suppress("DirectSystemTime")
class RealTimeClientMonotonicClock : MonotonicClock {
    /** 建立此時鐘時的單調時間標記。 */
    private val origin = TimeSource.Monotonic.markNow()

    /** 取得自 [origin] 起經過的時間。 */
    override fun now(): Duration = origin.elapsedNow()
}
