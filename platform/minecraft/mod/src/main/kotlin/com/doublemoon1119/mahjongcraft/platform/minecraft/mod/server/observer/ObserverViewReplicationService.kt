package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverResultDelivery
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewReplicator
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.result.MatchResultFactSink
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.SessionBackgroundScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement.ObserverResultPublication
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.ObserverResultPacketSender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.ResultNameDescriptors
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.ObserverConnectionListener
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableInteractionHolders
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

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
 * @property delivery 記錄式送出的收件記錄與移除標記。登記它的事件，工作階段結束時一併清除。
 * @property results 局結算與終局結果的交付。連線登記時以連線成為目前連線之前讀到的終局水位建立帳本，每次 tick 結束時送出結果。
 * @property store 權威狀態。提供終局水位，工作階段期間把終局事實交給 [publication]。
 * @property publication 終局事實的擷取與取用。每次 tick 結束、送出結果之前先取用。
 * @property resultSender 結果封包的送出管道，保存各連線已收過的名稱描述。
 * @property resultNames 各場的名稱描述。
 * @property handOrders 本人手牌排列的交付。連線登記時建立交付狀態，每次 tick 結束時回收紀錄並補送落後的連線。
 */
class ObserverViewReplicationService(
    private val scope: SessionBackgroundScope,
    private val dispatchers: CoroutineDispatchers,
    private val replicator: ObserverViewReplicator,
    private val connections: ObserverConnectionRegistry,
    private val holders: TableInteractionHolders,
    private val delivery: TableStateDelivery,
    private val results: ObserverResultDelivery,
    private val store: AuthoritativeStateStore,
    private val publication: ObserverResultPublication,
    private val resultSender: ObserverResultPacketSender,
    private val resultNames: ResultNameDescriptors,
    private val handOrders: HandOrderDelivery,
) {
    /** 記錄同步失敗。 */
    private val logger = mahjongCraftLogger(ObserverViewReplicationService::class)

    /** 連線成為目前連線之前讀到的終局水位，以玩家索引。在連線通知中取出並移除，供登記帳本使用。 */
    private val connectingWatermarks = mutableMapOf<Uuid, Long>()

    /** 是否已有一次 tick 觸發的同步尚未結束。 */
    private var tickRoundInProgress = false

    /**
     * 登記連線事件與每次 tick 結束時的同步。
     *
     * @param events 登記事件用的伺服器事件來源。
     */
    fun registerEvents(events: ServerEvents) {
        connections.addListener(
            listener = object : ObserverConnectionListener {
                override fun connecting(observerId: Uuid) {
                    connectingWatermarks[observerId] = store.matchResultWatermark()
                }

                override fun connected(connection: MinecraftObserverConnection) {
                    val watermark = checkNotNull(connectingWatermarks.remove(connection.observerId)) { "A connection was not prepared" }
                    results.register(connection, watermark)
                }

                override fun disconnected(connection: MinecraftObserverConnection) = results.unregister(connection)
            },
        )
        connections.addListener(handOrders)
        connections.registerEvents(events)
        delivery.registerEvents(events)
        resultSender.registerEvents(events)
        events.onServerTickEnd {
            try {
                publication.drain()
                results.drain()
            } catch (failure: Exception) {
                logger.error("Observer result delivery failed", failure)
            }
        }
        events.onServerTickEnd {
            try {
                handOrders.tick()
            } catch (failure: Exception) {
                logger.error("Hand order delivery failed", failure)
            }
        }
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

    /** 開始接收終局事實並開始同步。協程隨伺服器工作階段的作用域一起結束；一輪失敗時記錄下來，之後的變更照常觸發下一輪。 */
    fun startSession() {
        store.setMatchResultFactSink(publication)
        scope.launch(dispatchers.main) { replicator.run { failure -> logger.error("Observer view replication round failed", failure) } }
    }

    /** 停止接收終局事實，清除同步狀態、結果交付、手牌排列紀錄、連線、點擊記錄、收件記錄與移除標記，讓下一個工作階段從頭同步。 */
    suspend fun stopSession() {
        replicator.clearAll()
        store.setMatchResultFactSink(MatchResultFactSink.NONE)
        results.clear()
        publication.clear()
        connectingWatermarks.clear()
        resultSender.clear()
        resultNames.clear()
        handOrders.clearAll()
        connections.clear()
        holders.clear()
        delivery.clearAll()
    }
}
