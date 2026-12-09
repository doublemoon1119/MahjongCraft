package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.server.game.service.CleanupSteps
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.PresentedTables
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningControls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.LocatedTablePresentationClearer
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedbackPublisher
import net.minecraft.server.MinecraftServer
import kotlin.uuid.Uuid

/**
 * 清理對局中止後仍在執行的桌級呈現，並通知房間的真人成員中止原因。
 *
 * - [GameAbortEffects] 的呼叫端已把權威狀態中的對局改回房間；客戶端的桌況由觀察者視圖同步跟著改回房間。
 * - 本類別只清理指定桌子的衍生呈現與送出中止通知，不會刪除桌子、位置索引或其他桌子的工作。
 *
 * @property store 供主執行緒確認場地沒有新的對局，以及房間仍是中止時建立的房間。
 * @property serverHolder 目前 Minecraft server 與啟動 session 的來源。
 * @property locations 桌子位置索引。
 * @property presentationClearer 清除指定桌子在世界中的暫時性演出實體與慶祝特效。
 * @property busyTracker 清除中止那一場的待執行呈現 lease。
 * @property openingControls 退休中止那一場的開局控制。
 * @property presentedTables 移除中止那一場的呈現結果。
 * @property feedbackPublisher 發送本地化中止通知。
 * @property dispatchers 伺服器主執行緒調度器。
 */
class TablePresentationGameAbortEffects(
    private val store: AuthoritativeStateStore,
    private val serverHolder: ServerHolder,
    private val locations: TableLocationRegistry,
    private val presentationClearer: LocatedTablePresentationClearer,
    private val busyTracker: TablePresentationBusyTracker,
    private val openingControls: OpeningControls,
    private val presentedTables: PresentedTables,
    private val feedbackPublisher: MinecraftPlayerFeedbackPublisher,
    private val dispatchers: CoroutineDispatchers,
) : GameAbortEffects {
    /** 記錄中止後呈現清理的略過與結果。步驟失敗由 [CleanupSteps] 回報。 */
    private val logger = mahjongCraftLogger(TablePresentationGameAbortEffects::class)

    /**
     * 在主執行緒確認中止狀態後，於同一段主執行緒工作內清除該桌舊呈現並通知房間的真人成員，中間不讓其他主執行緒工作穿插。
     *
     * - 伺服器已替換時全部略過。
     * - 場地已開新場時只清中止那一場的待執行呈現 lease、開局控制與呈現結果，不清桌上的實體，也不送中止通知。
     * - 清理完成後才依當下的權威狀態決定是否送中止通知：場地有對局，或房間已不是中止時建立的房間（例如有人離開）時不送，清理照常。
     * - 每項清理是 [steps] 的獨立步驟，一項失敗不跳過其餘清理。
     * - 派送見 [runOnMainThread]，排隊期間呼叫端被取消也會執行一次。
     */
    override suspend fun apply(
        game: Game,
        room: Room,
        reasonId: String,
        steps: CleanupSteps,
    ) {
        val expectedServer = serverHolder.current() ?: return
        steps.runOnMainThread("abort-presentation-batch", dispatchers.main) {
            val server = serverHolder.current()
            if (server !== expectedServer) {
                logger.debug("Skipped aborted game effects gameId={} reason={}: the server was replaced", game.id, reasonId)
                return@runOnMainThread
            }
            clearTable(server, game.id, game.matchId, reasonId, steps)
            val currentState = store.state.value
            if (game.id in currentState.games || currentState.rooms[game.id] !== room) return@runOnMainThread
            room.humanPlayerIds.forEach { playerId ->
                steps.runSynchronously("abort-feedback", playerId) {
                    feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.MatchAborted(reasonId))
                }
            }
        }
    }

    /**
     * 在主執行緒批次內清除桌上的暫時實體，以及中止那一場的待執行呈現 lease、開局控制與呈現結果，每項為獨立步驟。
     * 別場的 lease、開局與呈現結果（例如已在預約的下一場）不受影響，其餘工作由各自完成時釋放。
     *
     * - 清除暫時實體之前確認場地沒有對局：場地可能已開新場，或在前面的步驟期間提交新的對局。
     * - 結束中止那一場的開局，見 [OpeningControls.retireMatch]：開局控制屬於中止那一場時退休它（清除這個開局的骰子、補上掛起項目的結果、
     *   釋放桌中央預約並重擺）；新場次的開局已取代它時，只履行新控制從它轉來、屬於中止那一場的清理。
     *
     * @param server 已確認仍是中止時的伺服器。
     * @param tableId 中止的桌子。
     * @param matchId 中止的場次。
     * @param reasonId 終止原因識別碼，供記錄使用。
     * @param steps 本次中止收尾的步驟執行器。
     */
    private fun clearTable(server: MinecraftServer, tableId: Uuid, matchId: Uuid, reasonId: String, steps: CleanupSteps) {
        var location: TableLocation? = null
        val lookedUp = steps.runSynchronously("table-location") { location = locations.get(tableId)?.location }
        val found = location
        if (found != null) {
            steps.runSynchronously("presentation") {
                if (tableId in store.state.value.games) {
                    logger.debug("Skipped clearing aborted game presentation gameId={} reason={}: the table has a match again", tableId, reasonId)
                } else {
                    presentationClearer.clear(server, tableId, found, tableGone = false)
                }
            }
        } else if (lookedUp) {
            steps.runSynchronously("table-location-unavailable") {
                logger.warn(
                    "Could not clear aborted game presentation gameId={} reason={}: table location is unavailable",
                    tableId,
                    reasonId,
                )
            }
        }
        steps.runSynchronously("busy-tracker") { busyTracker.clear(tableId, matchId) }
        steps.runSynchronously("opening-controls") { openingControls.retireMatch(tableId, matchId) }
        steps.runSynchronously("presented-tables") { presentedTables.removeMatch(tableId, matchId) }
    }
}
