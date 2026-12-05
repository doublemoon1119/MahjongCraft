package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.SnapshotClearedPayloadDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.flow.server.game.service.CleanupSteps
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.MahjongTableLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TableOpeningPresentationOperationTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TablePresentationCleaner
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedbackPublisher
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import kotlin.uuid.Uuid

/**
 * 清理對局中止後仍在執行的桌級呈現，並通知原本可見這場對局的玩家。
 *
 * 權威房間與對局已由 [GameAbortEffects] 的呼叫端處理。本類別只清理指定桌子的衍生呈現，
 * 不會刪除桌子、位置索引或其他桌子的工作。
 *
 * @property store 供主執行緒確認房間仍是同一份中止後狀態。
 * @property serverHolder 目前 Minecraft server 與啟動 session 的來源。
 * @property locations 桌子位置索引。
 * @property presentationCleaner 清除指定桌子的暫時性演出實體與慶祝特效。
 * @property busyTracker 清除中止那一場的待執行呈現 lease。
 * @property openingOperations 使中止那一場的開局呈現世代失效。
 * @property feedbackPublisher 發送本地化中止通知。
 * @property dispatchers 伺服器主執行緒調度器。
 * @property json 既有快照失效通知使用的網路序列化設定。
 */
class TablePresentationGameAbortEffects(
    private val store: AuthoritativeStateStore,
    private val serverHolder: ServerHolder,
    private val locations: TableLocationRegistry,
    private val presentationCleaner: TablePresentationCleaner,
    private val busyTracker: TablePresentationBusyTracker,
    private val openingOperations: TableOpeningPresentationOperationTracker,
    private val feedbackPublisher: MinecraftPlayerFeedbackPublisher,
    private val dispatchers: CoroutineDispatchers,
    private val json: NetworkJson,
) : GameAbortEffects {
    /** 記錄中止後呈現清理的略過與結果。步驟失敗由 [CleanupSteps] 回報。 */
    private val logger = mahjongCraftLogger(TablePresentationGameAbortEffects::class)

    /**
     * 在主執行緒確認中止狀態後，於同一段主執行緒工作內清除該桌舊呈現並通知原觀察者，中間不讓其他主執行緒工作穿插。
     *
     * - 每項清理是 [steps] 的獨立步驟，一項失敗不跳過其餘清理。
     * - 派送見 [runOnMainThread]，排隊期間呼叫端被取消也會執行一次。
     */
    override suspend fun apply(
        game: Game,
        room: Room,
        observerIds: Set<Uuid>,
        reasonId: String,
        steps: CleanupSteps,
    ) {
        val expectedServer = serverHolder.current() ?: return
        steps.runOnMainThread("abort-presentation-batch", dispatchers.main) {
            val server = serverHolder.current()
            val currentState = store.state.value
            if (server !== expectedServer || currentState.rooms[game.id] !== room || game.id in currentState.games) {
                logger.debug(
                    "Skipped aborted game effects gameId={} reason={}: state is no longer current",
                    game.id,
                    reasonId,
                )
                return@runOnMainThread
            }
            clearTable(server, game.id, game.matchId, reasonId, steps)
            observerIds.forEach { playerId ->
                steps.runSynchronously("snapshot-cleared", playerId) {
                    serverHolder.findPlayer(playerId)?.let { player ->
                        MahjongChannels.snapshotCleared.sendTo(player, json, SnapshotClearedPayloadDto(game.id.toString()))
                    }
                }
                steps.runSynchronously("abort-feedback", playerId) {
                    feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.MatchAborted(reasonId))
                }
            }
        }
    }

    /**
     * 在主執行緒批次內清除桌上的暫時實體，以及中止那一場的待執行呈現 lease 與開局呈現世代，每項為獨立步驟。
     * 別場的 lease 與開局（例如已在預約的下一場）不受影響，其餘工作由各自完成時釋放。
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
            steps.runSynchronously("presentation") { clearPresentation(server, tableId, found) }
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
        steps.runSynchronously("opening-operations") { openingOperations.invalidate(tableId, matchId) }
    }

    /** 清除附近仍由該桌管理的暫時實體。桌子已消失時也允許移除舊呈現。 */
    private fun clearPresentation(server: MinecraftServer, tableId: Uuid, location: TableLocation) {
        val dimension = ResourceLocation.tryParse(location.dimensionId)
        if (dimension == null) {
            logger.warn("Could not clear aborted game presentation gameId={}: invalid dimension {}", tableId, location.dimensionId)
            return
        }
        val worldKey = ResourceKey.create(Registries.DIMENSION, dimension)
        val world: ServerLevel = server.getLevel(worldKey) ?: run {
            logger.warn("Could not clear aborted game presentation gameId={}: world is unavailable", tableId)
            return
        }
        val controllerPos = BlockPos(location.x, location.y, location.z)
        val table = MahjongTableLookup.find(world, controllerPos)
        if (table != null && table.tableId != tableId) {
            logger.debug("Skipped aborted game entity cleanup gameId={}: controller no longer belongs to game", tableId)
            return
        }
        val removed = presentationCleaner.clear(world, tableId, controllerPos)
        logger.debug("Cleared aborted game presentations gameId={} entityCount={}", tableId, removed)
    }
}
