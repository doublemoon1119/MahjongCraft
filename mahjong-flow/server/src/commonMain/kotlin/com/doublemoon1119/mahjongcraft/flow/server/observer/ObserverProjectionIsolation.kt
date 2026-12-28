package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.isIsolatableInSynchronousCall
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import kotlin.uuid.Uuid

/**
 * 為觀察者投影執行規則提供的程式碼。可隔離的失敗通知後回傳 `null`，不可隔離的失敗往外傳。
 *
 * @param T 投影結果的型別。
 * @param game 投影的對局。
 * @param observerId 觀察者。
 * @param failurePolicy 判斷失敗能否隔離。
 * @param failureListener 降級時的通知。
 * @param block 對規則程式碼的呼叫。
 * @return [block] 的結果，或失敗已隔離時的 `null`。
 */
internal inline fun <T : Any> isolatedProjection(
    game: Game,
    observerId: Uuid,
    failurePolicy: ExtensionFailurePolicy,
    failureListener: ObserverViewProjectionFailureListener,
    block: () -> T?,
): T? = try {
    block()
} catch (failure: Throwable) {
    if (!failurePolicy.isIsolatableInSynchronousCall(failure)) throw failure
    failureListener.onDegradedProjection(game, observerId, failure)
    null
}
