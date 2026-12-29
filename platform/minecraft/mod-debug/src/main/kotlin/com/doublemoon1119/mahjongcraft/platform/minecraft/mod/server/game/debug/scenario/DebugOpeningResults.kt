package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.setup.platform.GameInitializationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioResult
import kotlin.uuid.Uuid

/**
 * 從發完牌的桌況開始、播放完整開局呈現的情境結果。各家手牌翻開後依規則的牌序排好。
 *
 * @param context 建立情境的內容。
 * @param module 情境使用的規則。
 * @param initialization 規則產生的第一局。
 * @param dealt 發完牌的桌況，可以已經換過牌面。
 * @return 情境結果。
 */
internal fun openingScenarioResult(
    context: DebugGameScenarioContext,
    module: MahjongRuleModule<*>,
    initialization: GameInitializationResult,
    dealt: TableState = initialization.tableState,
): DebugGameScenarioResult {
    val organized = dealt.copy(players = dealt.players.map { player -> player.copy(hand = player.hand.organize(module.tileOrder)) })
    return DebugGameScenarioResult(
        game = context.currentGame.withTableState(organized),
        wallStructure = requireNotNull(initialization.wallStructure) { "${module.id} initialization did not produce wall structure" },
        wallLayout = requireNotNull(initialization.initialPhysicalWallLayout) { "${module.id} initialization did not produce physical wall layout" },
        presentation = DebugGameScenarioPresentation.InitialRound(
            dealOrderHandTileIdsBySeatIndex = dealt.handTileIdsBySeatIndex(),
            postFlipHandTileIdsBySeatIndex = organized.handTileIdsBySeatIndex(),
        ),
    )
}

/** 各座位手牌的牌張識別碼，依目前的排列順序。 */
private fun TableState.handTileIdsBySeatIndex(): Map<Int, List<Uuid>> = players.withIndex().associate { (seatIndex, player) ->
    seatIndex to player.hand.tiles.map { it.id }
}
