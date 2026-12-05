package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import kotlin.uuid.Uuid

/** 對觀察者視圖同步提出的要求。登記後立即返回，實際送出由下一輪同步完成。 */
interface ObserverViewRequester {
    /**
     * 客戶端要求取得它看得到的全部內容時呼叫，例如剛進入世界。
     *
     * - 連線第一次要求：開始新的同步輪次，客戶端清掉舊內容後收到完整視圖。
     * - 同一條連線再次要求：不換輪次，重送它看得到的每個場地，包括需要清除的場地。
     *
     * @param connection 提出要求的連線。
     */
    fun requestInitialization(connection: ObserverConnection)

    /**
     * 要求對場地的所有觀察者重送目前視圖，即使內容與上次相同。用在視圖以外、隨視圖一起送出的公開資料改變時。
     *
     * @param venueId 要重送的場地。
     */
    fun requestRefresh(venueId: Uuid)
}
