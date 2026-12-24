package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenario
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.formalFirstRoundKeepingSeats
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoRuleModule
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes

/**
 * 國標麻將的驗收情境，四人桌適用。
 *
 * - 以正式初始化流程發牌，牌張識別碼、牌牆結構與實體座標都沿用正式初始化的結果。
 * - 座位沿用這一桌目前的座位，呼叫者當莊家。
 * - 載入後改用國標麻將並使用花牌。這一桌原本是國標麻將時沿用其餘設定。
 */
internal object GuobiaoDebugGameScenarios {
    /** 所有國標麻將驗收情境。 */
    val all: List<DebugGameScenario> = listOf(
        GuobiaoOpeningScenario(
            id = "mahjongcraft:guobiao/debug/opening_flowers",
            optionalFlowerReplacement = false,
            invokerReplacementIndexesFromEnd = listOf(2, 1),
        ),
        GuobiaoOpeningScenario(
            id = "mahjongcraft:guobiao/debug/optional_flowers",
            optionalFlowerReplacement = true,
            invokerReplacementIndexesFromEnd = listOf(1, 4),
        ),
    )
}

/**
 * 莊家補完兩張花後就能自摸大三元：呼叫者起手兩張花、下家一張花，另外五張花在牌牆中段。
 *
 * 呼叫者的立牌是中、發、白各三張與二三萬，摸到的第一張牌與補到的第一張牌都是五筒，補到的第二張牌是四萬。
 *
 * - 自動補花時，呼叫者在開局先補兩張，下家再補。
 * - 可以不補花時，呼叫者在開局選擇留著，下家先補一張，呼叫者再於自己的回合補兩張。
 *
 * @property id 情境識別碼。
 * @property optionalFlowerReplacement 玩家是否可以不補花。
 * @property invokerReplacementIndexesFromEnd 呼叫者依序補到的牌在牌牆中是倒數第幾張。牌牆尾端每墩先取上層，所以倒數第二張最先補出。
 */
private class GuobiaoOpeningScenario(
    override val id: String,
    private val optionalFlowerReplacement: Boolean,
    private val invokerReplacementIndexesFromEnd: List<Int>,
) : DebugGameScenario {
    override fun build(context: DebugGameScenarioContext): DebugGameScenarioResult {
        val currentGame = context.currentGame
        val config = guobiaoScenarioConfig(context, optionalFlowerReplacement)
        val module = GuobiaoRuleModule(GuobiaoRuleModuleIds.GUOBIAO, config)
        val initialization = formalFirstRoundKeepingSeats(context, module, dealerPlayerId = context.invokingPlayerId)
        val dealt = initialization.tableState.withOpeningFaces(initialization.tableState.seatOf(context.invokingPlayerId))
        val dealOrderHandTileIdsBySeatIndex = dealt.players.withIndex().associate { (seatIndex, player) ->
            seatIndex to player.hand.tiles.map { tile -> tile.id }
        }
        val organized = dealt.copy(players = dealt.players.map { player -> player.copy(hand = player.hand.organize(module.tileOrder)) })
        val postFlipHandTileIdsBySeatIndex = organized.players.withIndex().associate { (seatIndex, player) ->
            seatIndex to player.hand.tiles.map { tile -> tile.id }
        }
        return DebugGameScenarioResult(
            game = currentGame.withTableState(organized),
            wallStructure = requireNotNull(initialization.wallStructure) { "Guobiao initialization did not produce wall structure" },
            wallLayout = requireNotNull(initialization.initialPhysicalWallLayout) { "Guobiao initialization did not produce physical wall layout" },
            presentation = DebugGameScenarioPresentation.InitialRound(
                dealOrderHandTileIdsBySeatIndex = dealOrderHandTileIdsBySeatIndex,
                postFlipHandTileIdsBySeatIndex = postFlipHandTileIdsBySeatIndex,
            ),
        )
    }

    /**
     * 放好花牌與呼叫者會拿到的牌。
     *
     * @param invokerIndex 呼叫者的座位索引，也是莊家。
     * @return 換好牌面的桌況。
     */
    private fun TableState.withOpeningFaces(invokerIndex: Int): TableState {
        val wall = tileWall.getAllTiles()
        val replacements = invokerReplacementIndexesFromEnd.map { wall[wall.size - it] }
        val flowerTiles = handTilesOf(invokerIndex).takeLast(INVOKER_FLOWERS) + handTilesOf(invokerIndex + 1).take(1) + wall.drop(wall.size / 2).take(WALL_FLOWERS)
        return withFaces(
            assignments = buildList {
                addAll(handTilesOf(invokerIndex).zip(INVOKER_HAND) { tile, face -> tile.id to face })
                addAll((wall.take(1) + replacements).zip(INVOKER_DRAWS) { tile, face -> tile.id to face })
                addAll(flowerTiles.zip(GuobiaoTileTypes.ALL) { tile, type -> tile.id to Tile.Extension(type) })
            },
        )
    }
}

/**
 * 情境載入後使用的國標麻將設定，一律使用花牌。這一桌原本是國標麻將時沿用其餘設定。
 *
 * @param context 建立情境的內容。
 * @param optionalFlowerReplacement 玩家是否可以不補花。
 * @return 國標麻將設定。
 */
private fun guobiaoScenarioConfig(context: DebugGameScenarioContext, optionalFlowerReplacement: Boolean): GuobiaoRuleConfig {
    val state = context.currentGame.tableState
    require(state.players.size == PLAYER_COUNT) { "Guobiao debug scenarios require four players" }
    return (state.config as? GuobiaoRuleConfig ?: GuobiaoRuleConfig()).copy(useFlowerTiles = true, optionalFlowerReplacement = optionalFlowerReplacement)
}

/** 呼叫者起手的花牌張數。 */
private const val INVOKER_FLOWERS: Int = 2

/** 放在牌牆中段的花牌張數：全部八張扣掉呼叫者兩張與下家一張。 */
private const val WALL_FLOWERS: Int = 5

/** 呼叫者起手花牌以外的十一張牌。 */
private val INVOKER_HAND: List<Tile> = listOf(Tile.Honor.Red, Tile.Honor.Green, Tile.Honor.White).flatMap { tile -> List(3) { tile } } +
    listOf(Tile.Numeric(Tile.Suit.Character, 2), Tile.Numeric(Tile.Suit.Character, 3))

/** 呼叫者依序摸到的第一張牌與兩張補牌。 */
private val INVOKER_DRAWS: List<Tile> = listOf(Tile.Numeric(Tile.Suit.Dot, 5), Tile.Numeric(Tile.Suit.Dot, 5), Tile.Numeric(Tile.Suit.Character, 4))
