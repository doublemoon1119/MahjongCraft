package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenario
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.formalFirstRoundKeepingSeats
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanRuleModule
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds

/**
 * 四川麻將的驗收情境，四人桌適用。
 *
 * - 以正式初始化流程發牌，牌張識別碼、牌牆結構與實體座標都沿用正式初始化的結果。
 * - 座位沿用這一桌目前的座位，呼叫者當莊家，所以呼叫者面前是莊家那面牌牆。
 * - 載入後改用四川麻將。這一桌原本是四川麻將時沿用它的設定。
 */
internal object SichuanDebugGameScenarios {
    /** 所有四川麻將驗收情境。 */
    val all: List<DebugGameScenario> = listOf(SichuanOpeningScenario)
}

/**
 * 四川麻將的正式開局：呼叫者當莊家，載入後與正式開局相同，接著開始局首的選擇，例如換三張與定缺。
 */
private object SichuanOpeningScenario : DebugGameScenario {
    override val id: String = "mahjongcraft:sichuan/debug/opening"

    override fun build(context: DebugGameScenarioContext): DebugGameScenarioResult {
        val currentGame = context.currentGame
        require(currentGame.tableState.players.size == PLAYER_COUNT) { "Sichuan debug scenarios require four players" }
        val config = currentGame.tableState.config as? SichuanRuleConfig ?: SichuanRuleConfig()
        val module = SichuanRuleModule(SichuanRuleModuleIds.SICHUAN, config)
        val initialization = formalFirstRoundKeepingSeats(context, module, dealerPlayerId = context.invokingPlayerId)
        val dealt = initialization.tableState
        val dealOrderHandTileIdsBySeatIndex = dealt.players.withIndex().associate { (seatIndex, player) ->
            seatIndex to player.hand.tiles.map { tile -> tile.id }
        }
        val organized = dealt.copy(players = dealt.players.map { player -> player.copy(hand = player.hand.organize(module.tileOrder)) })
        val postFlipHandTileIdsBySeatIndex = organized.players.withIndex().associate { (seatIndex, player) ->
            seatIndex to player.hand.tiles.map { tile -> tile.id }
        }
        val diceRoll = requireNotNull(organized.openingDiceRolls.singleOrNull()) {
            "Sichuan initialization did not produce exactly one dice roll"
        }.dice
        return DebugGameScenarioResult(
            game = currentGame.withTableState(organized),
            wallStructure = requireNotNull(initialization.wallStructure) { "Sichuan initialization did not produce wall structure" },
            wallLayout = requireNotNull(initialization.initialPhysicalWallLayout) { "Sichuan initialization did not produce physical wall layout" },
            presentation = DebugGameScenarioPresentation.InitialRound(
                diceRoll = diceRoll,
                dealOrderHandTileIdsBySeatIndex = dealOrderHandTileIdsBySeatIndex,
                postFlipHandTileIdsBySeatIndex = postFlipHandTileIdsBySeatIndex,
            ),
        )
    }

    /** 四川麻將情境需要的玩家人數。 */
    private const val PLAYER_COUNT = 4
}
