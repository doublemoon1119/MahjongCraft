package com.doublemoon1119.mahjongcraft.flow.server.state

import kotlin.uuid.Uuid

/**
 * 接收一批交接中無法隔離的錯誤。
 *
 * - 每批交接最多呼叫一次，在該批結算時於交接的協程中同步呼叫，不得掛起或阻塞。
 * - 不同場地的交接可能同時呼叫，實作須能跨執行緒使用。
 * - 不得等待同一個序列或它衍生的工作，也不得丟出錯誤；丟出的錯誤會被略過。
 */
internal fun interface VenueHandoffFailureSink {
    /**
     * 一批交接結束，期間有不可隔離的錯誤，或回報器、失敗分類、放棄回呼本身失敗。
     *
     * 錯誤原樣交付，序列不修改它們，也不把其他錯誤附加上去。同一個錯誤物件可能在不同批次再次出現。
     *
     * @param venueId 交接所屬的場地。
     * @param failures 這一批的錯誤，依發生順序排列，至少一個。
     */
    fun onHandoffFailed(venueId: Uuid, failures: List<Throwable>)
}
