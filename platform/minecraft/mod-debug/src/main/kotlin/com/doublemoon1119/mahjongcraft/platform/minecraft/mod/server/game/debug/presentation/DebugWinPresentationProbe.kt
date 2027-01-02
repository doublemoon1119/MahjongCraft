package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationRequest
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TablePresentationSettlementListener
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinPresentationProbe
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinPresentationSettlement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.ResolvedTableContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.TableContextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.findManagedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.enqueueTickTask
import kotlinx.coroutines.CancellationException
import net.minecraft.server.MinecraftServer
import kotlin.uuid.Uuid

/**
 * 自動測試觀察和牌演出的探針：記錄各步驟、在指定步驟注入一次故障，並在演出結算前於伺服器執行緒取快照。
 *
 * - 測試可以讓某張桌子的下一次演出在某一步故意失敗；每種失敗只發生一次，發生後記錄下來。
 * - 快照在探針被呼叫的當下取得：和牌的快照在演出工作結算、釋放忙碌標記之前；結算通知在釋放之後。
 * - 結算通知可能在伺服器執行緒以外到達，所有狀態以這個物件同步。
 *
 * @property serverHolder 取得目前的伺服器。
 * @property tableContexts 解析桌子所在的世界與控制器狀態。
 * @property busyTracker 讀取桌子尚未完成的忙碌標記。
 * @property authoritativeStore 讀取桌子目前的對局，取得場次。
 */
internal class DebugWinPresentationProbe(
    private val serverHolder: ServerHolder,
    private val tableContexts: TableContextResolver,
    private val busyTracker: TablePresentationBusyTracker,
    private val authoritativeStore: AuthoritativeStateStore,
) : WinPresentationProbe,
    TablePresentationSettlementListener {
    /** 各桌的紀錄，以及還沒發生的故意失敗。 */
    private val tables = mutableMapOf<Uuid, TableRecord>()

    /**
     * 讓桌子下一次展示隱形一張牌之後丟錯。
     *
     * @param tableId 牌桌。
     * @param cancellation 為 true 時丟取消例外，否則丟一般例外。
     */
    @Synchronized
    fun armHideFault(tableId: Uuid, cancellation: Boolean) {
        record(tableId).hideFault = if (cancellation) FaultKind.CANCELLATION else FaultKind.ORDINARY
    }

    /** 讓桌子下一次贏家理牌排好之後丟一般例外。 */
    @Synchronized
    fun armReorderFault(tableId: Uuid) {
        record(tableId).reorderFault = true
    }

    /**
     * 讓桌子下一次和牌演出收尾時，第一張理牌的牌在排入恢復可見之前丟錯。理牌排好時先在那張牌排入
     * 「遠在未來的等待 → 與展示隱形步驟相等的哨兵 → 無關的移動」，所以哨兵排在展示的隱形步驟之前。
     *
     * @param tableId 牌桌。
     */
    @Synchronized
    fun armRestoreFault(tableId: Uuid) {
        record(tableId).restoreFault = RestoreFault()
    }

    /** 讓桌子下一次和牌演出的調整器鏈在最後丟一般例外。 */
    @Synchronized
    fun armAdjusterFault(tableId: Uuid) {
        record(tableId).adjusterFault = true
    }

    /**
     * 桌子下一次和牌演出排定之後，在伺服器執行緒執行一次 [action]。演出工作結束後的下一個伺服器工作就執行，這時演出還在播放。
     *
     * @param tableId 牌桌。
     * @param action 要執行的工作。
     */
    @Synchronized
    fun afterNextWinInstalled(tableId: Uuid, action: (MinecraftServer) -> Unit) {
        record(tableId).afterWinInstalled = action
    }

    /**
     * 清掉桌子的所有紀錄與還沒發生的故意失敗。
     *
     * @param tableId 牌桌。
     */
    @Synchronized
    fun clear(tableId: Uuid) {
        tables -= tableId
    }

    /**
     * 取消桌子還沒發生的故意失敗，保留已記下的觀察。對局結束時呼叫：
     *
     * - 沒觸發的故障不帶到下一場。
     * - 觀察留到自動測試自己清掉，所以對局在測試讀取之前就結束時也讀得到。
     *
     * @param tableId 牌桌。
     */
    @Synchronized
    fun disarm(tableId: Uuid) {
        val record = tables[tableId] ?: return
        record.adjusterFault = false
        record.reorderFault = false
        record.hideFault = null
        record.afterWinInstalled = null
        // 已排入哨兵的恢復可見故障保留，供測試檢查哨兵的清理，但之後不再觸發。
        record.restoreFault?.let { restore -> if (restore.targetTileId == null) record.restoreFault = null else restore.cancelled = true }
    }

    /**
     * 讀取桌子目前的紀錄。
     *
     * @param tableId 牌桌。
     * @return 呼叫當下的副本。
     */
    @Synchronized
    fun observations(tableId: Uuid): DebugWinPresentationObservations = record(tableId).let { record ->
        DebugWinPresentationObservations(
            adjusterCalls = record.adjusterCalls,
            adjusterFaultFired = record.adjusterFaultFired,
            reorderedTileIds = record.reorderedTileIds.toList(),
            reorderFaultFired = record.reorderFaultFired,
            hideFaultTileId = record.hideFaultTileId,
            hideFaultThrown = record.hideFaultThrown,
            restoreFault = record.restoreFault?.observe(),
            wins = record.wins.toList(),
            settled = record.settled.toList(),
        )
    }

    /**
     * 和牌調整器鏈的第一個調整：記錄被呼叫，原樣回傳。
     *
     * @param tableId 演出所屬的牌桌。
     * @param request 演出請求。
     * @return 原本的請求。
     */
    @Synchronized
    fun recordAdjustment(tableId: Uuid, request: WinCelebrationRequest): WinCelebrationRequest {
        record(tableId).adjusterCalls++
        return request
    }

    /**
     * 和牌調整器鏈的最後一個調整：測試要求故意失敗時丟一般例外，否則原樣回傳。
     *
     * @param tableId 演出所屬的牌桌。
     * @param request 演出請求。
     * @return 原本的請求。
     */
    fun failAdjustmentIfArmed(tableId: Uuid, request: WinCelebrationRequest): WinCelebrationRequest {
        val fire = synchronized(this) {
            val record = record(tableId)
            record.adjusterFault.also { armed ->
                if (armed) {
                    record.adjusterFault = false
                    record.adjusterFaultFired = true
                }
            }
        }
        if (fire) throw IllegalStateException("Autotest adjuster fault")
        return request
    }

    override fun afterReorderInstalled(tableId: Uuid, tileIds: List<Uuid>) {
        val (fire, restore) = synchronized(this) {
            val record = record(tableId)
            record.reorderedTileIds += tileIds
            val fire = record.reorderFault.also { if (it) record.reorderFault = false }
            if (fire) record.reorderFaultFired = true
            fire to record.restoreFault?.takeIf { it.targetTileId == null }
        }
        if (restore != null) {
            val targetId = tileIds.firstOrNull()
            val matchId = currentMatchId(tableId)
            val tile = if (targetId != null && matchId != null) findTile(matchId, targetId) else null
            if (targetId != null && matchId != null && tile != null) {
                tile.enqueueAll(steps = listOf(AnimationStep.WaitUntil(tile.level().gameTime + SENTINEL_DELAY_TICKS), restore.sentinel, restore.unrelatedMove))
                synchronized(this) {
                    restore.targetMatchId = matchId
                    restore.targetTileId = targetId
                }
            }
        }
        if (fire) throw IllegalStateException("Autotest reorder fault")
    }

    override fun afterShowcaseTileHidden(tableId: Uuid, tileId: Uuid, hideStep: AnimationStep.SetInvisible) {
        val thrown = synchronized(this) {
            val record = record(tableId)
            val fault = record.hideFault ?: return
            val thrown = when (fault) {
                FaultKind.ORDINARY -> IllegalStateException("Autotest hide fault")
                FaultKind.CANCELLATION -> CancellationException("Autotest hide cancellation")
            }
            record.hideFault = null
            record.hideFaultTileId = tileId
            record.hideFaultThrown = thrown
            thrown
        }
        throw thrown
    }

    override fun beforeVisibilityRestore(tableId: Uuid, tileId: Uuid, hideStep: AnimationStep.SetInvisible?) {
        val restore = synchronized(this) { record(tableId).restoreFault?.takeIf { it.targetTileId == tileId && !it.fired && !it.cancelled } } ?: return
        val tile = currentMatchId(tableId)?.let { matchId -> findTile(matchId, tileId) }
        val queued = tile?.queuedSteps().orEmpty()
        synchronized(this) {
            restore.fired = true
            restore.showcaseHideStep = hideStep
            restore.showcaseHideQueuedBefore = hideStep != null && queued.any { it === hideStep }
            restore.sentinelQueuedBefore = queued.any { it === restore.sentinel }
            restore.sentinelBeforeShowcaseHide = queued.indexOfFirst { it === restore.sentinel }.let { sentinel ->
                sentinel >= 0 && sentinel < queued.indexOfFirst { it === hideStep }
            }
        }
        tile?.isInvisible = true
        throw IllegalStateException("Autotest restore fault")
    }

    override fun winPresentationSettled(tableId: Uuid, settlement: WinPresentationSettlement) {
        val resolved = resolve(tableId)
        val matchId = currentMatchId(tableId)
        val tileIds = settlement.celebratedTileIds + settlement.hiddenTiles.keys + synchronized(this) { record(tableId).reorderedTileIds }
        val snapshot = DebugWinSettledSnapshot(
            settlement = settlement,
            gameTime = resolved?.world?.gameTime,
            presentationBusyUntilGameTime = resolved?.tableState?.presentationBusyUntilGameTime,
            continuingBusyUntilGameTime = resolved?.tableState?.continuingWinPresentationBusyUntilGameTime,
            pendingOperations = busyTracker.pendingOperations(tableId),
            tiles = tileIds.associateWith { tileId -> matchId?.let { findTile(it, tileId) }?.let(::tileSnapshot) },
        )
        val afterInstalled = synchronized(this) {
            val record = record(tableId)
            record.wins += snapshot
            record.afterWinInstalled.also { record.afterWinInstalled = null }
        } ?: return
        serverHolder.current()?.let { server -> server.enqueueTickTask { afterInstalled(server) } }
    }

    override fun onSettled(venueId: Uuid, matchId: Uuid, operation: String, failure: Throwable?) {
        val settled = DebugSettledWork(matchId, operation, failure, busyTracker.pendingOperations(venueId))
        synchronized(this) { record(venueId).settled += settled }
    }

    /**
     * 取得桌子的紀錄，沒有時建立。呼叫端必須持有這個物件的鎖。
     *
     * @param tableId 牌桌。
     * @return 紀錄。
     */
    private fun record(tableId: Uuid): TableRecord = tables.getOrPut(tableId) { TableRecord() }

    /**
     * 解析桌子所在的世界與控制器狀態。在伺服器執行緒呼叫。
     *
     * @param tableId 牌桌。
     * @return 桌子情境。伺服器沒有執行或找不到桌子時為 null。
     */
    private fun resolve(tableId: Uuid): ResolvedTableContext? = serverHolder.current()?.let { server -> tableContexts.resolve(server, tableId, "debugWinPresentationProbe") }

    /**
     * 桌子目前這一場。
     *
     * @param tableId 牌桌。
     * @return 場次。桌子沒有對局時為 null。
     */
    private fun currentMatchId(tableId: Uuid): Uuid? = authoritativeStore.state.value.games[tableId]?.matchId

    /**
     * 在伺服器的世界找一場的一張牌。在伺服器執行緒呼叫。
     *
     * @param matchId 牌所屬的場次。
     * @param tileId 邏輯牌識別碼。
     * @return 牌。找不到時為 null。
     */
    private fun findTile(matchId: Uuid, tileId: Uuid): MahjongTileEntity? = serverHolder.current()?.let { server -> findManagedTile(server, matchId, tileId) }

    /**
     * 取一張牌的快照。在伺服器執行緒呼叫。
     *
     * @param tile 牌。
     * @return 快照。
     */
    private fun tileSnapshot(tile: MahjongTileEntity): DebugTileSnapshot = DebugTileSnapshot(
        invisible = tile.isInvisible,
        nonBlockingUntilGameTime = tile.nonBlockingPresentationUntilGameTime,
        queuedSteps = tile.queuedSteps(),
    )

    /** 注入的故障種類。 */
    private enum class FaultKind {
        /** 一般例外。 */
        ORDINARY,

        /** 取消例外。 */
        CANCELLATION,
    }

    /** 一張桌子的紀錄，以及還沒發生的故意失敗。 */
    private class TableRecord {
        /** 調整器鏈被呼叫的次數。 */
        var adjusterCalls = 0

        /** 調整器鏈是否要故意失敗。 */
        var adjusterFault = false

        /** 調整器鏈的故障是否觸發過。 */
        var adjusterFaultFired = false

        /** 理牌排好的牌，依呼叫順序。 */
        val reorderedTileIds = mutableListOf<Uuid>()

        /** 理牌是否要故意失敗。 */
        var reorderFault = false

        /** 理牌的故障是否觸發過。 */
        var reorderFaultFired = false

        /** 讓牌隱形的那一步要怎麼故意失敗。 */
        var hideFault: FaultKind? = null

        /** 展示隱形的故障觸發時的那張牌。 */
        var hideFaultTileId: Uuid? = null

        /** 展示隱形的故障丟出的例外。 */
        var hideFaultThrown: Throwable? = null

        /** 恢復可見的故障。 */
        var restoreFault: RestoreFault? = null

        /** 下一次和牌演出排定之後要執行的工作。 */
        var afterWinInstalled: ((MinecraftServer) -> Unit)? = null

        /** 和牌演出結算前的快照。 */
        val wins = mutableListOf<DebugWinSettledSnapshot>()

        /** 呈現工作的結算通知。 */
        val settled = mutableListOf<DebugSettledWork>()
    }

    /** [SENTINEL_DELAY_TICKS] 所在的伴生物件。 */
    private companion object {
        /** 哨兵前的等待距離理牌當下的遊戲刻數，遠在測試結束之後。 */
        const val SENTINEL_DELAY_TICKS = 200_000L
    }
}

/**
 * 恢復可見故障的設定與觀察結果。
 *
 * @property sentinel 排在展示隱形步驟之前、與它相等的哨兵。
 * @property unrelatedMove 排在哨兵之後的無關移動。
 */
internal class RestoreFault {
    /** 與展示的隱形步驟相等的哨兵，是另一個物件。 */
    val sentinel = AnimationStep.SetInvisible(true)

    /** 哨兵之後的無關移動。 */
    val unrelatedMove = AnimationStep.Teleport(0.0, -64.0, 0.0, 0f)

    /** 排入哨兵的牌。理牌還沒排好時為 null。 */
    @Volatile
    var targetTileId: Uuid? = null

    /** 排入哨兵的牌所屬的場次。理牌還沒排好時為 null。 */
    @Volatile
    var targetMatchId: Uuid? = null

    /** 故障是否觸發過。 */
    @Volatile
    var fired = false

    /** 對局結束時還沒觸發，之後不再觸發。 */
    @Volatile
    var cancelled = false

    /** 故障觸發時那張牌的展示隱形步驟。 */
    @Volatile
    var showcaseHideStep: AnimationStep.SetInvisible? = null

    /** 故障觸發前，展示的隱形步驟（同一個物件）是否還在佇列。 */
    @Volatile
    var showcaseHideQueuedBefore = false

    /** 故障觸發前，哨兵是否在佇列。 */
    @Volatile
    var sentinelQueuedBefore = false

    /** 故障觸發前，哨兵是否排在展示的隱形步驟之前。 */
    @Volatile
    var sentinelBeforeShowcaseHide = false

    /**
     * 取目前狀態的副本。呼叫端必須持有探針的鎖。
     *
     * @return 副本，保留步驟物件本身。
     */
    fun observe(): DebugRestoreFaultObservation = DebugRestoreFaultObservation(
        sentinel = sentinel,
        unrelatedMove = unrelatedMove,
        targetTileId = targetTileId,
        targetMatchId = targetMatchId,
        fired = fired,
        showcaseHideStep = showcaseHideStep,
        showcaseHideQueuedBefore = showcaseHideQueuedBefore,
        sentinelQueuedBefore = sentinelQueuedBefore,
        sentinelBeforeShowcaseHide = sentinelBeforeShowcaseHide,
    )
}

/**
 * [RestoreFault] 在讀取當下的副本。
 *
 * @property sentinel 哨兵步驟物件。
 * @property unrelatedMove 哨兵之後的無關移動。
 * @property targetTileId 排入哨兵的牌。理牌還沒排好時為 null。
 * @property targetMatchId 排入哨兵的牌所屬的場次。理牌還沒排好時為 null。
 * @property fired 故障是否觸發過。
 * @property showcaseHideStep 故障觸發時那張牌的展示隱形步驟。
 * @property showcaseHideQueuedBefore 故障觸發前，展示的隱形步驟是否還在佇列。
 * @property sentinelQueuedBefore 故障觸發前，哨兵是否在佇列。
 * @property sentinelBeforeShowcaseHide 故障觸發前，哨兵是否排在展示的隱形步驟之前。
 */
internal data class DebugRestoreFaultObservation(
    val sentinel: AnimationStep.SetInvisible,
    val unrelatedMove: AnimationStep.Teleport,
    val targetTileId: Uuid?,
    val targetMatchId: Uuid?,
    val fired: Boolean,
    val showcaseHideStep: AnimationStep.SetInvisible?,
    val showcaseHideQueuedBefore: Boolean,
    val sentinelQueuedBefore: Boolean,
    val sentinelBeforeShowcaseHide: Boolean,
)

/**
 * [DebugWinPresentationProbe] 的紀錄副本。
 *
 * @property adjusterCalls 調整器鏈被呼叫的次數。
 * @property adjusterFaultFired 調整器鏈的故障是否觸發過。
 * @property reorderedTileIds 理牌排好的牌。
 * @property reorderFaultFired 理牌的故障是否觸發過。
 * @property hideFaultTileId 展示隱形的故障觸發時的那張牌。沒有觸發時為 null。
 * @property hideFaultThrown 展示隱形的故障丟出的例外。沒有觸發時為 null。
 * @property restoreFault 恢復可見的故障在讀取當下的副本。沒有要求時為 null。
 * @property wins 和牌演出結算前的快照。
 * @property settled 呈現工作的結算通知。
 */
internal data class DebugWinPresentationObservations(
    val adjusterCalls: Int,
    val adjusterFaultFired: Boolean,
    val reorderedTileIds: List<Uuid>,
    val reorderFaultFired: Boolean,
    val hideFaultTileId: Uuid?,
    val hideFaultThrown: Throwable?,
    val restoreFault: DebugRestoreFaultObservation?,
    val wins: List<DebugWinSettledSnapshot>,
    val settled: List<DebugSettledWork>,
)

/**
 * 和牌演出收尾完成、結算之前的伺服器端快照。
 *
 * @property settlement 演出安裝與收尾的內容。
 * @property gameTime 當下的世界遊戲時間。找不到桌子時為 null。
 * @property presentationBusyUntilGameTime 整桌時間軸的期限。找不到桌子時為 null。
 * @property continuingBusyUntilGameTime 續打時間軸的期限。找不到桌子時為 null。
 * @property pendingOperations 桌子尚未完成的忙碌標記的工作名稱。
 * @property tiles 動到的牌的快照。找不到的牌為 null。
 */
internal data class DebugWinSettledSnapshot(
    val settlement: WinPresentationSettlement,
    val gameTime: Long?,
    val presentationBusyUntilGameTime: Long?,
    val continuingBusyUntilGameTime: Long?,
    val pendingOperations: List<String>,
    val tiles: Map<Uuid, DebugTileSnapshot?>,
)

/**
 * 一張牌的快照。
 *
 * @property invisible 是否隱形。
 * @property nonBlockingUntilGameTime 不阻塞整桌的租約期限。
 * @property queuedSteps 佇列中尚未執行的步驟，保留步驟物件本身。
 */
internal data class DebugTileSnapshot(
    val invisible: Boolean,
    val nonBlockingUntilGameTime: Long,
    val queuedSteps: List<AnimationStep<*>>,
)

/**
 * 一份呈現工作的結算通知。
 *
 * @property matchId 工作所屬場次。
 * @property operation 工作名稱。
 * @property failure 本體丟出的例外。沒有時為 null。
 * @property pendingOperations 通知當下桌子尚未完成的忙碌標記的工作名稱。
 */
internal data class DebugSettledWork(
    val matchId: Uuid,
    val operation: String,
    val failure: Throwable?,
    val pendingOperations: List<String>,
)
