package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.ObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewReplicator
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

/**
 * 在伺服器主執行緒執行 [ObserverViewReplicator] 的場地同步，因為送出前的確認與送出需要讀取世界與連線。
 *
 * @property dispatchers 提供伺服器主執行緒排程器。
 * @property replicator 依權威狀態同步每條連線的共用服務。第一次同步時才取得。
 */
class MainThreadObserverVenueSynchronizer(
    private val dispatchers: CoroutineDispatchers,
    private val replicator: Lazy<ObserverViewReplicator>,
) : ObserverVenueSynchronizer {
    override suspend fun synchronize(venueId: Uuid, correctDecision: Boolean) = withContext(dispatchers.main) {
        replicator.value.synchronize(venueId, correctDecision)
    }

    override suspend fun correctAll() = withContext(dispatchers.main) {
        replicator.value.correctAll()
    }
}
