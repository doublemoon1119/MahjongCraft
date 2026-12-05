package com.doublemoon1119.mahjongcraft.flow.common.observer.service

import kotlin.uuid.Uuid

/**
 * 提供各場地的可見範圍、互動資格與玩家目前的連線。
 *
 * 由平台層實作：可見範圍與互動資格屬於平台的機制，Flow 層只用結果決定收件對象與送出前的複查，不自行維護名單。
 *
 * - 可見範圍：玩家的客戶端正在接收場地所在位置的世界內容。
 * - 互動資格：玩家剛直接操作過這個場地，且仍在可操作的距離內。只有互動資格的玩家看到的內容與路過者相同。
 * 所有方法都只在平台主執行緒呼叫，不掛起，讓呼叫端可以在同一段不中斷的工作中查詢、比對與送出。
 */
interface ObserverAudienceSource {
    /**
     * 取得目前每個場地可見範圍內的玩家。
     *
     * @return 以場地 Uuid 索引的玩家集合。沒有任何玩家的場地不會出現在結果中。
     */
    fun trackingObserversById(): Map<Uuid, Set<Uuid>>

    /**
     * 判斷玩家目前是否在場地的可見範圍內。
     *
     * @param venueId 場地。
     * @param observerId 玩家。
     * @return 在可見範圍內時為 true。
     */
    fun isTracking(venueId: Uuid, observerId: Uuid): Boolean

    /**
     * 取得目前每個場地有互動資格的玩家。
     *
     * @return 以場地 Uuid 索引的玩家集合。沒有任何玩家的場地不會出現在結果中。
     */
    fun interactingObserversById(): Map<Uuid, Set<Uuid>>

    /**
     * 判斷玩家目前是否有場地的互動資格。
     *
     * @param venueId 場地。
     * @param observerId 玩家。
     * @return 有互動資格時為 true。
     */
    fun isInteracting(venueId: Uuid, observerId: Uuid): Boolean

    /**
     * 取得玩家目前的連線。
     *
     * @param observerId 玩家。
     * @return 目前的連線。玩家不在線時為 `null`。
     */
    fun currentConnection(observerId: Uuid): ObserverConnection?
}
