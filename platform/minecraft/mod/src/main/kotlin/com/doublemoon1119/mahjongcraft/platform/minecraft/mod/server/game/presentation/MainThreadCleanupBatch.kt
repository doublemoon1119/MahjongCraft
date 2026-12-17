package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.CleanupSteps
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * 以一個收尾步驟切到 [main]，在同一段主執行緒工作內執行 [block]。
 *
 * - 派送不受呼叫端取消影響：排進主執行緒後、開始執行前呼叫端被取消，[block] 仍執行一次。
 * - 返回呼叫端時才發現的取消不重做 [block]，由收尾步驟記下後丟出。
 *
 * @param name 步驟名稱。
 * @param main 伺服器主執行緒的 dispatcher。
 * @param block 在主執行緒依序執行的同步工作。
 * @return [block] 正常返回時為 true。
 */
internal suspend fun CleanupSteps.runOnMainThread(name: String, main: CoroutineDispatcher, block: () -> Unit): Boolean = step(name) {
    withContext(NonCancellable + main) { block() }
}
