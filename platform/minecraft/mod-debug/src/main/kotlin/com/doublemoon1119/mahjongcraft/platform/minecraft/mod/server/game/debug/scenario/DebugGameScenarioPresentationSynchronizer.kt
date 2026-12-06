package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.PresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TablePresentationCleaner
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioPresentationPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation

/**
 * 使用正式呈現介面重建開發情境的完整桌面。呼叫端須切換至伺服器主執行緒。
 *
 * @property serverHolder 目前伺服器，用於取得牌桌所在世界。
 * @property tableLocationRegistry 牌桌位置索引。
 * @property presentationCleaner 清除既有桌面呈現的服務。
 * @property presentationPublisher 發布新情境桌面的服務。
 * @property matchLookup 查詢場地目前的對局。
 */
class DebugGameScenarioPresentationSynchronizer(
    private val serverHolder: ServerHolder,
    private val tableLocationRegistry: TableLocationRegistry,
    private val presentationCleaner: TablePresentationCleaner,
    private val presentationPublisher: DebugGameScenarioPresentationPublisher,
    private val matchLookup: PresentationMatchLookup,
) {
    /**
     * 清除既有呈現並從權威情境結果發布新桌況。
     *
     * - 場地目前的對局仍是 [result] 的場次與開局世代時清除並發布。
     * - 否則不清除也不發布，留給目前的對局自己的呈現。
     *
     * @param result 已通過驗證的對局與呈現資料。
     * @return 是否已發布。
     * @throws IllegalArgumentException 牌桌位置、維度識別碼或所在世界不可用時拋出。
     */
    fun synchronize(result: DebugGameScenarioResult): DebugGameScenarioSynchronization {
        val game = result.game
        val current = matchLookup.currentGame(game.id)
        if (current?.matchId != game.matchId || current.openingGeneration != game.openingGeneration) {
            return DebugGameScenarioSynchronization.SUPERSEDED
        }
        val location = requireNotNull(tableLocationRegistry.get(game.id)?.location) { "No table location for debug scenario" }
        val dimensionId = requireNotNull(ResourceLocation.tryParse(location.dimensionId)) { "Invalid table dimension ID" }
        val worldKey = ResourceKey.create(Registries.DIMENSION, dimensionId)
        val world = requireNotNull(serverHolder.current()?.getLevel(worldKey)) { "Table world is not loaded" }
        presentationCleaner.clear(world, game.id, BlockPos(location.x, location.y, location.z))
        presentationPublisher.publish(result)
        return DebugGameScenarioSynchronization.PRESENTED
    }
}
