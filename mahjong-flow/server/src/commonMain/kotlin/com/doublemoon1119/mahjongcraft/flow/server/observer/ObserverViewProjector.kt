package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverView
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import kotlin.uuid.Uuid

/**
 * 由場地的權威內容與觀察者身分算出觀察者視圖。
 *
 * 結果只取決於傳入的場地物件、觀察者與身分：同一組輸入一定得到相等的視圖，呼叫端可依物件身分沿用上次的結果。
 */
fun interface ObserverViewProjector {
    /**
     * 算出觀察者在場地的視圖。
     *
     * @param venue 場地目前的權威 [Game] 或 [Room]。兩者都不存在時為 `null`。
     * @param gameRevision [venue] 為對局時，權威狀態為它指定的版本。不是對局時為 `null`。
     * @param observerId 觀察者。
     * @param role 觀察者目前的身分，見 [ObserverRole.roleOf]。
     * @return 觀察者目前應看到的內容。
     */
    fun project(venue: Any?, gameRevision: Long?, observerId: Uuid, role: ObserverRole): ObserverView
}
