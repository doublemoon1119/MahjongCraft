package com.doublemoon1119.mahjongcraft.testing.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.server.game.decision.ObserverVenueSynchronizer
import kotlin.uuid.Uuid

/** 依呼叫順序記下場地同步請求、不送出任何內容的測試用同步服務。 */
class RecordingObserverVenueSynchronizer : ObserverVenueSynchronizer {
    /**
     * 一次場地同步請求。
     *
     * @property venueId 要同步的場地。
     * @property correctDecision 是否要求校正決策。
     */
    data class Synchronization(val venueId: Uuid, val correctDecision: Boolean)

    /** 依呼叫順序記下的場地同步請求。 */
    val synchronizations = mutableListOf<Synchronization>()

    /** 每次記下場地同步請求後執行的動作，可模擬同步期間的寫入。 */
    var onSynchronize: (suspend (Uuid) -> Unit)? = null

    /** 要求校正所有場地決策的次數。 */
    var correctAllCount = 0
        private set

    override suspend fun synchronize(venueId: Uuid, correctDecision: Boolean) {
        synchronizations += Synchronization(venueId, correctDecision)
        onSynchronize?.invoke(venueId)
    }

    override suspend fun correctAll() {
        correctAllCount += 1
    }
}
