package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenario
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugScriptedAiStrategy
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.formalFirstRoundKeepingSeats
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongRuleModule
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongDiscardPile
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes
import kotlin.uuid.Uuid

/**
 * 香港麻將的驗收情境，四人桌適用。
 *
 * - 以正式初始化流程發牌，牌張識別碼、牌牆結構與實體座標都沿用正式初始化的結果。
 * - 座位沿用這一桌目前的座位。除了包牌的情境，都由呼叫者當莊家。
 * - 載入後改用香港麻將，使用花牌，起糊 3 番。這一桌原本是香港麻將時沿用其餘設定。
 */
internal object HongKongDebugGameScenarios {
    /** 所有香港麻將驗收情境。 */
    val all: List<DebugGameScenario> = listOf(
        HongKongOpeningScenario(
            id = "mahjongcraft:hongkong/debug/opening_limit_hand",
            invokerFlowers = 2,
            nextPlayerFlowers = 1,
            invokerHand = LIMIT_HAND_TILES,
            invokerDraws = LIMIT_HAND_DRAWS,
        ),
        HongKongOpeningScenario(
            id = "mahjongcraft:hongkong/debug/flower_win",
            invokerFlowers = 7,
            nextPlayerFlowers = 0,
            invokerHand = emptyList(),
            invokerDraws = emptyList(),
        ),
        HongKongRobbedKongScenario,
        HongKongBeforeLiabilityScenario(
            id = "mahjongcraft:hongkong/debug/before_twelve_tile_liability",
            meldTiles = listOf(character(2), character(5), bamboo(8)),
            standingTiles = listOf(dot(3), dot(3), Tile.Honor.East, Tile.Honor.North),
            calledTile = dot(3),
            selfDrawnTile = Tile.Honor.East,
        ),
        HongKongBeforeLiabilityScenario(
            id = "mahjongcraft:hongkong/debug/before_big_three_dragons_liability",
            meldTiles = listOf(Tile.Honor.Green, Tile.Honor.Red),
            standingTiles = listOf(Tile.Honor.White, Tile.Honor.White, character(2), character(3), dot(5), dot(5), Tile.Honor.North),
            calledTile = Tile.Honor.White,
            selfDrawnTile = character(4),
        ),
    )
}

/**
 * 呼叫者當莊家、起手有花牌的正式開局。載入後與正式開局相同，接著依序補花。沒有放到手上的花牌都在牌牆中段。
 *
 * - 起手兩張花時，補完花就能自摸大四喜，用來驗收例牌的展示與結算。
 * - 起手七張花時，亮出花牌後會詢問是否花糊。
 *
 * @property id 情境識別碼。
 * @property invokerFlowers 呼叫者起手的花牌張數。
 * @property nextPlayerFlowers 下家起手的花牌張數。
 * @property invokerHand 呼叫者起手花牌以外的牌。為空時沿用發到的牌。
 * @property invokerDraws 呼叫者依序摸到的第一張牌與補牌。為空時沿用牌牆的牌。
 */
private class HongKongOpeningScenario(
    override val id: String,
    private val invokerFlowers: Int,
    private val nextPlayerFlowers: Int,
    private val invokerHand: List<Tile>,
    private val invokerDraws: List<Tile>,
) : DebugGameScenario {
    override fun build(context: DebugGameScenarioContext): DebugGameScenarioResult {
        val module = hongKongScenarioModule(context)
        val initialization = formalFirstRoundKeepingSeats(context, module, dealerPlayerId = context.invokingPlayerId)
        val dealt = initialization.tableState.withOpeningFaces(initialization.tableState.seatOf(context.invokingPlayerId))
        val organized = dealt.copy(players = dealt.players.map { player -> player.copy(hand = player.hand.organize(module.tileOrder)) })
        return DebugGameScenarioResult(
            game = context.currentGame.withTableState(organized),
            wallStructure = requireNotNull(initialization.wallStructure) { "Hong Kong initialization did not produce wall structure" },
            wallLayout = requireNotNull(initialization.initialPhysicalWallLayout) { "Hong Kong initialization did not produce physical wall layout" },
            presentation = DebugGameScenarioPresentation.InitialRound(
                dealOrderHandTileIdsBySeatIndex = dealt.handTileIdsBySeatIndex(),
                postFlipHandTileIdsBySeatIndex = organized.handTileIdsBySeatIndex(),
            ),
        )
    }

    /**
     * 放好花牌與呼叫者會拿到的牌。牌牆尾端每墩先取上層，所以倒數第二張最先補出。
     *
     * @param invokerIndex 呼叫者的座位索引，也是莊家。
     * @return 換好牌面的桌況。
     */
    private fun TableState.withOpeningFaces(invokerIndex: Int): TableState {
        val wall = tileWall.getAllTiles()
        val draws = listOf(wall.first(), wall[wall.size - 2], wall.last())
        val wallFlowers = HongKongTileTypes.ALL.size - invokerFlowers - nextPlayerFlowers
        val flowerTiles = handTilesOf(invokerIndex).takeLast(invokerFlowers) + handTilesOf(invokerIndex + 1).take(nextPlayerFlowers) + wall.drop(wall.size / 2).take(wallFlowers)
        return withFaces(
            assignments = buildList {
                addAll(handTilesOf(invokerIndex).zip(invokerHand) { tile, face -> tile.id to face })
                addAll(draws.zip(invokerDraws) { tile, face -> tile.id to face })
                addAll(flowerTiles.zip(HongKongTileTypes.ALL) { tile, type -> tile.id to Tile.Extension(type) })
            },
        )
    }

    /** 各座位手牌的牌張識別碼，依目前的排列順序。 */
    private fun TableState.handTileIdsBySeatIndex(): Map<Int, List<Uuid>> = players.withIndex().associate { (seatIndex, player) ->
        seatIndex to player.hand.tiles.map { it.id }
    }
}

/**
 * 搶槓：呼叫者當莊家，碰過五筒又摸到最後一張五筒，下家只聽五筒。
 *
 * - 呼叫者加槓五筒時，下家搶槓食糊，由呼叫者支付三家的分數。下家的牌是平糊、無花，加上搶槓正好 3 番。
 * - 呼叫者直接打出五筒時，下家只有 2 番，不能食糊。
 * - 下家能食糊就食糊，其他兩家只摸切。
 */
private object HongKongRobbedKongScenario : DebugGameScenario {
    override val id: String = "mahjongcraft:hongkong/debug/robbed_kong"

    override fun build(context: DebugGameScenarioContext): DebugGameScenarioResult {
        val module = hongKongScenarioModule(context)
        val initialization = formalFirstRoundKeepingSeats(context, module, dealerPlayerId = context.invokingPlayerId)
        val initial = initialization.tableState
        val invokerIndex = initial.seatOf(context.invokingPlayerId)
        val dealt = initial.withFaces(
            assignments = buildList {
                ROBBED_KONG_HANDS.forEachIndexed { offset, faces ->
                    addAll(initial.handTilesOf(invokerIndex + offset).zip(faces) { tile, face -> tile.id to face })
                }
                add(initial.tileWall.getAllTiles().first().id to ROBBED_TILE)
            },
        )
        val state = dealt.copy(
            players = dealt.players.mapIndexed { index, player ->
                if (index == invokerIndex) player.withClaimedPons(dealt.handTilesOf(index), ponCount = 1, module) else player.copy(hand = player.hand.organize(module.tileOrder))
            },
        ).withInvokerToAct(context.invokingPlayerId)
        val winnerId = state.players[(invokerIndex + 1) % PLAYER_COUNT].id
        return DebugGameScenarioResult(
            game = context.currentGame.withTableState(state).copy(aiPlayerStrategyKeys = context.scriptedStrategies(winnerId)),
            wallStructure = requireNotNull(initialization.wallStructure) { "Hong Kong initialization did not produce wall structure" },
            wallLayout = requireNotNull(initialization.initialPhysicalWallLayout) { "Hong Kong initialization did not produce physical wall layout" },
        )
    }
}

/**
 * 包牌：呼叫者的上家當莊家，剛打出第一張牌，呼叫者碰了就由上家包牌。
 *
 * - 碰完打出北風後聽牌。其他三家只摸切，輪到呼叫者時正好自摸，由上家支付三家的分數。
 * - 其他三家的立牌沒有對子，不能碰呼叫者打出的牌。
 * - 載入後開啟包牌。
 *
 * @property id 情境識別碼。
 * @property meldTiles 呼叫者已經碰過的牌，每種一組。
 * @property standingTiles 呼叫者的立牌。
 * @property calledTile 上家剛打出的牌。
 * @property selfDrawnTile 呼叫者下一次摸到的牌。
 */
private class HongKongBeforeLiabilityScenario(
    override val id: String,
    private val meldTiles: List<Tile>,
    private val standingTiles: List<Tile>,
    private val calledTile: Tile,
    private val selfDrawnTile: Tile,
) : DebugGameScenario {
    override fun build(context: DebugGameScenarioContext): DebugGameScenarioResult {
        val module = hongKongScenarioModule(context)
        val seats = context.currentGame.tableState
        val dealer = seats.players[(seats.seatOf(context.invokingPlayerId) + PLAYER_COUNT - 1) % PLAYER_COUNT]
        val initialization = formalFirstRoundKeepingSeats(context, module, dealerPlayerId = dealer.id)
        val initial = initialization.tableState
        val invokerIndex = initial.seatOf(context.invokingPlayerId)
        val discarderIndex = initial.seatOf(dealer.id)
        val dealt = initial.withFaces(
            assignments = buildList {
                initial.players.indices.forEach { seatIndex ->
                    val faces = if (seatIndex == invokerIndex) meldTiles.flatMap { tile -> List(PON_SIZE) { tile } } + standingTiles else LIABILITY_OPPONENT_HAND
                    addAll(initial.handTilesOf(seatIndex).zip(faces) { tile, face -> tile.id to face })
                }
                addAll(initial.tileWall.getAllTiles().zip(listOf(calledTile) + LIABILITY_OPPONENT_DRAWS + selfDrawnTile) { tile, face -> tile.id to face })
            },
        )

        val draw = dealt.tileWall.draw()
        val called = requireNotNull(draw.tile) { "The live wall is empty" }
        val players = dealt.players.mapIndexed { seatIndex, player ->
            val organized = player.copy(hand = player.hand.organize(module.tileOrder))
            when (seatIndex) {
                invokerIndex -> player.withClaimedPons(dealt.handTilesOf(seatIndex), ponCount = meldTiles.size, module)
                discarderIndex -> organized.copy(
                    discardPile = HongKongDiscardPile().discardTile(called),
                    actionHistory = listOf(GameAction.Draw, GameAction.Discard(called.id)),
                )
                else -> organized
            }
        }
        val state = dealt.copy(
            players = players,
            tileWall = draw.wall,
            physicalWallLayout = dealt.physicalWallLayout?.retainOnly(draw.wall.getAllTiles().mapTo(mutableSetOf()) { it.id }),
            currentPlayerIndex = discarderIndex,
            discardOrder = listOf(called.id),
            turnPhase = TurnPhase.AwaitingDiscardReaction(
                reaction = PendingReaction(
                    discarderId = dealer.id,
                    tileId = called.id,
                    eligiblePlayerIds = setOf(context.invokingPlayerId),
                    ronPlayerIds = emptySet(),
                    id = Uuid.random(),
                ),
            ),
        )
        return DebugGameScenarioResult(
            game = context.currentGame.withTableState(state).copy(aiPlayerStrategyKeys = context.scriptedStrategies(winnerId = null)),
            wallStructure = requireNotNull(initialization.wallStructure) { "Hong Kong initialization did not produce wall structure" },
            wallLayout = requireNotNull(initialization.initialPhysicalWallLayout) { "Hong Kong initialization did not produce physical wall layout" },
        )
    }
}

/**
 * 情境載入後使用的香港麻將規則，一律使用花牌、可以包牌，起糊 3 番。這一桌原本是香港麻將時沿用其餘設定。
 *
 * @param context 建立情境的內容。
 * @return 香港麻將規則模組。
 */
private fun hongKongScenarioModule(context: DebugGameScenarioContext): HongKongRuleModule {
    val state = context.currentGame.tableState
    require(state.players.size == PLAYER_COUNT) { "Hong Kong debug scenarios require four players" }
    val config = (state.config as? HongKongRuleConfig ?: HongKongRuleConfig()).copy(
        useFlowerTiles = true,
        liability = true,
        minimumWinConstraint = HongKongRuleConfig.STANDARD_MINIMUM_FAN,
    )
    return HongKongRuleModule(HongKongRuleModuleIds.HONG_KONG, config)
}

/**
 * 電腦玩家的策略：指定的玩家能食糊就食糊，其他玩家只摸切。呼叫者的策略不變。
 *
 * @param winnerId 能食糊就食糊的玩家。沒有時為 null。
 * @return 以玩家識別碼對應的策略。
 */
private fun DebugGameScenarioContext.scriptedStrategies(winnerId: Uuid?): Map<Uuid, String> = currentGame.aiPlayerStrategyKeys.mapValues { (playerId, current) ->
    when (playerId) {
        invokingPlayerId -> current
        winnerId -> DebugScriptedAiStrategy.WIN_FIRST_KEY
        else -> DebugScriptedAiStrategy.TSUMOGIRI_KEY
    }
}

/**
 * 把手牌最前面的牌改成碰自對家的副露。
 *
 * @param tiles 已換好牌面的手牌，前面每三張相同的牌是一組碰。
 * @param ponCount 碰的組數。
 * @param module 用來整理立牌順序的規則模組。
 * @return 排好手牌的玩家。
 */
private fun MahjongPlayer.withClaimedPons(tiles: List<IdentifiedTile>, ponCount: Int, module: HongKongRuleModule): MahjongPlayer = copy(
    hand = Hand(
        tiles = tiles.drop(ponCount * PON_SIZE),
        melds = tiles.take(ponCount * PON_SIZE).chunked(PON_SIZE).map { claimedMeld(MeldType.Pon, it, RelativeDirection.Across) },
    ).organize(module.tileOrder),
)

/** 指定數字的萬子。 */
private fun character(value: Int): Tile = Tile.Numeric(Tile.Suit.Character, value)

/** 指定數字的筒子。 */
private fun dot(value: Int): Tile = Tile.Numeric(Tile.Suit.Dot, value)

/** 指定數字的條子。 */
private fun bamboo(value: Int): Tile = Tile.Numeric(Tile.Suit.Bamboo, value)

/** 一組碰的張數。 */
private const val PON_SIZE: Int = 3

/** 例牌情境中呼叫者起手花牌以外的十一張牌：差一張北風就是大四喜。 */
private val LIMIT_HAND_TILES: List<Tile> = listOf(Tile.Honor.East, Tile.Honor.South, Tile.Honor.West).flatMap { tile -> List(3) { tile } } +
    listOf(Tile.Honor.North, Tile.Honor.North)

/** 例牌情境中呼叫者依序摸到的第一張牌與兩張補牌。 */
private val LIMIT_HAND_DRAWS: List<Tile> = listOf(dot(5), dot(5), Tile.Honor.North)

/** 搶槓情境中被搶的牌。 */
private val ROBBED_TILE: Tile = dot(5)

/** 搶槓情境中各家發到的十三張牌，依呼叫者、下家、對家、上家排列。呼叫者的前三張是碰過的五筒，最後兩家都沒有聽牌。 */
private val ROBBED_KONG_HANDS: List<List<Tile>> = run {
    val idle = (1..8).map(::bamboo) + listOf(2, 4, 6, 8).map(::character) + dot(8)
    listOf(
        List(PON_SIZE) { ROBBED_TILE } + listOf(1, 3, 5, 7, 9).map(::character) + listOf(2, 4, 6, 7, 9).map(::dot),
        (1..9).map(::character) + listOf(dot(4), dot(6), bamboo(1), bamboo(1)),
        idle,
        idle,
    )
}

/** 包牌情境中其他三家的十三張立牌：沒有對子，也沒有兩張可以上牌的搭子。 */
private val LIABILITY_OPPONENT_HAND: List<Tile> = listOf(1, 4, 7).flatMap { listOf(character(it), dot(it), bamboo(it)) } +
    listOf(character(9), dot(9), bamboo(9), Tile.Honor.South)

/** 包牌情境中，呼叫者打出北風後其他三家依序摸到的牌。 */
private val LIABILITY_OPPONENT_DRAWS: List<Tile> = listOf(bamboo(2), bamboo(3), bamboo(5))
