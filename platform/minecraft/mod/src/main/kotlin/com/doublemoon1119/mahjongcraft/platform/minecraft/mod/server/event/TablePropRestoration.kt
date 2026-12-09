package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TablePropRefreshQueue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.prop.TablePropSearchArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TablePropPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TablePropPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TablePropPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.TableTileArrangement
import kotlinx.coroutines.CancellationException
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import kotlin.uuid.Uuid

/**
 * 擺放規則的桌上物件（例如點棒），並依結果更新桌子的重擺債務。在伺服器執行緒直接執行，不經呈現佇列。
 *
 * - 呈現發布器在呈現時擺放、在刷新與桌中央預約釋放時重擺；呈現佇列在致命退休後的修復時重擺每一張欠重擺的桌子。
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
 * @property tablePropRefreshQueue 重擺失敗或等待範圍載入時排定下一次桌面物件刷新。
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
     * 依桌況擺放規則的桌上物件。結果也更新這張桌子的重擺債務，見 [restore]。
     *
     * @param server 呼叫端擷取的伺服器。
     * @param gameId 桌子識別碼。
     * @param matchId 桌況所屬的場次。
     * @param state 決定擺放內容的桌況。
     */
    fun present(server: MinecraftServer, gameId: Uuid, matchId: Uuid, state: TableState) {
        restore(server, gameId, "presentTableProps", scheduleRetry = true) { outcome(server, gameId, matchId, state, "presentTableProps") }
    }

    /**
     * 依場地目前那一場、那個開局最後呈現的桌況重新擺放桌上物件，那個開局沒有呈現過時使用它目前的權威桌況；場地沒有對局時清除。
     * 結果也更新這張桌子的重擺債務，見 [restore]。
     *
     * @param server 呼叫端擷取的伺服器。
     * @param gameId 桌子識別碼。
     * @param methodName 寫入診斷記錄的呼叫端名稱。
     * @param scheduleRetry 失敗且還要再試，或等待範圍載入時，是否排到下一次桌面物件刷新。
     */
    fun repaint(server: MinecraftServer, gameId: Uuid, methodName: String, scheduleRetry: Boolean) {
        restore(server, gameId, methodName, scheduleRetry) {
            matchLookup.currentGame(gameId)?.let { game -> return@restore presentCurrent(server, gameId, game, methodName) }
            // 清除前確認搜尋範圍已載入，否則還沒讀回的物件會漏清。
            unavailableOutcome(server, gameId)?.let { return@restore it }
            val resolved = tableContexts.resolve(server, gameId, methodName) ?: return@restore TablePropRestoreOutcome.Settled
            // 解析期間可能已提交新的對局，清除之前再確認一次。
            matchLookup.currentGame(gameId)?.let { game -> return@restore presentCurrent(server, gameId, game, methodName) }
            tablePropPresenter.clearTable(gameId, resolved.location)
            // 桌中央仍被預約時保留債務，由預約釋放時的重擺還清。
            if (tablePropPresenter.hasActiveCenterReservation(gameId)) TablePropRestoreOutcome.Pending else TablePropRestoreOutcome.Settled
        }
    }

    /**
     * 重試每一張欠重擺的桌子一次，供呈現佇列致命退休後的修復使用。
     *
     * - 失敗計入重擺債務的次數上限（桌中央仍被預約時的失敗不計），由之後的修復重試。
     * - 這一層不排桌面物件刷新；呈現器發現區塊未載入時仍會自己排刷新。
     *
     * @param server 呈現佇列擷取的伺服器。
     */
    fun repairOwed(server: MinecraftServer) {
        restoreDebts.owedTables().forEach { tableId -> repaint(server, tableId, "repairTableProps", scheduleRetry = false) }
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
     * - 完整擺好且桌中央沒有生效中的預約時還清，仍被預約時保留；生成失敗時為失敗。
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
        val result = tablePropPresenter.present(
            presentation = TablePropPresentation(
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
            ),
        )
        return when (result) {
            TablePropPresentationResult.PRESENTED -> if (tablePropPresenter.hasActiveCenterReservation(gameId)) TablePropRestoreOutcome.Pending else TablePropRestoreOutcome.Settled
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
     * 執行一次擺放並依結果更新重擺債務。
     *
     * - [attempt] 丟出的一般例外記錄 warning 並當成失敗；取消與 [Error] 照常往外丟。
     * - 桌中央仍被預約時，失敗不計入次數也不重試，保留債務，由最後一份預約釋放時的完整重擺處理。
     * - [scheduleRetry] 為 true 時，失敗且還要再試，或等待範圍載入（不論是否欠重擺）時，排到下一次桌面物件刷新；刷新等範圍載入後才重擺。
     *
     * @param server 呼叫端擷取的伺服器，排刷新使用。
     * @param gameId 桌子識別碼。
     * @param methodName 寫入診斷記錄的呼叫端名稱。
     * @param scheduleRetry 失敗且還要再試，或等待範圍載入時，是否排到下一次桌面物件刷新。
     * @param attempt 擺放並回傳結果。
     */
    private inline fun restore(server: MinecraftServer, gameId: Uuid, methodName: String, scheduleRetry: Boolean, attempt: () -> TablePropRestoreOutcome) {
        val outcome = try {
            attempt()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            logger.warn("Failed to present the table props of table {} (step: {})", gameId, methodName, failure)
            TablePropRestoreOutcome.Failed
        }
        val retry = restoreDebts.record(gameId, outcome, centerReserved = tablePropPresenter.hasActiveCenterReservation(gameId))
        if (scheduleRetry && (retry || outcome == TablePropRestoreOutcome.WaitingForArea)) tablePropRefreshQueue.enqueue(server, gameId)
    }
}
