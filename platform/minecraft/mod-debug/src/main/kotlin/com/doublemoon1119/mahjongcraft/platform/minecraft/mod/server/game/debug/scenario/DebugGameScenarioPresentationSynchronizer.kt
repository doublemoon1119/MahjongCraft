package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.PresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.TablePresentationOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.MinecraftPresentationServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.PresentationBatch
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableSnapshotPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.TablePresentationCleaner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioPresentationPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey

/**
 * 以正式呈現介面重建開發情境的完整桌面，整批同步提交到呈現佇列。
 *
 * @property tableLocationRegistry 牌桌位置索引。
 * @property presentationCleaner 使表演識別碼失效並移除已載入的呈現實體。
 * @property presentationPublisher 提交開局情境的服務。
 * @property snapshotPresenter 直接擺好可操作情境的桌面。
 * @property matchLookup 查詢場地目前的對局。
 * @property ownership 提交移除實體的佇列項目。
 */
class DebugGameScenarioPresentationSynchronizer(
    private val tableLocationRegistry: TableLocationRegistry,
    private val presentationCleaner: TablePresentationCleaner,
    private val presentationPublisher: DebugGameScenarioPresentationPublisher,
    private val snapshotPresenter: TableSnapshotPresenter,
    private val matchLookup: PresentationMatchLookup,
    private val ownership: TablePresentationOwnership<MinecraftPresentationServerThread>,
) : DebugGameScenarioPresenter {
    /**
     * 見 [DebugGameScenarioPresenter.admit]。
     *
     * - 表演識別碼在提交之前同步失效，之後提交的項目取得新的識別碼。
     * - 移除實體是第一個佇列項目，在伺服器執行緒解析世界；場地已不是這個開局時略過，牌桌位置或世界不可用時這個項目失敗。
     * - 可操作情境（[DebugGameScenarioPresentation.StaticWall]）的桌面以 [snapshotPresenter] 一次擺好，擺放失敗時這個項目失敗；
     *   開局情境經正式呈現介面播放開局。
     */
    override fun admit(result: DebugGameScenarioResult): DebugGameScenarioAdmission {
        val game = result.game
        val current = matchLookup.currentGame(game.id)
        if (current?.matchId != game.matchId || current.openingGeneration != game.openingGeneration) {
            return DebugGameScenarioAdmission.Superseded
        }
        presentationCleaner.invalidateMatch(game.id, game.matchId)
        val batch = PresentationBatch.admit { steps ->
            steps.step {
                ownership.launch(game.id, game.matchId, game.openingGeneration, "removeScenarioPresentation", blocksTable = true) { world, _ ->
                    val location = requireNotNull(tableLocationRegistry.get(game.id)?.location) { "No table location for debug scenario" }
                    val dimensionId = requireNotNull(Identifier.tryParse(location.dimensionId)) { "Invalid table dimension ID" }
                    val level = requireNotNull(world.server.getLevel(ResourceKey.create(Registries.DIMENSION, dimensionId))) { "Table world is not loaded" }
                    presentationCleaner.removeLoaded(level, game.id, BlockPos(location.x, location.y, location.z))
                }
            }
            when (val presentation = result.presentation) {
                DebugGameScenarioPresentation.StaticWall -> steps.step {
                    ownership.launch(game.id, game.matchId, game.openingGeneration, "presentScenarioSnapshot", blocksTable = true) { world, current ->
                        check(snapshotPresenter.present(world.server, current, previous = null)) { "The scenario table could not be laid out" }
                    }
                }
                is DebugGameScenarioPresentation.InitialRound -> presentationPublisher.publishOpening(result, presentation, steps::step)
            }
        }
        return DebugGameScenarioAdmission.Admitted(batch::await)
    }
}
