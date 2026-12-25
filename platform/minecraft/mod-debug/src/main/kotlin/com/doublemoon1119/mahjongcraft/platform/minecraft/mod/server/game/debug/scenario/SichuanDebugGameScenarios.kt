package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenario
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugScriptedAiStrategy
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.formalFirstRoundKeepingSeats
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanRuleModule
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanAfterWin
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
    val all: List<DebugGameScenario> = listOf(
        SichuanOpeningScenario,
        SichuanContinuingWinScenario(id = "mahjongcraft:sichuan/debug/blood_battle_win", afterWin = SichuanAfterWin.BLOOD_BATTLE),
        SichuanContinuingWinScenario(id = "mahjongcraft:sichuan/debug/blood_flow_win", afterWin = SichuanAfterWin.BLOOD_FLOW),
        SichuanClaimedWinScenario(id = "mahjongcraft:sichuan/debug/blood_battle_claimed_win", afterWin = SichuanAfterWin.BLOOD_BATTLE),
        SichuanClaimedWinScenario(id = "mahjongcraft:sichuan/debug/blood_flow_claimed_win", afterWin = SichuanAfterWin.BLOOD_FLOW),
    )
}

/**
 * 四川麻將的正式開局：呼叫者當莊家，載入後與正式開局相同，接著開始局首的選擇，例如換三張與定缺。
 */
private object SichuanOpeningScenario : DebugGameScenario {
    override val id: String = "mahjongcraft:sichuan/debug/opening"

    override fun build(context: DebugGameScenarioContext): DebugGameScenarioResult {
        val currentGame = context.currentGame
        val config = sichuanScenarioConfig(context)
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
        return DebugGameScenarioResult(
            game = currentGame.withTableState(organized),
            wallStructure = requireNotNull(initialization.wallStructure) { "Sichuan initialization did not produce wall structure" },
            wallLayout = requireNotNull(initialization.initialPhysicalWallLayout) { "Sichuan initialization did not produce physical wall layout" },
            presentation = DebugGameScenarioPresentation.InitialRound(
                dealOrderHandTileIdsBySeatIndex = dealOrderHandTileIdsBySeatIndex,
                postFlipHandTileIdsBySeatIndex = postFlipHandTileIdsBySeatIndex,
            ),
        )
    }
}

/**
 * 呼叫者當莊家、已摸到和牌張，自摸後本局繼續。局首的換三張與定缺已經做完。
 *
 * - 呼叫者的立牌是一到九萬、一二三筒與一張五筒，摸到第二張五筒。另外兩張五筒在牌牆尾端，自摸後不會馬上再有人打出。
 * - 其他三家的立牌相同、沒有對子，不會碰、槓或和；全部的人都缺條，三家先打條。
 * - 三家接著各摸到一張九條，輪到呼叫者時摸到九筒。
 * - 血流成河時不能自由換牌。這一桌原本是四川麻將時沿用其餘設定。
 *
 * @property id 情境識別碼。
 * @property afterWin 和牌後的進行方式。
 */
private class SichuanContinuingWinScenario(override val id: String, private val afterWin: SichuanAfterWin) : DebugGameScenario {
    override fun build(context: DebugGameScenarioContext): DebugGameScenarioResult {
        val module = SichuanRuleModule(
            id = SichuanRuleModuleIds.SICHUAN,
            config = sichuanScenarioConfig(context).copy(afterWin = afterWin, freeDiscardAfterWin = false),
        )
        val initialization = formalFirstRoundKeepingSeats(context, module, dealerPlayerId = context.invokingPlayerId)
        val initial = initialization.tableState
        val invokerIndex = initial.seatOf(context.invokingPlayerId)
        val liveTiles = initial.tileWall.getAllTiles()
        val dealt = initial.withFaces(
            assignments = buildList {
                initial.players.indices.forEach { seatIndex ->
                    val faces = if (seatIndex == invokerIndex) CONTINUING_WIN_INVOKER_HAND else CONTINUING_WIN_OPPONENT_HAND
                    addAll(initial.handTilesOf(seatIndex).zip(faces) { tile, face -> tile.id to face })
                }
                addAll(liveTiles.zip(CONTINUING_WIN_DRAWS) { tile, face -> tile.id to face })
                addAll(liveTiles.takeLast(CONTINUING_WIN_REMAINING_WAITS).map { it.id to CONTINUING_WIN_WAIT })
            },
        )
        val state = dealt.copy(
            players = dealt.players.map { player ->
                player.copy(
                    hand = player.hand.organize(module.tileOrder),
                    components = player.components.with(SichuanPlayerComponents.VOID_SUIT, Tile.Suit.Bamboo),
                )
            },
        ).withInvokerToAct(context.invokingPlayerId)
        return DebugGameScenarioResult(
            game = context.currentGame.withTableState(state),
            wallStructure = requireNotNull(initialization.wallStructure) { "Sichuan initialization did not produce wall structure" },
            wallLayout = requireNotNull(initialization.initialPhysicalWallLayout) { "Sichuan initialization did not produce physical wall layout" },
        )
    }
}

/**
 * 呼叫者當莊家，碰過五筒又摸到最後一張五筒，下家與對家都只聽五筒，和牌後本局繼續。
 *
 * - 呼叫者打出五筒是一炮兩響，加槓五筒則兩家一起搶槓。
 * - 下家與對家能和牌就和牌，上家只摸切。局首的換三張與定缺已經做完，全部的人都缺條。
 * - 這一桌原本是四川麻將時沿用其餘設定。
 *
 * @property id 情境識別碼。
 * @property afterWin 和牌後的進行方式。
 */
private class SichuanClaimedWinScenario(override val id: String, private val afterWin: SichuanAfterWin) : DebugGameScenario {
    override fun build(context: DebugGameScenarioContext): DebugGameScenarioResult {
        val module = SichuanRuleModule(SichuanRuleModuleIds.SICHUAN, sichuanScenarioConfig(context).copy(afterWin = afterWin))
        val initialization = formalFirstRoundKeepingSeats(context, module, dealerPlayerId = context.invokingPlayerId)
        val initial = initialization.tableState
        val invokerIndex = initial.seatOf(context.invokingPlayerId)
        val dealt = initial.withFaces(
            assignments = buildList {
                CLAIMED_WIN_HANDS.forEachIndexed { offset, faces ->
                    addAll(initial.handTilesOf(invokerIndex + offset).zip(faces) { tile, face -> tile.id to face })
                }
                add(initial.tileWall.getAllTiles().first().id to CLAIMED_WIN_TILE)
            },
        )
        val state = dealt.copy(
            players = dealt.players.mapIndexed { index, player ->
                val hand = if (index == invokerIndex) player.hand.withClaimedPon() else player.hand
                player.copy(
                    hand = hand.organize(module.tileOrder),
                    components = player.components.with(SichuanPlayerComponents.VOID_SUIT, Tile.Suit.Bamboo),
                )
            },
        ).withInvokerToAct(context.invokingPlayerId)
        val winnerIds = (1..2).map { state.players[(invokerIndex + it) % PLAYER_COUNT].id }
        val strategyKeys = context.currentGame.aiPlayerStrategyKeys.mapValues { (playerId, current) ->
            when (playerId) {
                context.invokingPlayerId -> current
                in winnerIds -> DebugScriptedAiStrategy.WIN_FIRST_KEY
                else -> DebugScriptedAiStrategy.TSUMOGIRI_KEY
            }
        }
        return DebugGameScenarioResult(
            game = context.currentGame.withTableState(state).copy(aiPlayerStrategyKeys = strategyKeys),
            wallStructure = requireNotNull(initialization.wallStructure) { "Sichuan initialization did not produce wall structure" },
            wallLayout = requireNotNull(initialization.initialPhysicalWallLayout) { "Sichuan initialization did not produce physical wall layout" },
        )
    }

    /** 把三張五筒從立牌改成碰自對家的副露。 */
    private fun Hand.withClaimedPon(): Hand {
        val claimed = tiles.filter { it.tile == CLAIMED_WIN_TILE }
        return copy(
            tiles = tiles - claimed.toSet(),
            melds = listOf(
                element = Meld(
                    type = MeldType.Pon,
                    tiles = claimed,
                    sourceTile = claimed.last(),
                    sourceDirection = RelativeDirection.Across,
                    publiclyRevealedTileIds = claimed.map { it.id }.toSet(),
                    faceDownTileIds = emptySet(),
                ),
            ),
        )
    }
}

/**
 * 情境載入後使用的四川麻將設定。這一桌原本是四川麻將時沿用它的設定。
 *
 * @param context 建立情境的內容。
 * @return 四川麻將設定。
 */
private fun sichuanScenarioConfig(context: DebugGameScenarioContext): SichuanRuleConfig {
    val state = context.currentGame.tableState
    require(state.players.size == PLAYER_COUNT) { "Sichuan debug scenarios require four players" }
    return state.config as? SichuanRuleConfig ?: SichuanRuleConfig()
}

/** 自摸後本局繼續的情境中呼叫者聽的牌。 */
private val CONTINUING_WIN_WAIT: Tile = Tile.Numeric(Tile.Suit.Dot, 5)

/** 自摸後本局繼續的情境中呼叫者的十三張立牌。 */
private val CONTINUING_WIN_INVOKER_HAND: List<Tile> = buildList {
    (1..9).mapTo(this) { Tile.Numeric(Tile.Suit.Character, it) }
    (1..3).mapTo(this) { Tile.Numeric(Tile.Suit.Dot, it) }
    add(CONTINUING_WIN_WAIT)
}

/** 自摸後本局繼續的情境中其他三家的十三張立牌：沒有對子，八張是定缺的條。 */
private val CONTINUING_WIN_OPPONENT_HAND: List<Tile> = buildList {
    (1..8).mapTo(this) { Tile.Numeric(Tile.Suit.Bamboo, it) }
    listOf(2, 4, 6, 8).mapTo(this) { Tile.Numeric(Tile.Suit.Character, it) }
    add(Tile.Numeric(Tile.Suit.Dot, 8))
}

/** 自摸後本局繼續的情境中活牌最前端的牌：呼叫者的和牌張、三家各一張九條，再來是呼叫者的九筒。 */
private val CONTINUING_WIN_DRAWS: List<Tile> = buildList {
    add(CONTINUING_WIN_WAIT)
    repeat(3) { add(Tile.Numeric(Tile.Suit.Bamboo, 9)) }
    add(Tile.Numeric(Tile.Suit.Dot, 9))
}

/** 自摸後本局繼續的情境中，牌牆尾端放幾張剩下的和牌張。 */
private const val CONTINUING_WIN_REMAINING_WAITS = 2

/** 別家和呼叫者的牌的情境中，兩家一起和的牌。 */
private val CLAIMED_WIN_TILE: Tile = Tile.Numeric(Tile.Suit.Dot, 5)

/**
 * 別家和呼叫者的牌的情境中各家發到的十三張牌，依呼叫者、下家、對家、上家排列。
 *
 * - 呼叫者有三張五筒，其餘都不成對。
 * - 下家與對家是一到九萬、四六筒與一對，只聽五筒。
 * - 上家沒有五筒，也沒有對子，八張是定缺的條。
 */
private val CLAIMED_WIN_HANDS: List<List<Tile>> = run {
    fun characters(vararg values: Int) = values.map { Tile.Numeric(Tile.Suit.Character, it) }
    fun dots(vararg values: Int) = values.map { Tile.Numeric(Tile.Suit.Dot, it) }
    listOf(
        characters(1, 3, 5, 7, 9) + dots(2, 4, 6, 7, 9, 5, 5, 5),
        characters(1, 2, 3, 4, 5, 6, 7, 8, 9) + dots(4, 6, 1, 1),
        characters(1, 2, 3, 4, 5, 6, 7, 8, 9) + dots(4, 6, 3, 3),
        CONTINUING_WIN_OPPONENT_HAND,
    )
}
