package com.doublemoon1119.mahjongcraft.flow.common.observer.service

import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverView
import kotlin.uuid.Uuid

/**
 * 把觀察者視圖送到客戶端連線。
 *
 * 由平台層實作，只負責資料同步，不攜帶動作語意。[beginEpoch] 與 [send] 在平台主執行緒呼叫，不得掛起，
 * 呼叫端在同一段不中斷的工作中完成授權檢查與送出。
 */
interface ObserverViewSender {
    /**
     * 通知連線開始一輪新的同步。客戶端清掉所有場地的視圖，之後只接受同一輪次的視圖。
     *
     * @param connection 收件連線。
     * @param epoch 新的同步輪次。
     * @return 已送出時為 true。連線已不是玩家目前的連線時為 false。
     */
    fun beginEpoch(connection: ObserverConnection, epoch: Long): Boolean

    /**
     * 送出一個場地的視圖。
     *
     * @param connection 收件連線。
     * @param venueId 場地。
     * @param epoch 收件連線目前的同步輪次。
     * @param view 要整份替換的視圖。
     * @param source 算出 [view] 時場地的權威對局或房間，兩者都不存在時為 `null`。平台以物件身分確認一起送出的附帶資料
     *   （例如角色外觀）也是依同一份內容產生的。
     * @return 已送出時為 true。連線已不是玩家目前的連線，平台判定場地來源已失效，或附帶資料與 [source] 不一致時為 false。
     */
    fun send(connection: ObserverConnection, venueId: Uuid, epoch: Long, view: ObserverView, source: Any?): Boolean

    /**
     * 通知一批連線指定場地已經不再提供原本的狀態，例如物理場地已移除。
     *
     * 平台最後確認請求仍有效後一次送給整批連線，可再加入它自己記錄、收過這個場地其他資料的連線；確認不成立時一封都不送。
     *
     * @param connections 收件連線。只送給仍是玩家目前連線的對象。
     * @param venueId 已失效的場地。
     * @param requestId 本次失效請求的識別碼。平台可用來拒絕已被新來源取代的舊通知。
     * @return 通過最後確認並執行了整批送出時為 true，即使其中沒有任何連線仍是目前連線。請求已被取代或場地已有新來源時為
     *   false，此時沒有任何連線收到通知。
     */
    suspend fun invalidateVenue(connections: Set<ObserverConnection>, venueId: Uuid, requestId: Uuid): Boolean
}
