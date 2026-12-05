package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import kotlin.uuid.Uuid

/**
 * 玩家與場地互動後的回覆，例如開啟場地畫面。
 *
 * 由平台層實作。視圖同步在同一條連線上先送出該場地的視圖，複查授權後再以同一份權威狀態樣本呼叫 [send]，
 * 回覆的內容因此與客戶端剛收到的視圖一致。只在平台主執行緒呼叫，不得掛起。
 */
interface ObserverInteractionReply {
    /**
     * 是否取代同一條連線對同一個場地尚未完成、同樣宣告取代的回覆。玩家重複提出的同一種互動只需要最新一次的回覆；
     * 由其他流程附帶的回覆宣告 false，不取代也不被取代。
     */
    val supersedesPending: Boolean

    /**
     * 判斷這次互動是否仍需要回覆，例如提出互動時的資格與被互動的場地來源仍有效。每一輪在等待場地視圖同步之前、以及每次重試之前呼叫。
     *
     * @param sample 本輪的權威狀態。
     * @return 仍需要回覆時為 true。回傳 false 時互動直接結束，不再送出。
     */
    fun isStillWanted(sample: AuthoritativeStateSnapshot): Boolean

    /**
     * 送出回覆。
     *
     * @param connection 提出互動的連線。
     * @param venueId 互動的場地。
     * @param sample 剛送出的視圖所依據的權威狀態。
     * @return 這次回覆的結果。
     */
    fun send(connection: ObserverConnection, venueId: Uuid, sample: AuthoritativeStateSnapshot): Result

    /** 一次回覆的結果。 */
    enum class Result {
        /** 已送出，互動完成。 */
        DELIVERED,

        /** 不再需要回覆，例如互動的來源已失效或玩家已離開可見範圍。互動完成。 */
        DISCARDED,

        /** 暫時送不出。下一輪只重試回覆。 */
        RETRY,
    }
}
