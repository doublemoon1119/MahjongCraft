package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftHistoryConfig
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 排序保留政策發布與清理工作，避免較舊政策在 reload 成功後繼續刪除資料。 */
class HistoryRetentionCoordinator {
    /** 保護政策與清理工作。不與權威 store 共用鎖，也不在 store callback 內等待。 */
    private val mutex = Mutex()

    /** 目前已完成發布的不可變政策。 */
    private var policy = MinecraftHistoryConfig().retentionPolicy()

    /**
     * 在這個協調器的鎖內執行外部設定交易，交易提交時發布 [next]。
     *
     * - [publish] 收到立即發布 [next] 的函式。只能在 [publish] 執行期間、於自己的提交點同步呼叫，不得留到之後；
     *   呼叫後 [next] 已發布，之後 [publish] 拋出例外（例如提交後被取消）也不會還原；[publish] 正常返回時必須回傳 `true`。
     * - [publish] 回傳 `true` 表示已提交：[next] 一定已發布（沒有呼叫過立即發布時，在這裡發布）。
     * - [publish] 回傳 `false`，或在呼叫立即發布之前拋出例外時，保留原政策。例外照常往外傳。
     *
     * @param next 新政策。
     * @param publish 外部設定交易，不得重入此協調器。
     * @return 已發布 [next] 時為 `true`。
     */
    suspend fun apply(next: HistoryRetentionPolicy, publish: suspend (publishPolicy: () -> Unit) -> Boolean = { true }): Boolean = mutex.withLock {
        if (!publish { policy = next }) return@withLock false
        policy = next
        true
    }

    /**
     * 以固定政策執行維護。更新政策會等待此工作結束，但不阻塞執行緒。
     *
     * @param block 可取消的維護工作，不得重入 coordinator。
     * @return 工作結果。
     */
    internal suspend fun <T> withPolicy(block: suspend (HistoryRetentionPolicy) -> T): T = mutex.withLock { block(policy) }
}
