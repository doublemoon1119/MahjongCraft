package com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.game.service.OpeningWallStructure
import com.doublemoon1119.mahjongcraft.logic.base.OpeningDiceRoll
import com.doublemoon1119.mahjongcraft.logic.config.dealBatchSizes
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.tile.component.resolution.platform.publicFaceUpWallTileIds

/**
 * 將開局情境轉交給正式 [GamePresentationPublisher] 的發布器。可操作情境的桌面由平台直接擺好，不經過這裡。
 *
 * @property publisher 發布牌牆、牌區、桌上物件與局況的正式呈現介面。
 * @property moduleRegistry 查詢牌張排序與移出手牌區等規則能力。
 * @property componentRegistry 正式組件與共同姿態效果。
 */
class DebugGameScenarioPresentationPublisher(
    private val publisher: GamePresentationPublisher,
    private val moduleRegistry: MahjongModuleRegistry,
    private val componentRegistry: ComponentRegistry,
) {
    /**
     * 以正式開局呈現播放開局情境：牌牆、擲骰與初次發牌。每一次呼叫正式呈現介面是一步，經 [step] 執行。
     *
     * @param result 已通過情境驗證的對局與呈現資料。
     * @param presentation 開局情境的呈現資料。
     * @param step 執行一步，例如記錄這一步提交了哪些呈現。預設直接執行。
     */
    fun publishOpening(
        result: DebugGameScenarioResult,
        presentation: DebugGameScenarioPresentation.InitialRound,
        step: (() -> Unit) -> Unit = { it() },
    ) {
        val game = result.game
        val state = game.tableState
        val wall = result.openingWall()
        val reservedWallTileIds = if (wall == null) emptySet() else state.reservedWallTiles.mapTo(mutableSetOf()) { tile -> tile.id }
        val revealedTileIds = if (wall == null) {
            emptySet()
        } else {
            moduleRegistry.getModule(state.config).publicFaceUpWallTileIds(state, componentRegistry)
        }
        step { publisher.clearPlayerTiles(game.id, game.matchId, game.openingGeneration) }
        step {
            publisher.publishWallStructure(
                gameId = game.id,
                matchId = game.matchId,
                openingGeneration = game.openingGeneration,
                roundSerial = state.roundSerial,
                wall = wall,
                dealerSeatIndex = state.dealerIndex,
                reservedWallTileIds = reservedWallTileIds,
                openingDiceCounts = listOfNotNull(presentation.diceRoll?.values?.size),
                isNewOpening = true,
                revealedTileIds = revealedTileIds,
            )
        }
        presentation.diceRoll?.let { dice ->
            step {
                publisher.publishOpeningRolls(
                    gameId = game.id,
                    matchId = game.matchId,
                    openingGeneration = game.openingGeneration,
                    roundSerial = state.roundSerial,
                    rolls = listOf(OpeningDiceRoll(0, state.players[state.dealerIndex].id, dice)),
                )
            }
        }
        step {
            publisher.publishInitialDeal(
                gameId = game.id,
                matchId = game.matchId,
                openingGeneration = game.openingGeneration,
                tableState = state,
                handTileIdsBySeatIndex = presentation.dealOrderHandTileIdsBySeatIndex,
                dealBatchSizes = state.config.dealBatchSizes(),
                openingDiceCounts = listOfNotNull(presentation.diceRoll?.values?.size),
            )
        }
    }

    /**
     * 情境的實體牌牆。情境沒有牌牆布局或布局為空時為 null。
     *
     * @return 組裝格位與最終布局；沒有實體牌牆時為 null。
     */
    private fun DebugGameScenarioResult.openingWall(): OpeningWallStructure? = wallLayout
        ?.takeIf { layout -> layout.placements.isNotEmpty() }
        ?.let { layout -> OpeningWallStructure(assemblyStructure = wallStructure, layout = layout) }
}
