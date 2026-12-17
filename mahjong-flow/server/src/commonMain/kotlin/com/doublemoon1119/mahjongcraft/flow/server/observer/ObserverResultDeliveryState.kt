package com.doublemoon1119.mahjongcraft.flow.server.observer

/** 一筆局結算或終局對一條連線的交付進度，見 [ObserverResultDelivery.roundDeliveryState] 與 [ObserverResultDelivery.matchResultDeliveryState]。 */
enum class ObserverResultDeliveryState {
    /** 這條連線沒有帳本：沒有登記、已離線，或已被同一位玩家的新連線取代。 */
    NOT_REGISTERED,

    /** 交付已不保存這一筆：載入代數已不同，或這一筆已不在保存的結果中。 */
    GONE,

    /** 這條連線的位置還在這一筆之前：還沒處理到，或暫時送不出（封包不夠、暫停、待交付的失效）。 */
    PENDING,

    /** 這條連線的位置已越過這一筆：已送出、永遠送不出，或這條連線沒有收件資格。之後不再處理這一筆。 */
    PASSED,
}
