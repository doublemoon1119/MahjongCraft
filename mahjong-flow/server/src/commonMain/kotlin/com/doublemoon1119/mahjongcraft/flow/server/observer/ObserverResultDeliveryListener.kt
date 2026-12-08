package com.doublemoon1119.mahjongcraft.flow.server.observer

import kotlin.uuid.Uuid

/** 接收 [ObserverResultDelivery] 的事件。由平台實作，在平台主執行緒呼叫，不掛起。 */
interface ObserverResultDeliveryListener {
    /**
     * 一場的結果已不再保留：舊場次的移除條件成立、場地消失，或載入代數改變而清掉結果。平台可以一併清掉這一場的附屬資料，
     * 例如名稱描述。
     *
     * @param venueId 場地。
     * @param loadGeneration 結果所屬的載入代數。
     * @param matchId 場次。
     */
    fun matchRetired(venueId: Uuid, loadGeneration: Long, matchId: Uuid)

    /**
     * 一場的終局已收下之後才揭曉這一場的局結算。已處理過終局的連線不會收到這筆局結算。
     *
     * @param venueId 場地。
     * @param matchId 場次。
     */
    fun lateRoundRevealed(venueId: Uuid, matchId: Uuid)

    /**
     * 送出一條連線在一個場地的結果時發生可以隔離的失敗。這一項之後照常重試。
     *
     * @param venueId 場地。
     * @param observerId 收件玩家。
     * @param failure 失敗原因。
     */
    fun deliveryFailed(venueId: Uuid, observerId: Uuid, failure: Throwable)

    /** [NONE] 所在的伴生物件。 */
    companion object {
        /** 不做任何事的接收者。 */
        val NONE: ObserverResultDeliveryListener = object : ObserverResultDeliveryListener {
            override fun matchRetired(venueId: Uuid, loadGeneration: Long, matchId: Uuid) = Unit

            override fun lateRoundRevealed(venueId: Uuid, matchId: Uuid) = Unit

            override fun deliveryFailed(venueId: Uuid, observerId: Uuid, failure: Throwable) = Unit
        }
    }
}
