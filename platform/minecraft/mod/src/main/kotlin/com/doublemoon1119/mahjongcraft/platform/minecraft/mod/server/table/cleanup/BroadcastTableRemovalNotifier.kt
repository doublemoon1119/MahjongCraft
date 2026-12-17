package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewReplicator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableInteractionHolders
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDeliveryEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateTicket
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

/**
 * 桌子清理前保留追蹤者的連線，清理後把失效通知交給觀察者同步。
 *
 * 通知的收件連線包含：
 *
 * - 清理前追蹤原位置的玩家當時的連線；
 * - 清理交易實際移除的房間或對局中的真人，取清理完成、登記失效時的連線；
 * - 觀察者同步的帳本中送過這張桌子視圖的連線；
 * - 交付當下仍追蹤原位置、或仍持有原來源點擊記錄的連線；
 * - 收件記錄中的連線：經記錄式送出收過這張桌子的阻擋標示、角色外觀或決策的連線，由送出端在確認移除仍有效的同一段交付中取出。
 *
 * 確定移除時同時刪除仍屬於被移除來源的本人手牌排列紀錄。
 *
 * 實際只送給仍是玩家目前連線的對象。送出時同 ID 的新登記可能已存在，移除仍送出，新登記的內容排在它之後。已確定的移除保留到失效請求
 * 完成（交付、拒送、來源無效、被同桌較新的確定取代或同步狀態清除）才釋放；交付工作被取消時不釋放，失效仍在待辦，之後由伺服器
 * tick 驅動的同步重試。
 *
 * @property delivery 桌況與移除通知的交付來源檢查。
 * @property environment 已發布位置與主執行緒追蹤查詢。
 * @property replicator 依權威狀態同步視圖並序列交付失效通知。
 * @property connections 玩家目前的連線。
 * @property holders 剛直接操作過麻將桌的玩家。
 * @property scope 目前 server session 的工作作用域。
 * @property dispatchers 伺服器主執行緒排程器。
 * @property handOrders 本人手牌排列的紀錄與交付。
 */
internal class BroadcastTableRemovalNotifier(
    private val delivery: TableStateDelivery,
    private val environment: TableStateDeliveryEnvironment,
    private val replicator: ObserverViewReplicator,
    private val connections: ObserverConnectionRegistry,
    private val holders: TableInteractionHolders,
    private val scope: AppCoroutineScope,
    private val dispatchers: CoroutineDispatchers,
    private val handOrders: HandOrderDelivery,
) : TableRemovalNotifier {
    /** 記錄已完成權威清理但未能交付的通知，不回復已提交狀態。 */
    private val logger = mahjongCraftLogger(BroadcastTableRemovalNotifier::class)

    override suspend fun capture(tableId: Uuid): TableRemovalNotification? = withContext(dispatchers.main) {
        val ticket = delivery.capture(tableId) ?: return@withContext null
        TableRemovalNotification(ticket, trackingConnections(ticket))
    }

    override fun isCurrent(notification: TableRemovalNotification): Boolean = delivery.hasSameSource(notification.ticket)

    override fun beginRemoval(notification: TableRemovalNotification): Boolean = delivery.beginRemoval(notification.ticket)

    override fun completeRemoval(notification: TableRemovalNotification, removedPlayerIds: Set<Uuid>) {
        val ticket = notification.ticket
        if (!delivery.commitRemoval(ticket)) {
            logger.warn("Skipped removal delivery for table {} request {} because its cleanup was superseded", ticket.tableId, ticket.requestId)
            return
        }
        handOrders.clear(ticket)
        val completion = replicator.requestVenueInvalidation(
            id = ticket.tableId,
            capturedConnections = notification.connections + removedPlayerIds.mapNotNullTo(mutableSetOf(), connections::current),
            requestId = ticket.requestId,
            isStillValid = { delivery.isRemovalCommitted(ticket) },
            qualifiedConnections = { trackingConnections(ticket) + holders.takeConnectionsHolding(ticket) },
        )
        completion.invokeOnCompletion { delivery.settleRemoval(ticket) }
        scope.launch(dispatchers.main) {
            replicator.replicateUntilFinished(completion) { failure ->
                logger.error("Table removal delivery failed for table {} request {}", ticket.tableId, ticket.requestId, failure)
            }
        }
    }

    override fun cancelRemoval(notification: TableRemovalNotification) {
        delivery.finishRemoval(notification.ticket)
    }

    /** 目前追蹤原位置的玩家的連線。必須在伺服器主執行緒呼叫。 */
    private fun trackingConnections(ticket: TableStateTicket): Set<ObserverConnection> = environment.trackingObservers(ticket.entry).mapNotNullTo(mutableSetOf(), connections::current)
}
