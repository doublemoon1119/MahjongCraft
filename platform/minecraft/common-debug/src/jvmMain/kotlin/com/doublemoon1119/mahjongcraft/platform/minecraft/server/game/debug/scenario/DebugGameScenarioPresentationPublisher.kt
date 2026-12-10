package com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.api.extension.TableStep
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.game.service.OpeningWallStructure
import com.doublemoon1119.mahjongcraft.logic.component.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.config.dealBatchSizes
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.opening.OpeningDiceRoll
import com.doublemoon1119.mahjongcraft.logic.tile.component.internal.publicFaceUpWallTileIds
import kotlin.uuid.Uuid

/**
 * 將開發情境轉交給正式 [GamePresentationPublisher] 的發布器。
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
     * 依情境指定的呈現方式發布完整桌況。每一次呼叫正式呈現介面是一步，經 [step] 執行。
     *
     * @param result 已通過情境驗證的對局與呈現資料。
     * @param step 執行一步，例如記錄這一步提交了哪些呈現。預設直接執行。
     */
    fun publish(result: DebugGameScenarioResult, step: (() -> Unit) -> Unit = { it() }) {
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
        when (val presentation = result.presentation) {
            DebugGameScenarioPresentation.StaticWall -> publishStaticTable(
                result = result,
                wall = wall,
                reservedWallTileIds = reservedWallTileIds,
                revealedTileIds = revealedTileIds,
                step = step,
            )
            is DebugGameScenarioPresentation.InitialRound -> step {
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
        }
        (result.presentation as? DebugGameScenarioPresentation.InitialRound)?.let { presentation ->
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
    }

    /**
     * 直接重建可操作情境的目前牌牆、手牌、副露、牌河與桌上物件。
     *
     * @param result 已驗證的情境資料。
     * @param wall 情境的實體牌牆。沒有實體牌牆時為 null。
     * @param reservedWallTileIds [wall] 之中屬於規則保留區的牌張識別碼。沒有實體牌牆時為空集合。
     * @param revealedTileIds [reservedWallTileIds] 之中規則要求公開的牌張識別碼。
     * @param step 執行一步，見 [publish]。
     */
    private fun publishStaticTable(
        result: DebugGameScenarioResult,
        wall: OpeningWallStructure?,
        reservedWallTileIds: Set<Uuid>,
        revealedTileIds: Set<Uuid>,
        step: (() -> Unit) -> Unit,
    ) {
        val game = result.game
        val state = game.tableState
        step {
            publisher.publishWallStructure(
                gameId = game.id,
                matchId = game.matchId,
                openingGeneration = game.openingGeneration,
                roundSerial = state.roundSerial,
                wall = wall,
                dealerSeatIndex = state.dealerIndex,
                reservedWallTileIds = reservedWallTileIds,
                openingDiceCounts = emptyList(),
                isNewOpening = false,
                revealedTileIds = revealedTileIds,
            )
        }
        // 清除後沒有先前的呈現，牌、桌上物件、局況與玩家資訊直接擺成情境的桌況。
        step {
            publisher.publishTableSteps(
                gameId = game.id,
                matchId = game.matchId,
                openingGeneration = game.openingGeneration,
                steps = listOf(TableStep(state, emptyList())),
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
