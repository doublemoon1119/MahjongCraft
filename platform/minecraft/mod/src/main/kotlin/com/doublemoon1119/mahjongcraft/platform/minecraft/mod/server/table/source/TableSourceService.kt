package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source

import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableControllerState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.findComplete
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.MatchSettlementPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.PresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.TableContextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningControls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.OutstandingVenueWork
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.MatchSettlementReplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableSnapshotPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.TableAdoption
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.TableAdoptionStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.TableCleanupQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup.TableWorldEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.TablePropRefreshQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.state.TableSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.state.TableSourceRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.uuid.Uuid

/**
 * 依桌子的登記與消失維護 [TableSourceRegistry]，並在桌子登記後重建它的桌面。都在伺服器主執行緒執行。
 *
 * - 登記（[onRegistered]）：桌子改為等待重建時當場嘗試重建；同一張桌子原本在別的位置時，先清掉那個位置的世界內容。
 * - 重建：不等待地持有場地的寫入（見 [AuthoritativeStateStore.tryWriteVenue]），持有期間依序確認仍在等待同一次重建、
 *   位置項目與控制點都還在，結束場地舊的開局，清掉桌子在世界中的實體，以目前的權威狀態擺出整個桌面（場地沒有對局時
 *   只清除），然後讓場地以新的識別碼可用。持有期間沒有掛起，所以這段期間沒有其他寫入，也沒有其他寫入排入的呈現。
 * - 讀檔後第一次登記、桌面紀錄的條件都成立時，不清掉重擺，直接接手存檔中的桌面（見 [TableAdoption]）：保留紀錄的保存名單中的
 *   實體，只移除桌子附近不在名單內的這張桌子的實體；
 *   存檔中的實體還沒全部載入時維持等待。接手同樣在持有場地寫入期間完成，之後才讓場地以新的識別碼可用。
 * - 讀檔時已結束、還沒回房的場次（[MatchSettlementReplays]）：桌子這次執行期第一次可用時，仍持有場地寫入，
 *   重建的一律重新排出整場結算面板；接手的在保存名單中有這一場、還沒結束的面板時不重新排出，把整桌呈現期限延長到面板結束，
 *   否則重新排出。之後同一場再重建不再排出。
 * - 場地正被持有或重建失敗時維持等待，每個 tick 結束時再試。
 * - 消失（[onLost]）或搬到別處（從可用改為等待重建）：場地改為不可用，並把一次決策計時的暫停排入這張桌子的
 *   [TableCleanupQueue]，不等定期處理。
 * - 重建完成後同樣把計時調整排入 [TableCleanupQueue]，並重新整理桌面物件（例如等待室的物件）；之後的推進由定期處理接手。
 * - 計時的暫停與調整和桌子的權威清理排在同一個佇列，依發生順序逐一執行：
 *   - 消失之後才排入的清理（例如移除對局）在暫停與它的同步完成後才開始，所以玩家的提示與倒數一定先因暫停收起，之後才看到移除；
 *   - 桌子很快回來時，計時也會先停一次再從剩餘時間繼續。
 *
 * @property sources 桌子的來源狀態。
 * @property locations 桌子位置索引。
 * @property store 持有場地寫入。
 * @property openingControls 重建前結束場地舊的開局。
 * @property worldEntities 清除桌子在世界中的實體。
 * @property matchLookup 讀取場地目前的對局。
 * @property snapshotPresenter 以目前狀態擺出整個桌面。
 * @property contextResolver 解析桌子所在的世界。
 * @property availabilityService 依場地可用狀態暫停或恢復決策計時。
 * @property tablePropRefreshQueue 重建完成後重新整理桌面物件。
 * @property cleanupQueue 與桌子的權威清理依序執行計時的暫停與調整。
 * @property adoption 讀檔後判斷並接手存檔中的桌面。
 * @property outstanding 重建後忘記場地先前中斷的呈現。
 * @property settlementReplays 讀檔時已結束、還沒回房的場次。
 * @property settlementReplay 重新排出整場結算面板。
 */
class TableSourceService(
    private val sources: TableSourceRegistry,
    private val locations: TableLocationRegistry,
    private val store: AuthoritativeStateStore,
    private val openingControls: OpeningControls,
    private val worldEntities: TableWorldEntities,
    private val matchLookup: PresentationMatchLookup,
    private val snapshotPresenter: TableSnapshotPresenter,
    private val contextResolver: TableContextResolver,
    private val availabilityService: GameDecisionAvailabilityService,
    private val tablePropRefreshQueue: TablePropRefreshQueue,
    private val cleanupQueue: TableCleanupQueue,
    private val adoption: TableAdoption,
    private val outstanding: OutstandingVenueWork,
    private val settlementReplays: MatchSettlementReplays,
    private val settlementReplay: MatchSettlementReplay,
) : TableSourceEvents {
    /** 記錄重建與消失。 */
    private val logger = mahjongCraftLogger(TableSourceService::class)

    /** 目前的伺服器。沒有 session 時為 null，不重建。 */
    private var activeServer: MinecraftServer? = null

    /**
     * 登記每個 tick 結束時重試等待中的重建。
     *
     * @param events 登記事件用的伺服器事件來源。
     */
    fun registerEvents(events: ServerEvents) {
        events.onServerTickEnd { server -> if (server === activeServer) retryPending(server) }
    }

    /**
     * 開始一個伺服器 session：之前的來源狀態全部清除，之後登記的桌子才重建。
     *
     * @param server 目前的伺服器。
     */
    fun startSession(server: MinecraftServer) {
        sources.clear()
        adoption.reset()
        settlementReplays.start(store.published.value.snapshot.games.values)
        activeServer = server
    }

    /** 結束伺服器 session，清除來源狀態。 */
    fun stopSession() {
        activeServer = null
        sources.clear()
        adoption.reset()
        settlementReplays.clear()
    }

    /**
     * 桌子以 [entry] 登記之後呼叫。改為等待重建時當場嘗試重建。
     *
     * @param server 目前的伺服器。
     * @param entry 登記後的位置項目。
     */
    override fun onRegistered(server: MinecraftServer, entry: TableLocationEntry) {
        if (server !== activeServer) return
        val previous = sources.get(entry.tableId)
        val pending = sources.register(entry) ?: return
        if (previous is TableSource.Ready) pauseTimers(entry.tableId)
        if (previous != null && previous.entry.location != entry.location) clearAt(server, previous.entry)
        rebuild(server, pending)
    }

    /**
     * 桌子在 [entry] 消失之後呼叫：目前的來源就是這個項目時場地改為不可用，並排入它的決策計時暫停。呼叫端之後排入的清理在暫停之後執行。
     *
     * @param entry 消失時的位置項目。
     */
    override fun onLost(entry: TableLocationEntry) {
        sources.markLost(entry) ?: return
        logger.debug("Mahjong table {} at {} is unavailable until it returns", entry.tableId, entry.location)
        pauseTimers(entry.tableId)
    }

    override fun tracks(entry: TableLocationEntry): Boolean = sources.get(entry.tableId)?.entry === entry

    /**
     * 重試所有等待中的重建。
     *
     * @param server 目前的伺服器。
     */
    private fun retryPending(server: MinecraftServer) {
        sources.pending().values.forEach { pending -> rebuild(server, pending) }
    }

    /**
     * 嘗試重建一張等待中的桌子，見類別說明。
     *
     * @param server 目前的伺服器。
     * @param pending 讀到的等待狀態。
     */
    private fun rebuild(server: MinecraftServer, pending: TableSource.Pending) {
        val entry = pending.entry
        val activated = try {
            runWithoutSuspending { store.tryHoldVenue(entry.tableId) { rebuildHolding(server, pending) } } == true
        } catch (failure: IllegalStateException) {
            logger.warn("Failed to rebuild Mahjong table {} at {}; retrying on the next tick", entry.tableId, entry.location, failure)
            false
        }
        if (activated) {
            logger.debug("Rebuilt Mahjong table {} at {}", entry.tableId, entry.location)
            tablePropRefreshQueue.enqueue(server, entry.tableId)
            reconcileTimers(entry.tableId)
        }
    }

    /**
     * 持有場地寫入時的重建本體。
     *
     * @param server 目前的伺服器。
     * @param pending 讀到的等待狀態。
     * @return 場地已可用時為 true；不再是同一次等待、控制點不在或等待存檔中的實體載入時為 false。
     * @throws IllegalStateException 擺出桌面失敗時。
     */
    private fun rebuildHolding(server: MinecraftServer, pending: TableSource.Pending): Boolean {
        val entry = pending.entry
        if (sources.get(entry.tableId) != pending || locations.get(entry.tableId) !== entry) return false
        val world = contextResolver.resolveWorld(server, entry.location) ?: return false
        val pos = BlockPos(entry.location.x, entry.location.y, entry.location.z)
        val table = MahjongTableLookup.findComplete(world, pos, entry.tableId) ?: return false
        val saved = when (val step = adoption.prepare(server, world, entry, table.facing)) {
            TableAdoptionStep.Wait -> return false
            is TableAdoptionStep.Rebuild -> step.presented
            is TableAdoptionStep.Adopt -> {
                val activation = sources.nextActivation()
                sources.rebuilding(entry.tableId, activation) {
                    adoption.adopt(server, world, pos, step, checkNotNull(sources.spawnStamp(entry.tableId)))
                }
                if (!sources.activate(entry.tableId, pending.attempt, activation)) return false
                val key = step.record.presented?.presentationKey
                replaySettlement(entry.tableId, table.state) {
                    step.members.filterIsInstance<MatchSettlementPresentationEntity>()
                        .filter { key != null && it.isBoundTo(key) && it.endGameTime > world.gameTime }
                        .maxOfOrNull { it.endGameTime }
                }
                return true
            }
        }
        openingControls.current(entry.tableId)?.let(openingControls::retire)
        worldEntities.clear(world, entry.tableId, pos)
        // 桌上的演出已隨清除消失，控制方塊存下的呈現期限一併收回，不論場地有沒有對局，不留下看不見的忙碌。
        table.state.endPresentations(world.gameTime)
        outstanding.repaired(entry.tableId)
        val activation = sources.nextActivation()
        sources.rebuilding(entry.tableId, activation) {
            matchLookup.currentGame(entry.tableId)?.let { game ->
                check(snapshotPresenter.present(server, game, previous = saved?.arrangementFor(game))) { "Could not lay out the table of game ${game.id}" }
            }
        }
        if (!sources.activate(entry.tableId, pending.attempt, activation)) return false
        replaySettlement(entry.tableId, table.state) { null }
        return true
    }

    /**
     * 桌子剛可用、仍持有場地寫入時，為讀檔時已結束的場次決定是否重新排出整場結算面板，見類別說明。
     *
     * - 接手的實體中有這一場還沒結束的面板時不重新排出，把整桌呈現期限延長到面板結束，回房等面板播完。
     * - 否則重新排出。呈現工作被接受時，加入當下已取得忙碌標記，之後才完成讀檔時取得的 lease，回房不會插在兩者之間。
     *
     * @param venueId 場地。
     * @param tableState 控制方塊的桌子狀態，存放整桌呈現期限。
     * @param livePanelEnd 接手的實體中這一場還沒結束的面板的結束時間。沒有時為 null。
     */
    private fun replaySettlement(venueId: Uuid, tableState: MahjongTableControllerState, livePanelEnd: () -> Long?) {
        val game = matchLookup.currentGame(venueId)
        val lease = settlementReplays.take(venueId, game?.matchId) ?: return
        try {
            if (game == null) return
            val end = livePanelEnd()
            if (end != null) tableState.extendPresentationUntil(end) else settlementReplay.replay(game)
        } finally {
            lease.complete()
        }
    }

    /**
     * 清除桌子在 [entry] 位置留在世界中的實體，例如桌子搬到別處之後的舊位置。
     *
     * @param server 目前的伺服器。
     * @param entry 舊的位置項目。
     */
    private fun clearAt(server: MinecraftServer, entry: TableLocationEntry) {
        val world = contextResolver.resolveWorld(server, entry.location) ?: return
        worldEntities.clear(world, entry.tableId, BlockPos(entry.location.x, entry.location.y, entry.location.z))
    }

    /**
     * 把依場地目前的可用狀態暫停或恢復決策計時的工作排入 [cleanupQueue]。
     *
     * @param venueId 場地。
     */
    private fun reconcileTimers(venueId: Uuid) {
        cleanupQueue.submit(tableId = venueId, description = "timer reconciliation of table $venueId") { availabilityService.reconcile(venueId) }
    }

    /**
     * 把暫停場地的決策計時、寫回剩餘時間並同步提示與倒數的工作排入 [cleanupQueue]。
     *
     * @param venueId 場地。
     */
    private fun pauseTimers(venueId: Uuid) {
        cleanupQueue.submit(tableId = venueId, description = "timer pause of table $venueId") { availabilityService.pause(venueId) }
    }

    private companion object {
        /**
         * 在目前執行緒執行不會掛起的 [block] 並回傳結果，例如不等待的場地寫入。
         *
         * @param T 結果型別。
         * @param block 要執行的動作。
         * @return [block] 的結果。
         * @throws IllegalStateException [block] 掛起時。
         */
        fun <T> runWithoutSuspending(block: suspend () -> T): T {
            var outcome: Result<T>? = null
            block.startCoroutine(Continuation(EmptyCoroutineContext) { outcome = it })
            return checkNotNull(outcome) { "The block suspended" }.getOrThrow()
        }
    }
}
