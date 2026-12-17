package com.doublemoon1119.mahjongcraft.flow.server.game.command

import com.doublemoon1119.mahjongcraft.flow.server.game.step.GameplayAdmission
import kotlinx.coroutines.CompletableDeferred

/**
 * 測試用的遊戲推進准許，由測試開關。
 *
 * @param initiallyOpen 一開始是否准許。
 */
internal class ControlledGameplayAdmission(initiallyOpen: Boolean) : GameplayAdmission {
    /** 現在是否准許。 */
    private var open = initiallyOpen

    /** 下一次准許時完成。 */
    private var reopened = CompletableDeferred<Unit>()

    override fun isOpen(): Boolean = open

    override suspend fun awaitOpen() {
        while (!open) reopened.await()
    }

    /** 不再准許。 */
    fun close() {
        open = false
        if (reopened.isCompleted) reopened = CompletableDeferred()
    }

    /** 准許，並讓等待的協程恢復。 */
    fun open() {
        open = true
        reopened.complete(Unit)
    }
}
