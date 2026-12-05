package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewReplicator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.SessionBackgroundScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import kotlinx.coroutines.launch

/**
 * 在伺服器工作階段期間驅動 [ObserverViewReplicator]。
 *
 * - 同步器在權威狀態改變或有新要求時自己跑一輪；每次 tick 結束時再跑一輪，讓追蹤範圍、距離與連線的變化也被發現。
 *   內容與上次送出的相同時不送封包。
 * - 每一輪都在 [CoroutineDispatchers.main]（伺服器 tick 佇列）上執行，因為受眾查詢需要讀取世界狀態。
 * - [tickRoundInProgress] 只避免 tick 比同步更快時堆積重複工作。實際的互斥由 [ObserverViewReplicator] 負責。
 *
 * @property scope 執行工作階段同步工作的背景作用域。關服時直接取消，不等待同步完成。
 * @property dispatchers 提供伺服器主執行緒排程器。
 * @property replicator 依權威狀態同步每條連線視圖的共用服務。
 * @property connections 玩家目前的連線。
 * @property holders 剛直接操作過麻將桌的玩家。
 * @property delivery 舊通道的收件記錄。
 */
class ObserverViewReplicationService(
    private val scope: SessionBackgroundScope,
    private val dispatchers: CoroutineDispatchers,
    private val replicator: ObserverViewReplicator,
    private val connections: ObserverConnectionRegistry,
    private val holders: TableInteractionHolders,
    private val delivery: TableStateDelivery,
) {
    /** 記錄同步失敗。 */
    private val logger = mahjongCraftLogger(ObserverViewReplicationService::class)

    /** 是否已有一次 tick 觸發的同步尚未結束。 */
    private var tickRoundInProgress = false

    /**
     * 登記連線事件與每次 tick 結束時的同步。
     *
     * @param events 登記事件用的伺服器事件來源。
     */
    fun registerEvents(events: ServerEvents) {
        connections.registerEvents(events)
        delivery.registerEvents(events)
        events.onServerTickEnd {
            if (tickRoundInProgress) return@onServerTickEnd
            tickRoundInProgress = true
            scope.launch(dispatchers.main) {
                try {
                    replicator.replicate()
                } finally {
                    tickRoundInProgress = false
                }
            }
        }
    }

    /** 開始同步。協程隨伺服器工作階段的作用域一起結束；一輪失敗時記錄下來，之後的變更照常觸發下一輪。 */
    fun startSession() {
        scope.launch(dispatchers.main) { replicator.run { failure -> logger.error("Observer view replication round failed", failure) } }
    }

    /** 清除同步狀態、連線、點擊記錄與舊通道收件記錄，讓下一個工作階段從頭同步。 */
    suspend fun stopSession() {
        replicator.clearAll()
        connections.clear()
        holders.clear()
        delivery.clearRecordedRecipients()
    }
}
