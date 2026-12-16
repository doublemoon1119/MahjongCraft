package com.doublemoon1119.mahjongcraft.flow.server.game.decision

import kotlin.uuid.Uuid

/**
 * 在計時器換上之後立即同步場地的決策元件，不等下一輪視圖同步。
 *
 * 呼叫端在權威交易、計時管理器的鎖與平台的交付鎖之外呼叫，返回時已送出（或依規則略過）。
 */
interface ObserverVenueSynchronizer {
    /**
     * 同步一個場地所有觀察者的決策元件。場地有待交付的失效時不處理。
     *
     * @param venueId 場地。
     * @param correctDecision 是否也重送內容沒有改變、客戶端仍持有的提示與倒數，以伺服器時間校正客戶端的倒數。
     */
    suspend fun synchronize(venueId: Uuid, correctDecision: Boolean)

    /** 以伺服器時間校正所有有計時器、或客戶端仍持有提示與倒數的場地，規則同 [synchronize]。 */
    suspend fun correctAll()
}
