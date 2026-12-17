package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.restore

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.PresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.TableContextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.PresentedTables
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TablePropRestoreDebts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TablePropRestoreOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableTileArranger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.TablePropRefreshQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.TablePropRefreshRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.TablePropSearchArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileArrangement
import kotlinx.coroutines.CancellationException
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import kotlin.uuid.Uuid

/**
 * 擺放規則的桌上物件（例如點棒），並依結果更新桌子的重擺債務。在伺服器執行緒直接執行，不經呈現佇列。
 *
 * - 呈現發布器在呈現時擺放、在桌中央預約釋放時重擺那一場、在重擺佇列取出請求時重擺；呈現佇列在致命退休後的修復時
 *   處理每一筆欠下的重擺。
 * - 每次擺放都屬於一場：寫入與結果都只作用於那一場，那一場已不是場地目前的場次時不擺放，只退休它的債務。
 * - 不依賴呈現佇列、呈現歸屬或呈現發布器，所以 session 呈現狀態可以直接使用它。
 * - 解析、等待範圍判斷與排刷新都使用呼叫端擷取的伺服器。
 *
 * @property tablePropPresenter 規則桌面物件的差量同步與桌中央預約。
 * @property tableContexts 解析桌子所在的世界與方塊實體。
 * @property arranger 算出桌中央列的擺放與桌面物件描述。
 * @property moduleRegistry 解析對局採用的規則模組。
 * @property matchLookup 場地目前的對局。
 * @property presentedTables 各桌最後一次呈現的結果。
 * @property restoreDebts 欠桌面物件重擺的桌子。
 * @property tablePropRefreshQueue 重擺失敗或等待範圍載入時交出延後請求；佇列取出的環境請求需要重新取樣時放回。
 * @property tableLocationRegistry 麻將桌最後已知位置索引。
 */
class TablePropRestoration(
    private val tablePropPresenter: TablePropPresenter,
    private val tableContexts: TableContextResolver,
    private val arranger: TableTileArranger,
    private val moduleRegistry: MahjongModuleRegistry,
    private val matchLookup: PresentationMatchLookup,
    private val presentedTables: PresentedTables,
    private val restoreDebts: TablePropRestoreDebts,
    private val tablePropRefreshQueue: TablePropRefreshQueue,
    private val tableLocationRegistry: TableLocationRegistry,
) {
    /** 擺放失敗的診斷記錄。 */
    private val logger = mahjongCraftLogger(TablePropRestoration::class)

    /**
     * 依 [matchId] 這一場的桌況擺放規則的桌上物件。結果更新這一場的重擺債務，見 [restore]。
     *
     * @param server 呼叫端擷取的伺服器。
     * @param gameId 桌子識別碼。
     * @param matchId 桌況所屬的場次。
     * @param state 決定擺放內容的桌況。
     */
    fun present(server: MinecraftServer, gameId: Uuid, matchId: Uuid, state: TableState) {
        restore(server, gameId, matchId, "presentTableProps", scheduleRetry = true) { outcome(server, gameId, matchId, state, "presentTableProps") }
    }

    /**
     * [owner] 這一場要求的重擺，例如它的桌中央預約釋放或修復它的債務。
     *
     * - [owner] 仍是場地目前的場次時，依它最後呈現的桌況重擺，結果更新它的債務，見 [restore]。
     * - 不是時不重擺，只退休這張桌子不屬於目前場次的債務（包括 [owner] 的）。
     *
     * @param server 呼叫端擷取的伺服器。
     * @param gameId 桌子識別碼。
     * @param owner 要求重擺的場次。
     * @param methodName 寫入診斷記錄的呼叫端名稱。
     * @param scheduleRetry 失敗且還要再試，或等待範圍載入時，是否交出一個 [owner] 的延後請求。
     */
    fun repaintOwned(server: MinecraftServer, gameId: Uuid, owner: Uuid, methodName: String, scheduleRetry: Boolean) {
        val game = matchLookup.currentGame(gameId)
        if (game?.matchId != owner) {
            restoreDebts.retireStale(gameId, game?.matchId)
            return
        }
        restore(server, gameId, owner, methodName, scheduleRetry) { presentCurrent(server, gameId, game, methodName) }
    }

    /**
     * 執行重擺佇列取出的請求，執行時才決定是哪一場，見 [TablePropRefreshRequest]。
     *
     * - 先退休這張桌子不屬於目前場次的債務。
     * - 場地有對局、且請求要畫這一場時重擺它；擺放期間場次又變了，環境請求放回佇列重新取樣，擁有者請求結束。
     * - 場地沒有對局時不清桌面物件（舊場的物件依擁有者自行退休）：搜尋範圍未就緒時環境請求放回佇列；桌子解析期間開了
     *   新的一場且請求要畫它時畫它；其餘情況請求完成。
     *
     * @param server 佇列消費端擷取的伺服器。
     * @param request 合併後的請求。
     */
    fun repaintRequested(server: MinecraftServer, request: TablePropRefreshRequest) {
        val gameId = request.tableId
        val environmentOnly = TablePropRefreshRequest(gameId, environment = request.environment, owners = emptySet())
        val requeueEnvironment = { if (request.environment) tablePropRefreshQueue.requeue(server, environmentOnly) }
        val game = matchLookup.currentGame(gameId)
        restoreDebts.retireStale(gameId, game?.matchId)
        if (game != null) {
            if (request.drawsMatch(game.matchId)) repaintAs(server, game, request, requeueEnvironment)
            return
        }
        when (unavailableOutcome(server, gameId)) {
            TablePropRestoreOutcome.WaitingForArea -> return requeueEnvironment()
            null -> Unit
            else -> return
        }
        tableContexts.resolve(server, gameId, REFRESH_METHOD) ?: return
        // 解析期間可能已提交新的對局。
        val appeared = matchLookup.currentGame(gameId) ?: return
        if (request.drawsMatch(appeared.matchId)) repaintAs(server, appeared, request, requeueEnvironment)
    }

    /**
     * 以 [game] 這一場重擺佇列取出的請求。搜尋範圍未就緒時，把請求中仍有效的部分（環境請求與這一場的擁有者請求）原樣放回，
     * 不只交出這一場的延後請求。
     *
     * @param server 佇列消費端擷取的伺服器。
     * @param game 場地目前的對局。
     * @param request 合併後的請求。
     * @param requeueEnvironment 擺放期間場次變了時，把環境請求放回佇列。
     */
    private fun repaintAs(server: MinecraftServer, game: Game, request: TablePropRefreshRequest, requeueEnvironment: () -> Unit) {
        val waiting = request.keepingOwner(game.matchId)
        restore(server, request.tableId, game.matchId, REFRESH_METHOD, scheduleRetry = true, waitingRequest = waiting, onStale = requeueEnvironment) {
            presentCurrent(server, request.tableId, game, REFRESH_METHOD)
        }
    }

    /**
     * 排程器取出請求時的場次核對：以同一次取樣退休這張桌子不屬於目前場次的債務，再只留下目前場次的擁有者請求。
     * 被丟棄的擁有者請求可能是它的債務唯一的訊號，所以退休在丟棄之前，不論請求是否留下。
     *
     * @param request 取出的請求。
     * @return 留下的請求。環境請求與擁有者請求都沒有剩下時為 null。
     */
    fun claimRequest(request: TablePropRefreshRequest): TablePropRefreshRequest? {
        val currentMatchId = matchLookup.currentGame(request.tableId)?.matchId
        restoreDebts.retireStale(request.tableId, currentMatchId)
        return request.keepingOwner(currentMatchId)
    }

    /**
     * 為每一筆待重擺的債務交出一個那一場的重擺請求，見 [TablePropRestoreDebts.markRepaintDue]。每個 tick 在消費重擺佇列之前呼叫；
     * 同一桌的請求在佇列中合併。
     *
     * @param server 目前的伺服器。
     */
    fun requestDueRepaints(server: MinecraftServer) {
        restoreDebts.dueRepaints().forEach { debt -> tablePropRefreshQueue.enqueueOwned(server, debt.tableId, debt.matchId) }
    }

    /**
     * 修復每一筆欠下的重擺一次，供呈現佇列致命退休後的修復使用，見 [repaintOwned]。
     *
     * - 欠債的場次已不是目前場次時退休，不重擺；只有目前場次的債務重擺。
     * - 失敗計入重擺債務的次數上限（桌中央仍被這一場預約時的失敗不計），由之後的修復重試。
     * - 這一層不交出延後請求。
     *
     * @param server 呈現佇列擷取的伺服器。
     */
    fun repairOwed(server: MinecraftServer) {
        restoreDebts.owedDebts().forEach { debt -> repaintOwned(server, debt.tableId, debt.matchId, "repairTableProps", scheduleRetry = false) }
    }

    /**
     * 依場地目前的對局擺放桌面物件，同一個開局已呈現過時採用呈現的桌況。
     *
     * @param server 呼叫端擷取的伺服器。
     * @param gameId 桌子識別碼。
     * @param game 場地目前的對局。
     * @param methodName 診斷記錄使用的呼叫來源。
     * @return 擺放結果。
     */
    private fun presentCurrent(server: MinecraftServer, gameId: Uuid, game: Game, methodName: String): TablePropRestoreOutcome {
        val presented = presentedTables[gameId]?.takeIf { it.matchId == game.matchId && it.openingGeneration == game.openingGeneration }
        return outcome(server, gameId, game.matchId, presented?.tableState ?: game.tableState, methodName)
    }

    /**
     * 擺放桌上物件，回傳這次擺放對重擺債務的意義。
     *
     * - 桌子位置已從索引移除，或搜尋範圍已載入但桌子已不存在或屬於別的對局時還清。
     * - 世界或搜尋範圍的區塊與保存實體尚未載入時等待範圍載入。
     * - 解析桌子之後 [matchId] 已不是場地目前的場次時為過時，不擺放。
     * - 完整擺好且桌中央沒有這一場生效中的預約時還清，仍被預約時保留；生成失敗時為失敗。
     * - 算不出擺放內容（例如規則的描述丟出例外）時先移除這一場原有的物件，再把例外往外丟。
     *
     * @param server 呼叫端擷取的伺服器。
     * @param gameId 桌子識別碼。
     * @param matchId 桌況所屬的場次。
     * @param state 決定擺放內容的桌況。
     * @param methodName 寫入診斷記錄的呼叫端名稱。
     * @return 對債務的意義。
     */
    private fun outcome(server: MinecraftServer, gameId: Uuid, matchId: Uuid, state: TableState, methodName: String): TablePropRestoreOutcome {
        unavailableOutcome(server, gameId)?.let { return it }
        val resolved = tableContexts.resolve(server, gameId, methodName) ?: return TablePropRestoreOutcome.Settled
        if (matchLookup.currentGame(gameId)?.matchId != matchId) return TablePropRestoreOutcome.Stale
        val presentation = try {
            TablePropPresentation(
                tableId = gameId,
                matchId = matchId,
                ruleModuleId = moduleRegistry.getModule(state.config).id,
                tableLocation = resolved.location,
                tableFacing = resolved.facing,
                seatLayout = MahjongTableSeatLayout.forPlayerCount(state.players.size),
                placements = arranger.describerFor(state)?.describe(state, arranger.publicTileFaces(state)).orEmpty(),
                centerTilePlacements = arranger.arrange(resolved.location, resolved.facing, state, emptyList(), arranger.roundWallReach(state)).values
                    .filter { it.row.group == TableTileArrangement.CENTER_ROW_GROUP }
                    .map { it.placement },
            )
        } catch (failure: Exception) {
            // 描述不出這一場的桌況時，桌上原有的擺法已不能代表它：先移除再回報失敗，不留下過時的物件。
            tablePropPresenter.clear(gameId, matchId, resolved.location)
            throw failure
        }
        return when (tablePropPresenter.present(presentation)) {
            TablePropPresentationResult.PRESENTED -> if (tablePropPresenter.hasActiveCenterReservation(gameId, matchId)) TablePropRestoreOutcome.Pending else TablePropRestoreOutcome.Settled
            TablePropPresentationResult.TABLE_NOT_FOUND -> TablePropRestoreOutcome.Settled
            TablePropPresentationResult.WAITING_FOR_CHUNKS -> TablePropRestoreOutcome.WaitingForArea
            TablePropPresentationResult.SPAWN_FAILED -> TablePropRestoreOutcome.Failed
        }
    }

    /**
     * 桌子還不能判斷有沒有擺好時對重擺債務的意義。
     *
     * @param server 呼叫端擷取的伺服器。
     * @param gameId 桌子識別碼。
     * @return 位置已從索引移除時為還清；世界或搜尋範圍的區塊與保存實體尚未載入時為等待範圍載入；都已就緒時為 null。
     */
    private fun unavailableOutcome(server: MinecraftServer, gameId: Uuid): TablePropRestoreOutcome? {
        val location = tableLocationRegistry.get(gameId)?.location ?: return TablePropRestoreOutcome.Settled
        val world = tableContexts.resolveWorld(server, location) ?: return TablePropRestoreOutcome.WaitingForArea
        return TablePropRestoreOutcome.WaitingForArea.takeUnless { TablePropSearchArea.entitiesLoaded(world, BlockPos(location.x, location.y, location.z)) }
    }

    /**
     * 執行一次 [matchId] 這一場的擺放，並依結果更新這一場的重擺債務。
     *
     * - [attempt] 丟出的一般例外記錄 warning 並當成失敗；取消與 [Error] 照常往外丟。
     * - 桌中央仍被這一場預約時，失敗不計入次數也不重試，保留債務，由最後一份預約釋放時的完整重擺處理。
     * - [scheduleRetry] 為 true 時，失敗且還要再試，或等待範圍載入（不論是否欠重擺）時，交出一個這一場的延後請求；
     *   佇列消費端等範圍載入後才重擺。
     * - 擺放時這一場已不是目前的場次：退休它的債務，不重試，並執行 [onStale]。
     * - 有 [waitingRequest] 時，等待範圍載入改為把它放回佇列，保留它的環境請求。
     *
     * @param server 呼叫端擷取的伺服器，交出延後請求使用。
     * @param gameId 桌子識別碼。
     * @param matchId 擺放的場次。
     * @param methodName 寫入診斷記錄的呼叫端名稱。
     * @param scheduleRetry 失敗且還要再試，或等待範圍載入時，是否交出延後請求。
     * @param waitingRequest 佇列消費端的請求，等待範圍載入時原樣放回。其他呼叫端為 null。
     * @param onStale 擺放時這一場已不是目前的場次時執行。
     * @param attempt 擺放並回傳結果。
     */
    private inline fun restore(
        server: MinecraftServer,
        gameId: Uuid,
        matchId: Uuid,
        methodName: String,
        scheduleRetry: Boolean,
        waitingRequest: TablePropRefreshRequest? = null,
        onStale: () -> Unit = {},
        attempt: () -> TablePropRestoreOutcome,
    ) {
        val outcome = try {
            attempt()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            logger.warn("Failed to present the table props of table {} (step: {})", gameId, methodName, failure)
            TablePropRestoreOutcome.Failed
        }
        val retry = restoreDebts.record(gameId, matchId, outcome, centerReserved = tablePropPresenter.hasActiveCenterReservation(gameId, matchId))
        if (outcome == TablePropRestoreOutcome.Stale) onStale()
        val waiting = outcome == TablePropRestoreOutcome.WaitingForArea
        when {
            waiting && waitingRequest != null -> tablePropRefreshQueue.requeue(server, waitingRequest)
            scheduleRetry && (retry || waiting) -> tablePropRefreshQueue.enqueueOwned(server, gameId, matchId)
        }
    }

    /** 常數。 */
    private companion object {
        /** 佇列消費端寫入診斷記錄的呼叫端名稱。 */
        const val REFRESH_METHOD = "refreshTableProps"
    }
}
