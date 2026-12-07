package com.doublemoon1119.mahjongcraft.flow.server.observer

import kotlin.uuid.Uuid

/** 提供場地是否有尚未交付完成的失效通知，例如物理場地正在移除。任何執行緒都可呼叫，不掛起。 */
fun interface ObserverVenueInvalidations {
    /**
     * 判斷場地是否有待交付或交付中的失效通知。
     *
     * @param venueId 場地。
     * @return 有時為 true。期間不送這個場地的任何內容。
     */
    fun hasPendingInvalidation(venueId: Uuid): Boolean
}
