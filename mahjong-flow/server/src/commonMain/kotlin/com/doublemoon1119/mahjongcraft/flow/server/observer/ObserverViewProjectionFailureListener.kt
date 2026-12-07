package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import kotlin.uuid.Uuid

/**
 * 對局內容有一部分無法依規則產生時的通知。
 *
 * 投影已降級繼續；接收端只負責記錄。
 */
fun interface ObserverViewProjectionFailureListener {
    /**
     * 回報一次降級的投影。
     *
     * @param game 投影的對局。
     * @param observerId 投影對象。
     * @param failure 規則程式碼拋出的失敗。
     */
    fun onDegradedProjection(game: Game, observerId: Uuid, failure: Throwable)
}
