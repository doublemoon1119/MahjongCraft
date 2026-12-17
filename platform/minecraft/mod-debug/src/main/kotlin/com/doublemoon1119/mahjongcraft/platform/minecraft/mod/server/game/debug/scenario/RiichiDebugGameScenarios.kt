package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.dealBatchSizes
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile.DiscardEntry
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.MatchRoundPosition
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.layout.InitialPhysicalWallLayoutContext
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallLayoutResult
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPhysicalLayout
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallOpening
import com.doublemoon1119.mahjongcraft.logic.table.layout.policy.InitialPhysicalWallLayoutDecision
import com.doublemoon1119.mahjongcraft.logic.table.layout.policy.PhysicalWallLayoutPolicy
import com.doublemoon1119.mahjongcraft.logic.table.layout.policy.PhysicalWallLayoutTransitionContext
import com.doublemoon1119.mahjongcraft.logic.table.layout.policy.PhysicalWallLayoutTransitionDecision
import com.doublemoon1119.mahjongcraft.logic.table.layout.policy.platform.createInitialLayoutValidated
import com.doublemoon1119.mahjongcraft.logic.table.layout.policy.platform.resolveTransitionValidated
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.rule.DebugAutoNorthRiichiRuleModule
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule.DebugAutoNorthRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule.DebugNotenDeclarationRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule.DebugNotenDeclarationRiichiRuleModule
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule.DebugWinnerDealerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.rule.DebugWinnerDealerRiichiRuleModule
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenario
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugScenarioRule
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.formalFirstRoundKeepingSeats
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.scenarioDiscardOrder
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiFamilyRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RIICHI_GAME_ACTION
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RIICHI_STICK_POINTS
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDeclaration
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDeclarationKind
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiWallProgress
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleModule
import kotlin.uuid.Uuid

/** 內建的日麻權威情境。除了開局與三人日麻情境以外都只適用四人日麻。 */
object RiichiDebugGameScenarios {
    /** 所有內建日麻 debug 情境。 */
    val all: List<DebugGameScenario> = buildList {
        add(RiichiBeforeAnkanScenario("mahjongcraft:riichi/debug/before_ankan_1", 0))
        add(RiichiBeforeAnkanScenario("mahjongcraft:riichi/debug/before_ankan_2", 1))
        add(RiichiBeforeAnkanScenario("mahjongcraft:riichi/debug/before_ankan_3", 2))
        add(RiichiBeforeAnkanScenario("mahjongcraft:riichi/debug/before_ankan_4", 3))
        add(RiichiBeforeAnkanScenario("mahjongcraft:riichi/debug/before_ankan_at_break_1", 0, AT_BREAK_WALL_OPENING))
        add(RiichiBeforeAnkanScenario("mahjongcraft:riichi/debug/before_ankan_at_break_2", 1, AT_BREAK_WALL_OPENING))
        add(RiichiBeforeAnkanScenario("mahjongcraft:riichi/debug/before_ankan_at_break_3", 2, AT_BREAK_WALL_OPENING))
        add(RiichiBeforeAnkanScenario("mahjongcraft:riichi/debug/before_ankan_at_break_4", 3, AT_BREAK_WALL_OPENING))
        add(RiichiBeforeMinkanScenario("mahjongcraft:riichi/debug/before_minkan_1"))
        add(RiichiBeforeMinkanScenario("mahjongcraft:riichi/debug/before_minkan_at_break_1", AT_BREAK_WALL_OPENING))
        add(RiichiBeforePaoPonScenario)
        add(RiichiBeforeSuuchaRiichiScenario)
        add(RiichiOpeningScenario("mahjongcraft:riichi/debug/wall_opening"))
        add(RiichiOpeningScenario("mahjongcraft:riichi/debug/washizu_opening", requiresWallless = true))
        addAll(RiichiFuritenDebugGameScenarios.all)
        addAll(RiichiIppatsuDebugGameScenarios.all)
        addAll(RiichiIppatsuDebugGameScenarios.ruleVariants)
        addAll(RiichiAutomaticControlDebugGameScenarios.all)
        addAll(RiichiMeldDebugGameScenarios.all)
        addAll(RiichiShowcaseDebugGameScenarios.all)
        addAll(RiichiSeatChangeDebugGameScenarios.all)
        addAll(RiichiRuleDecisionDebugGameScenarios.all)
        addAll(ThreePlayerRiichiDebugGameScenarios.all)
    }
}

/**
 * 情境預設的開門位置。
 *
 * 這個位置下保留牌軌道的頭端會被 `SingleSideReservedWallTrackPlanner` 的最小頭端限制推離開門點，王牌區
 * 因此不與活牌末端相鄰。
 */
internal val DEFAULT_WALL_OPENING = WallOpening(wallSideOffsetFromDealer = 0, stacksFromRight = 8)

/**
 * 王牌區緊貼開門點、因此與活牌末端相鄰的開門位置。
 *
 * 王牌區與活牌區的分界、以及槓後補入牌與活牌末端的相對位置，只有在兩區相鄰時才會真正被檢驗。
 * [DEFAULT_WALL_OPENING] 下兩區隔得太遠，這類幾何問題不會顯現。
 */
private val AT_BREAK_WALL_OPENING = WallOpening(wallSideOffsetFromDealer = 0, stacksFromRight = 10)

/** 建立前三家已立直、呼叫者可合法宣告第四家立直的四人日麻情境。 */
private object RiichiBeforeSuuchaRiichiScenario : DebugGameScenario {
    override val id: String = "mahjongcraft:riichi/debug/before_suucha_riichi"

    override fun build(context: DebugGameScenarioContext): DebugGameScenarioResult {
        val currentGame = context.currentGame
        require(currentGame.tableState.players.size == PLAYER_COUNT) { "Riichi debug scenarios require four players" }
        require(baseRiichiConfig(currentGame) is RiichiRuleConfig) { "Riichi debug scenarios require a Riichi game" }
        val invokingPlayerIndex = currentGame.tableState.players.indexOfFirst { it.id == context.invokingPlayerId }
        require(invokingPlayerIndex >= 0) { "Invoking player does not belong to the game" }

        val config = scenarioConfig(currentGame)
        val module = RiichiRuleModule(RiichiRuleModuleIds.RIICHI, config)
        val opening = DEFAULT_WALL_OPENING
        val inventory = module.createWallFactory(module.config.maxPlayers).create(MatchSeed.generate().roundRandomness(roundOrdinal = 0).wall).getAllTiles().sortedBy { it.tile.stableSortKey() }
        val availableTiles = inventory.toMutableList()
        val invokingStandingTiles = takeTiles(
            tiles = availableTiles,
            requestedTiles = listOf(1, 1, 1, 2, 3, 4, 5, 6, 7, 8, 9, 9, 9)
                .map { value -> Tile.Numeric(Tile.Suit.Character, value) },
        )
        val invokingDrawnTile = takeTiles(availableTiles, listOf(Tile.Honor.North)).single()
        val opponentHands = List(PLAYER_COUNT - 1) { takeDistinctFillers(availableTiles, INITIAL_HAND_SIZE) }
        val opponentRiichiTiles = takeDistinctFillers(availableTiles, PLAYER_COUNT - 1)
        val consumedTiles = buildList {
            addAll(invokingStandingTiles)
            addAll(opponentHands.flatten())
            addAll(opponentRiichiTiles)
            add(invokingDrawnTile)
        }
        val initialReservedTiles = takeFirst(availableTiles, config.reservedTileCount)
        val initialLiveTiles = consumedTiles + availableTiles
        val templateLayout = module.createWallLayout(module.config.maxPlayers).resolve(inventory, opening)
        val structure = remapStructure(templateLayout, initialLiveTiles, initialReservedTiles)
        val layoutResult = TileWallLayoutResult(initialLiveTiles, initialReservedTiles, structure)
        val visibleWallTileIds = (availableTiles + initialReservedTiles).mapTo(mutableSetOf()) { tile -> tile.id }
        val initialPhysicalLayout = when (
            val decision = module.wallLayoutPolicy().createInitialLayoutValidated(
                context = InitialPhysicalWallLayoutContext(layoutResult, opening, visibleWallTileIds),
            )
        ) {
            is InitialPhysicalWallLayoutDecision.Completed -> decision.layout
            is InitialPhysicalWallLayoutDecision.Rejected -> error(decision.reasonId)
        }
        val physicalLayout = TileWallPhysicalLayout(
            placements = initialPhysicalLayout.placements.filterKeys { tileId -> tileId in visibleWallTileIds },
        )

        var opponentIndex = 0
        val players = currentGame.tableState.players.mapIndexed { index, oldPlayer ->
            if (index == invokingPlayerIndex) {
                MahjongPlayer(
                    id = oldPlayer.id,
                    initialSeatIndex = oldPlayer.initialSeatIndex,
                    hand = Hand(tiles = invokingStandingTiles, lastDrawn = invokingDrawnTile),
                    discardPile = RiichiDiscardPile(),
                    components = ComponentSet.EMPTY,
                    score = config.scoreConfig.initialScore,
                    seatWind = Wind.entries[(index - invokingPlayerIndex + PLAYER_COUNT) % PLAYER_COUNT],
                )
            } else {
                val riichiTile = opponentRiichiTiles[opponentIndex]
                val discardAction = GameAction.Discard(riichiTile.id)
                MahjongPlayer(
                    id = oldPlayer.id,
                    initialSeatIndex = oldPlayer.initialSeatIndex,
                    hand = Hand(tiles = opponentHands[opponentIndex]),
                    discardPile = RiichiDiscardPile().discard(DiscardEntry(tile = riichiTile, components = RiichiDiscardComponents.declaration())),
                    components = ComponentSet.EMPTY.with(RiichiPlayerComponents.DECLARATION, RiichiDeclaration(RiichiDeclarationKind.RIICHI, riichiTile.id, false)),
                    score = config.scoreConfig.initialScore - RIICHI_STICK_SCORE,
                    actionHistory = listOf(RIICHI_GAME_ACTION, discardAction),
                    seatWind = Wind.entries[(index - invokingPlayerIndex + PLAYER_COUNT) % PLAYER_COUNT],
                ).also { opponentIndex++ }
            }
        }
        val state = TableState(
            id = currentGame.id,
            players = players,
            discardOrder = scenarioDiscardOrder(players),
            config = config,
            tileWall = TileWall(availableTiles),
            dealerPlayerId = context.invokingPlayerId,
            roundPosition = MatchRoundPosition(sequenceIndex = 0, prevalentWind = Wind.EAST, localRoundNumber = 1),
            currentPlayerIndex = invokingPlayerIndex,
            turnPhase = TurnPhase.AwaitingAction,
            components = ComponentSet.EMPTY.with(RiichiTableComponents.POT_POINTS, (PLAYER_COUNT - 1) * RIICHI_STICK_POINTS).with(RiichiTableComponents.WALL_PROGRESS, RiichiWallProgress()),
            wallOpening = opening,
            reservedWallTiles = initialReservedTiles,
            physicalWallLayout = physicalLayout,
        )
        return DebugGameScenarioResult(
            game = Game(
                tableState = state,
                flowConfig = currentGame.flowConfig,
                matchId = currentGame.matchId,
                aiPlayerStrategyKeys = currentGame.aiPlayerStrategyKeys,
                hostId = currentGame.hostId,
                roomPlayerIds = currentGame.roomPlayerIds,
                roomAdmission = currentGame.roomAdmission,
            ),
            wallStructure = structure,
            wallLayout = initialPhysicalLayout,
        )
    }
}

/**
 * 建立呼叫者可碰上家剛打出的白、以第 3 組三元牌副露湊齊大三元並讓上家成為包牌責任者的四人日麻情境。
 *
 * - 呼叫者為莊家，已碰出發、中兩組，立牌為白白、二三萬、五五筒與一張北。碰白後打出北即聽一、四萬。
 * - 活牌最前端交錯排著四萬與一萬。其他三家摸到後打出即可榮和（包牌榮和），輪到呼叫者時第一張即可自摸（包牌自摸）。
 * - 其他三家的立牌固定為 [PAO_OPPONENT_TILES]：不含一、四萬與三元牌，無法聽牌，也無法吃碰呼叫者的北與和牌張。
 */
private object RiichiBeforePaoPonScenario : DebugGameScenario {
    override val id: String = "mahjongcraft:riichi/debug/before_pao_pon"

    override fun build(context: DebugGameScenarioContext): DebugGameScenarioResult {
        val currentGame = context.currentGame
        require(currentGame.tableState.players.size == PLAYER_COUNT) { "Riichi debug scenarios require four players" }
        require(baseRiichiConfig(currentGame) is RiichiRuleConfig) { "Riichi debug scenarios require a Riichi game" }
        val invokingPlayerIndex = currentGame.tableState.players.indexOfFirst { it.id == context.invokingPlayerId }
        require(invokingPlayerIndex >= 0) { "Invoking player does not belong to the game" }
        val discarderIndex = (invokingPlayerIndex + PLAYER_COUNT - 1) % PLAYER_COUNT

        val config = scenarioConfig(currentGame)
        val module = RiichiRuleModule(RiichiRuleModuleIds.RIICHI, config)
        val opening = DEFAULT_WALL_OPENING
        val inventory = module.createWallFactory(module.config.maxPlayers).create(MatchSeed.generate().roundRandomness(roundOrdinal = 0).wall).getAllTiles().sortedBy { it.tile.stableSortKey() }
        val availableTiles = inventory.toMutableList()
        val invokingMelds = PAO_INVOKING_MELD_TILES.map { tile ->
            val tiles = takeTiles(availableTiles, List(3) { tile })
            Meld(
                type = MeldType.Pon,
                tiles = tiles,
                sourceTile = tiles.last(),
                sourceDirection = RelativeDirection.Across,
                publiclyRevealedTileIds = tiles.map { it.id }.toSet(),
                faceDownTileIds = emptySet(),
            )
        }
        val invokingStandingTiles = takeTiles(availableTiles, PAO_INVOKING_TILES)
        val calledTile = takeTiles(availableTiles, listOf(Tile.Honor.White)).single()
        val winningDraws = takeTiles(
            tiles = availableTiles,
            requestedTiles = List(PAO_WINNING_DRAW_COUNT) { index ->
                Tile.Numeric(Tile.Suit.Character, if (index % 2 == 0) 4 else 1)
            },
        )
        val opponentHands = List(PLAYER_COUNT - 1) { takeTiles(availableTiles, PAO_OPPONENT_TILES) }
        val consumedTiles = buildList {
            invokingMelds.flatMapTo(this) { it.tiles }
            addAll(invokingStandingTiles)
            add(calledTile)
            addAll(opponentHands.flatten())
        }
        val initialReservedTiles = takeFirst(availableTiles, config.reservedTileCount)
        val liveTiles = winningDraws + availableTiles
        val initialLiveTiles = consumedTiles + liveTiles
        val templateLayout = module.createWallLayout(module.config.maxPlayers).resolve(inventory, opening)
        val structure = remapStructure(templateLayout, initialLiveTiles, initialReservedTiles)
        val layoutResult = TileWallLayoutResult(initialLiveTiles, initialReservedTiles, structure)
        val visibleWallTileIds = (liveTiles + initialReservedTiles).mapTo(mutableSetOf()) { tile -> tile.id }
        val initialPhysicalLayout = when (
            val decision = module.wallLayoutPolicy().createInitialLayoutValidated(
                context = InitialPhysicalWallLayoutContext(layoutResult, opening, visibleWallTileIds),
            )
        ) {
            is InitialPhysicalWallLayoutDecision.Completed -> decision.layout
            is InitialPhysicalWallLayoutDecision.Rejected -> error(decision.reasonId)
        }
        val physicalLayout = TileWallPhysicalLayout(
            placements = initialPhysicalLayout.placements.filterKeys { tileId -> tileId in visibleWallTileIds },
        )

        var opponentIndex = 0
        val players = currentGame.tableState.players.mapIndexed { index, oldPlayer ->
            val seatWind = Wind.entries[(index - invokingPlayerIndex + PLAYER_COUNT) % PLAYER_COUNT]
            if (index == invokingPlayerIndex) {
                MahjongPlayer(
                    id = oldPlayer.id,
                    initialSeatIndex = oldPlayer.initialSeatIndex,
                    hand = Hand(tiles = invokingStandingTiles, melds = invokingMelds),
                    discardPile = RiichiDiscardPile(),
                    components = ComponentSet.EMPTY,
                    score = config.scoreConfig.initialScore,
                    seatWind = seatWind,
                )
            } else {
                val discards = index == discarderIndex
                MahjongPlayer(
                    id = oldPlayer.id,
                    initialSeatIndex = oldPlayer.initialSeatIndex,
                    hand = Hand(tiles = opponentHands[opponentIndex]),
                    discardPile = if (discards) RiichiDiscardPile().discardTile(calledTile) else RiichiDiscardPile(),
                    components = ComponentSet.EMPTY,
                    score = config.scoreConfig.initialScore,
                    actionHistory = if (discards) listOf(GameAction.Discard(calledTile.id)) else emptyList(),
                    seatWind = seatWind,
                ).also { opponentIndex++ }
            }
        }
        val state = TableState(
            id = currentGame.id,
            players = players,
            config = config,
            tileWall = TileWall(liveTiles),
            dealerPlayerId = context.invokingPlayerId,
            roundPosition = MatchRoundPosition(sequenceIndex = 0, prevalentWind = Wind.EAST, localRoundNumber = 1),
            currentPlayerIndex = discarderIndex,
            components = ComponentSet.EMPTY.with(RiichiTableComponents.POT_POINTS, 0).with(RiichiTableComponents.WALL_PROGRESS, RiichiWallProgress()),
            discardOrder = scenarioDiscardOrder(players, last = calledTile.id),
            turnPhase = TurnPhase.AwaitingDiscardReaction(
                reaction = PendingReaction(
                    discarderId = players[discarderIndex].id,
                    tileId = calledTile.id,
                    eligiblePlayerIds = setOf(context.invokingPlayerId),
                    ronPlayerIds = setOf(context.invokingPlayerId),
                    id = Uuid.random(),
                ),
            ),
            wallOpening = opening,
            reservedWallTiles = initialReservedTiles,
            physicalWallLayout = physicalLayout,
        )
        return DebugGameScenarioResult(
            game = Game(
                tableState = state,
                flowConfig = currentGame.flowConfig,
                matchId = currentGame.matchId,
                aiPlayerStrategyKeys = currentGame.aiPlayerStrategyKeys,
                hostId = currentGame.hostId,
                roomPlayerIds = currentGame.roomPlayerIds,
                roomAdmission = currentGame.roomAdmission,
            ),
            wallStructure = structure,
            wallLayout = initialPhysicalLayout,
        )
    }
}

/** 使用正式初始化流程建立完整日麻開局呈現情境。四人與三人日麻都適用。 */
private class RiichiOpeningScenario(
    override val id: String,
    private val requiresWallless: Boolean = false,
) : DebugGameScenario {

    override fun build(context: DebugGameScenarioContext): DebugGameScenarioResult {
        val currentGame = context.currentGame
        val module = riichiFamilyScenarioModule(currentGame)
        require(!requiresWallless || !module.config.buildsWall) { "This scenario requires a game without a physical wall" }
        val initialization = formalFirstRoundKeepingSeats(context, module)
        val dealtState = initialization.tableState
        val dealOrderHandTileIdsBySeatIndex = dealtState.players.withIndex().associate { (seatIndex, player) ->
            seatIndex to player.hand.tiles.map { tile -> tile.id }
        }
        val organizedState = dealtState.copy(
            players = dealtState.players.map { player ->
                player.copy(hand = player.hand.organize(module.tileOrder))
            },
        )
        val postFlipHandTileIdsBySeatIndex = organizedState.players.withIndex().associate { (seatIndex, player) ->
            seatIndex to player.hand.tiles.map { tile -> tile.id }
        }
        val diceRoll = dealtState.openingDiceRolls.singleOrNull()?.dice
        val initialPhysicalWallLayout = initialization.initialPhysicalWallLayout
        val wallStructure = if (initialPhysicalWallLayout == null) emptyMap() else requireNotNull(initialization.wallStructure)
        return DebugGameScenarioResult(
            game = Game(
                tableState = organizedState,
                flowConfig = currentGame.flowConfig,
                matchId = currentGame.matchId,
                aiPlayerStrategyKeys = currentGame.aiPlayerStrategyKeys,
                hostId = currentGame.hostId,
                roomPlayerIds = currentGame.roomPlayerIds,
                roomAdmission = currentGame.roomAdmission,
            ),
            wallStructure = wallStructure,
            wallLayout = initialPhysicalWallLayout,
            presentation = DebugGameScenarioPresentation.InitialRound(
                diceRoll = diceRoll,
                dealOrderHandTileIdsBySeatIndex = dealOrderHandTileIdsBySeatIndex,
                postFlipHandTileIdsBySeatIndex = postFlipHandTileIdsBySeatIndex,
            ),
        )
    }
}

/**
 * 建立固定停在下一次暗槓宣告前的四人日麻情境。
 *
 * @property id 情境的完整識別碼。
 * @property completedKanCount 已成立並完成補牌的槓數。
 * @property opening 開門位置，決定王牌區的物理格位。
 */
private class RiichiBeforeAnkanScenario(
    override val id: String,
    private val completedKanCount: Int,
    private val opening: WallOpening = DEFAULT_WALL_OPENING,
) : DebugGameScenario {
    override fun build(context: DebugGameScenarioContext): DebugGameScenarioResult {
        val currentGame = context.currentGame
        require(currentGame.tableState.players.size == PLAYER_COUNT) { "Riichi debug scenarios require four players" }
        require(baseRiichiConfig(currentGame) is RiichiRuleConfig) { "Riichi debug scenarios require a Riichi game" }
        require(currentGame.tableState.players.any { it.id == context.invokingPlayerId }) {
            "Invoking player does not belong to the game"
        }

        val config = scenarioConfig(currentGame)
        val module = RiichiRuleModule(RiichiRuleModuleIds.RIICHI, config)
        val inventory = module.createWallFactory(module.config.maxPlayers).create(MatchSeed.generate().roundRandomness(roundOrdinal = 0).wall).getAllTiles().sortedBy { it.tile.stableSortKey() }
        val availableTiles = inventory.toMutableList()
        val requestedKanCount = completedKanCount + 1
        val kanGroups = selectCompleteGroups(availableTiles, requestedKanCount)
        val targetKan = kanGroups.last()
        val establishedKans = kanGroups.dropLast(1)
        val dealerIndex = currentGame.tableState.players.indexOfFirst { it.id == context.invokingPlayerId }
        val initialHands = createInitialHands(availableTiles, dealerIndex, targetKan, establishedKans)
        val initialDealOrder = interleaveInitialDeal(initialHands, dealerIndex, config.dealBatchSizes())
        val priorNormalDraws = List(establishedKans.size) { takeFirst(availableTiles, 1).single() }
        val dealerDraw = targetKan.last()
        val consumedFromFront = buildList {
            addAll(initialDealOrder)
            addAll(priorNormalDraws)
            add(dealerDraw)
        }
        val initialReservedTiles = takeFirst(availableTiles, config.reservedTileCount)
        val initialLiveTiles = consumedFromFront + availableTiles
        val templateLayout = module.createWallLayout(module.config.maxPlayers).resolve(inventory, opening)
        val structure = remapStructure(templateLayout, initialLiveTiles, initialReservedTiles).toMutableMap()
        val initialLayoutResult = TileWallLayoutResult(initialLiveTiles, initialReservedTiles, structure)
        val initialPhysicalLayout = module.createPhysicalWallLayoutPolicy()?.let { policy ->
            when (
                val decision = policy.createInitialLayoutValidated(
                    context = InitialPhysicalWallLayoutContext(
                        wallLayout = initialLayoutResult,
                        wallOpening = opening,
                        occupiedTileIds = (initialLiveTiles.drop(consumedFromFront.size) + initialReservedTiles)
                            .mapTo(mutableSetOf()) { tile -> tile.id },
                    ),
                )
            ) {
                is InitialPhysicalWallLayoutDecision.Completed -> decision.layout
                is InitialPhysicalWallLayoutDecision.Rejected -> error(decision.reasonId)
            }
        }
        val liveTiles = initialLiveTiles.drop(consumedFromFront.size).toMutableList()
        val reservedTiles = initialReservedTiles.toMutableList()
        val supplementalDiscards = mutableListOf<IdentifiedTile>()
        val wallStages = mutableListOf(WallStage(liveTiles.toList(), reservedTiles.toList()))

        repeat(establishedKans.size) {
            val drawnTile = reservedTiles.removeAt(0)
            val replenishmentTile = liveTiles.removeLast()
            reservedTiles += replenishmentTile
            supplementalDiscards += drawnTile
            wallStages += WallStage(liveTiles.toList(), reservedTiles.toList())
        }

        val players = currentGame.tableState.players.mapIndexed { index, oldPlayer ->
            val establishedKanIndex = opponentOrder(index, dealerIndex)
            val establishedKan = establishedKans.getOrNull(establishedKanIndex)
            val melds = establishedKan?.let { tiles ->
                listOf(
                    element = Meld(
                        type = MeldType.ClosedKan,
                        tiles = tiles,
                        sourceDirection = RelativeDirection.Self,
                        publiclyRevealedTileIds = tiles.map { it.id }.toSet(),
                        faceDownTileIds = setOf(tiles.first().id, tiles.last().id),
                    ),
                )
            }.orEmpty()
            val tiles = initialHands[index].filterNot { tile -> establishedKan?.contains(tile) == true }
            val discardPile = module.createDiscardPile().let { pile ->
                if (establishedKan == null) {
                    pile
                } else {
                    pile.discardTile(priorNormalDraws[establishedKanIndex])
                        .discardTile(supplementalDiscards[establishedKanIndex])
                }
            }
            MahjongPlayer(
                id = oldPlayer.id,
                initialSeatIndex = oldPlayer.initialSeatIndex,
                hand = Hand(tiles = tiles, melds = melds, lastDrawn = dealerDraw.takeIf { index == dealerIndex }),
                discardPile = discardPile,
                score = config.scoreConfig.initialScore,
                seatWind = Wind.entries[(index - dealerIndex + PLAYER_COUNT) % PLAYER_COUNT],
            )
        }
        val tableStateWithoutLayout = TableState(
            id = currentGame.id,
            players = players,
            discardOrder = scenarioDiscardOrder(players),
            config = config,
            tileWall = TileWall(liveTiles),
            dealerPlayerId = context.invokingPlayerId,
            roundPosition = MatchRoundPosition(sequenceIndex = 0, prevalentWind = Wind.EAST, localRoundNumber = 1),
            currentPlayerIndex = dealerIndex,
            turnPhase = TurnPhase.AwaitingAction,
            components = ComponentSet.EMPTY.with(RiichiTableComponents.POT_POINTS, 0).with(RiichiTableComponents.WALL_PROGRESS, RiichiWallProgress(completedSupplementalDrawCount = completedKanCount, revealedKanDoraCount = completedKanCount)),
            wallOpening = opening,
            reservedWallTiles = reservedTiles,
        )
        val currentPhysicalLayout = initialPhysicalLayout?.let { layout ->
            resolveCurrentPhysicalLayout(module, tableStateWithoutLayout, layout, wallStages)
        }
        val tableState = tableStateWithoutLayout.copy(physicalWallLayout = currentPhysicalLayout)
        val presentationLayout = currentPhysicalLayout?.let { layout ->
            TileWallPhysicalLayout(initialPhysicalLayout.placements + layout.placements)
        }
        return DebugGameScenarioResult(
            game = Game(
                tableState = tableState,
                flowConfig = currentGame.flowConfig,
                matchId = currentGame.matchId,
                aiPlayerStrategyKeys = currentGame.aiPlayerStrategyKeys,
                hostId = currentGame.hostId,
                roomPlayerIds = currentGame.roomPlayerIds,
                roomAdmission = currentGame.roomAdmission,
            ),
            wallStructure = if (presentationLayout == null) emptyMap() else structure,
            wallLayout = presentationLayout,
        )
    }

    /**
     * 依正式布局政策重播既有槓牌，取得目前仍留在牌牆中的權威位置。
     *
     * @param module 日麻規則模組。
     * @param stateTemplate 提供玩家與規則設定的桌況模板。
     * @param initialLayout 補牌前的物理布局。
     * @param wallStages 補牌前及每次補牌後的活牌、保留牌快照，至少包含初始階段。
     * @return 重播各次槓後得到的物理布局。
     * @throws IllegalStateException 布局政策拒絕轉換，或未回報槓後的布局變動時拋出。
     */
    private fun resolveCurrentPhysicalLayout(
        module: RiichiRuleModule,
        stateTemplate: TableState,
        initialLayout: TileWallPhysicalLayout,
        wallStages: List<WallStage>,
    ): TileWallPhysicalLayout {
        val firstStageIds = (wallStages.first().liveTiles + wallStages.first().reservedTiles)
            .mapTo(mutableSetOf()) { tile -> tile.id }
        var currentLayout = TileWallPhysicalLayout(initialLayout.placements.filterKeys { tileId -> tileId in firstStageIds })
        wallStages.zipWithNext().forEachIndexed { index, (beforeStage, afterStage) ->
            val beforeState = stateTemplate.copy(
                tileWall = TileWall(beforeStage.liveTiles),
                reservedWallTiles = beforeStage.reservedTiles,
                components = stateTemplate.components.with(RiichiTableComponents.WALL_PROGRESS, RiichiWallProgress(completedSupplementalDrawCount = index, revealedKanDoraCount = index)),
                physicalWallLayout = currentLayout,
            )
            val afterState = stateTemplate.copy(
                tileWall = TileWall(afterStage.liveTiles),
                reservedWallTiles = afterStage.reservedTiles,
                components = stateTemplate.components.with(RiichiTableComponents.WALL_PROGRESS, RiichiWallProgress(completedSupplementalDrawCount = index + 1, revealedKanDoraCount = index + 1)),
            )
            val markerTile = beforeStage.reservedTiles.first()
            val decision = module.wallLayoutPolicy().resolveTransitionValidated(
                context = PhysicalWallLayoutTransitionContext(
                    tableStateBeforeAction = beforeState,
                    tableStateAfterAction = afterState,
                    currentLayout = currentLayout,
                    actorPlayerId = stateTemplate.currentPlayer.id,
                    action = GameAction.Kan(GameAction.KanType.CLOSED_KAN, markerTile.id, emptyList()),
                ),
            )
            currentLayout = when (decision) {
                is PhysicalWallLayoutTransitionDecision.Completed -> decision.layout
                is PhysicalWallLayoutTransitionDecision.Rejected -> error(decision.reasonId)
                PhysicalWallLayoutTransitionDecision.Unchanged -> error("Riichi kan must change the physical wall layout")
            }
        }
        return currentLayout
    }

    /**
     * 建立四家開局十三張手牌，將預定槓牌配置給指定玩家。
     *
     * @param availableTiles 尚未分配的實體牌。填充牌會從中移除。
     * @param dealerIndex 莊家在玩家清單中的索引。
     * @param targetKan 莊家準備宣告的槓牌組。null 時不預放該組。
     * @param establishedKans 按對手順序配置的已成立槓牌組。
     * @return 按玩家索引排列的初始手牌。
     */
    private fun createInitialHands(
        availableTiles: MutableList<IdentifiedTile>,
        dealerIndex: Int,
        targetKan: List<IdentifiedTile>?,
        establishedKans: List<List<IdentifiedTile>>,
    ): List<List<IdentifiedTile>> = List(PLAYER_COUNT) { playerIndex ->
        val establishedKan = establishedKans.getOrNull(opponentOrder(playerIndex, dealerIndex))
        when {
            playerIndex == dealerIndex && targetKan != null ->
                targetKan.take(TARGET_KAN_IN_HAND) + takeDistinctFillers(
                    tiles = availableTiles,
                    count = INITIAL_HAND_SIZE - TARGET_KAN_IN_HAND,
                )

            establishedKan != null -> establishedKan + takeDistinctFillers(
                tiles = availableTiles,
                count = INITIAL_HAND_SIZE - KAN_SIZE,
            )

            else -> takeDistinctFillers(availableTiles, INITIAL_HAND_SIZE)
        }
    }

    /**
     * 依正式開局的批次輪轉順序，把各家手牌攤平成牌牆前端消耗順序。
     *
     * @param hands 按玩家索引排列的初始手牌。
     * @param dealerIndex 第一個發牌的玩家索引。
     * @param batchSizes 各輪每家取得的牌數。總和不得超過任一家手牌張數。
     * @return 按發牌順序串接的實體牌。
     */
    private fun interleaveInitialDeal(
        hands: List<List<IdentifiedTile>>,
        dealerIndex: Int,
        batchSizes: List<Int>,
    ): List<IdentifiedTile> {
        val offsets = IntArray(hands.size)
        return buildList {
            batchSizes.forEach { batchSize ->
                hands.indices.forEach { turnOffset ->
                    val playerIndex = (dealerIndex + turnOffset) % hands.size
                    val start = offsets[playerIndex]
                    addAll(hands[playerIndex].subList(start, start + batchSize))
                    offsets[playerIndex] += batchSize
                }
            }
        }
    }

    /**
     * 將玩家索引換算成不包含莊家的對手順序。
     *
     * @param playerIndex 玩家在四人清單中的索引。
     * @param dealerIndex 莊家的索引。
     * @return 非莊家的對手順序。莊家回傳 [Int.MAX_VALUE]，供安全查詢回傳無項目。
     */
    private fun opponentOrder(playerIndex: Int, dealerIndex: Int): Int = if (playerIndex == dealerIndex) {
        Int.MAX_VALUE
    } else {
        (playerIndex - dealerIndex + PLAYER_COUNT - 1) % PLAYER_COUNT
    }

    /**
     * 從牌庫選出每組四張同牌種的牌組，並移除已選取的實體牌。
     *
     * @param tiles 尚未分配的實體牌。
     * @param count 所需完整牌組數，須為非負值。
     * @return 依牌庫中牌種首次出現順序選出的牌組。
     * @throws IllegalArgumentException 數量為負值，或完整牌組不足時拋出。
     */
    private fun selectCompleteGroups(tiles: MutableList<IdentifiedTile>, count: Int): List<List<IdentifiedTile>> {
        val groups = tiles.groupBy { it.tile }.values.filter { it.size == KAN_SIZE }.take(count)
        require(groups.size == count) { "Not enough complete tile groups in the wall" }
        groups.flatten().forEach(tiles::remove)
        return groups
    }

    private companion object {
        /** 一組槓的實體牌數。 */
        const val KAN_SIZE: Int = 4

        /** 暗槓宣告前放在一般立牌區的同種牌數。 */
        const val TARGET_KAN_IN_HAND: Int = 3
    }
}

/**
 * 重播槓牌布局轉換所需的單一階段牌牆快照。
 *
 * @property liveTiles 此階段仍可一般摸取的活牌。
 * @property reservedTiles 此階段由規則管理的保留牌。
 */
private data class WallStage(
    val liveTiles: List<IdentifiedTile>,
    val reservedTiles: List<IdentifiedTile>,
)

/**
 * 建立固定停在呼叫者可對上一張捨牌宣告大明槓的四人日麻情境。
 *
 * @property id 情境的完整識別碼。
 * @property opening 開門位置，決定王牌區的物理格位。
 */
private class RiichiBeforeMinkanScenario(
    override val id: String,
    private val opening: WallOpening = DEFAULT_WALL_OPENING,
) : DebugGameScenario {
    override fun build(context: DebugGameScenarioContext): DebugGameScenarioResult {
        val base = RiichiBeforeAnkanScenario(id, 0, opening).build(context)
        val state = base.game.tableState
        val claimantIndex = state.players.indexOfFirst { it.id == context.invokingPlayerId }
        val discarderIndex = (claimantIndex + state.players.lastIndex) % state.players.size
        val claimant = state.players[claimantIndex]
        val discardedTile = requireNotNull(claimant.hand.lastDrawn) {
            "Minkan debug scenario requires the fourth matching tile as the prepared draw"
        }
        val discardAction = GameAction.Discard(discardedTile.id)
        val players = state.players.mapIndexed { index, player ->
            when (index) {
                claimantIndex -> player.copy(hand = player.hand.copy(lastDrawn = null))
                discarderIndex -> player.copy(
                    discardPile = player.discardPile.discardTile(discardedTile),
                    actionHistory = player.actionHistory + discardAction,
                )
                else -> player
            }
        }
        val tableState = state.copy(
            players = players,
            currentPlayerIndex = discarderIndex,
            discardOrder = scenarioDiscardOrder(players, last = discardedTile.id),
            turnPhase = TurnPhase.AwaitingDiscardReaction(
                reaction = PendingReaction(
                    discarderId = players[discarderIndex].id,
                    tileId = discardedTile.id,
                    eligiblePlayerIds = setOf(context.invokingPlayerId),
                    ronPlayerIds = setOf(context.invokingPlayerId),
                    id = Uuid.random(),
                ),
            ),
        )
        return base.copy(game = base.game.copy(tableState = tableState))
    }
}

/**
 * 取得情境要沿用的日麻設定，也就是目前這一桌正在用的那一份。
 *
 * 情境的用途是重現這一桌的狀況，不是換一套規則，因此**整份設定原封不動沿用**，不用預設值覆蓋——對局
 * 長度、紅寶牌、供託規則與初始點數都必須維持玩家在房間裡選的那一份。情境需要的張數與節奏本來就全部由
 * 設定推導（牌張工廠、`reservedTileCount`、`dealBatchSizes()`、初始點數），不在此改回預設值。
 *
 * @param currentGame 目前的四人日麻對局。
 * @return 目前桌況所持有的原設定物件。
 * @throws ClassCastException 桌況使用的不是四人日麻設定時拋出。
 */
internal fun scenarioConfig(currentGame: Game): RiichiRuleConfig = baseRiichiConfig(currentGame) as RiichiRuleConfig

/**
 * 這一桌的日麻設定。正在用開發用規則時取出它包著的一般日麻設定，讓情境載入後恢復一般規則。
 *
 * @param currentGame 目前的對局。
 * @return 一般日麻或其他規則的設定。
 */
internal fun baseRiichiConfig(currentGame: Game): MahjongRuleConfig = when (val config = currentGame.tableState.config) {
    is DebugAutoNorthRiichiRuleConfig -> config.base
    is DebugWinnerDealerRiichiRuleConfig -> config.base
    is DebugNotenDeclarationRiichiRuleConfig -> config.base
    else -> config
}

/**
 * 依目前這一桌的日麻設定建立情境使用的規則模組，四人與三人日麻都適用。
 *
 * 設定整份沿用，理由同 [scenarioConfig]。[multiRonPolicy] 不為 null 時只覆寫一炮多響設定。這一桌正在用開發用規則時
 * 沿用它包著的一般日麻設定（見 [baseRiichiConfig]），規則模組則依 [rule] 決定，因此每個情境載入後使用的規則只取決於
 * 情境本身。
 *
 * @param currentGame 提供四人或三人日麻設定的對局。
 * @param multiRonPolicy 要覆寫的一炮多響政策。null 時沿用原值。
 * @param rule 情境使用的規則模組。
 * @return 採用該設定的日麻規則模組。
 * @throws IllegalStateException 對局不屬於支援的日麻規則時拋出。
 * @throws IllegalArgumentException 桌子人數不符合 [rule] 時拋出。
 */
internal fun riichiFamilyScenarioModule(
    currentGame: Game,
    multiRonPolicy: MultiRonPolicy? = null,
    rule: DebugScenarioRule = DebugScenarioRule.STANDARD,
): RiichiFamilyRuleModule<*> = when (val config = baseRiichiConfig(currentGame)) {
    is RiichiRuleConfig -> {
        require(rule != DebugScenarioRule.AUTO_NORTH) { "The auto North pull rule requires a three-player Riichi game" }
        val fourPlayerConfig = multiRonPolicy?.let { config.copy(multiRonPolicy = it) } ?: config
        when (rule) {
            DebugScenarioRule.WINNER_DEALER -> DebugWinnerDealerRiichiRuleModule(
                id = DebugWinnerDealerRiichiRuleModule.ID,
                config = DebugWinnerDealerRiichiRuleConfig(fourPlayerConfig),
            )
            DebugScenarioRule.NOTEN_DECLARATION -> DebugNotenDeclarationRiichiRuleModule(
                id = DebugNotenDeclarationRiichiRuleModule.ID,
                config = DebugNotenDeclarationRiichiRuleConfig(fourPlayerConfig),
            )
            DebugScenarioRule.STANDARD, DebugScenarioRule.AUTO_NORTH -> RiichiRuleModule(id = RiichiRuleModuleIds.RIICHI, config = fourPlayerConfig)
        }
    }
    is ThreePlayerRiichiRuleConfig -> {
        require(rule != DebugScenarioRule.WINNER_DEALER) { "The winner dealer rule requires a four-player Riichi game" }
        require(rule != DebugScenarioRule.NOTEN_DECLARATION) { "The noten declaration rule requires a four-player Riichi game" }
        val threePlayerConfig = multiRonPolicy?.let { config.copy(multiRonPolicy = it) } ?: config
        if (rule == DebugScenarioRule.AUTO_NORTH) {
            DebugAutoNorthRiichiRuleModule(id = DebugAutoNorthRiichiRuleModule.ID, config = DebugAutoNorthRiichiRuleConfig(threePlayerConfig))
        } else {
            ThreePlayerRiichiRuleModule(id = RiichiRuleModuleIds.THREE_PLAYER, config = threePlayerConfig)
        }
    }
    else -> error("Riichi debug scenarios require a Riichi game")
}

/**
 * 從牌庫依指定牌種順序各取出一張實體牌。
 *
 * @param tiles 尚未分配的實體牌。每次找到的牌會立即移除。
 * @param requestedTiles 依取牌順序排列的指定牌種。
 * @return 與指定牌種順序相同的實體牌。
 * @throws IllegalArgumentException 指定牌種不足時拋出。先前已取出的牌不會放回。
 */
internal fun takeTiles(
    tiles: MutableList<IdentifiedTile>,
    requestedTiles: List<Tile>,
): List<IdentifiedTile> = requestedTiles.map { requested ->
    val index = tiles.indexOfFirst { tile -> tile.tile == requested }
    require(index >= 0) { "Debug scenario does not contain requested tile: $requested" }
    tiles.removeAt(index)
}

/**
 * 取出牌種互異的情境填充牌，減少意外形成相同牌種組合的機會。
 *
 * @param tiles 尚未分配的實體牌。選取成功後移除所選項目。
 * @param count 所需張數，須為非負值。
 * @return 依原清單順序選出的不同牌種實體牌。
 * @throws IllegalArgumentException 張數為負值，或不同牌種不足時拋出。
 */
internal fun takeDistinctFillers(tiles: MutableList<IdentifiedTile>, count: Int): List<IdentifiedTile> {
    val selected = tiles.distinctBy { tile -> tile.tile }.take(count)
    require(selected.size == count) { "Not enough distinct filler tiles" }
    selected.forEach(tiles::remove)
    return selected
}

/**
 * 從清單前端取出固定張數並同步移除。
 *
 * @param tiles 尚未分配的實體牌。
 * @param count 要取出的張數，須為非負值。
 * @return 按原順序取出的牌。
 * @throws IllegalArgumentException 張數為負值或牌不足時拋出。先前取出的牌不會放回。
 */
internal fun takeFirst(tiles: MutableList<IdentifiedTile>, count: Int): List<IdentifiedTile> = List(count) {
    require(tiles.isNotEmpty()) { "Debug scenario ran out of tiles" }
    tiles.removeAt(0)
}

/**
 * 將情境指定的活牌與保留牌依序對應到模板的物理格位。
 *
 * @param template 提供兩區順序與各牌物理格位的布局模板。
 * @param liveTiles 情境的活牌順序，張數須與模板相同。
 * @param reservedTiles 情境的保留牌順序，張數須與模板相同。
 * @return 以情境實體牌 UUID 為鍵的物理格位。
 * @throws IllegalArgumentException 任一區的張數與模板不符時拋出。
 * @throws NoSuchElementException 模板缺少所需牌的物理格位時拋出。
 */
internal fun remapStructure(
    template: TileWallLayoutResult,
    liveTiles: List<IdentifiedTile>,
    reservedTiles: List<IdentifiedTile>,
): Map<Uuid, TileWallPosition> = buildMap {
    require(liveTiles.size == template.drawOrder.size) { "Debug live wall size does not match layout" }
    require(reservedTiles.size == template.reservedWallTiles.size) { "Debug reserved wall size does not match layout" }
    liveTiles.zip(template.drawOrder).forEach { (tile, slot) -> put(tile.id, template.structure.getValue(slot.id)) }
    reservedTiles.zip(template.reservedWallTiles).forEach { (tile, slot) ->
        put(tile.id, template.structure.getValue(slot.id))
    }
}

/**
 * 產生不受牌張工廠洗牌結果影響的牌種排序鍵。
 *
 * @return 數牌按花色與數字、字牌按固定順序、擴充牌按完整 ID 排列的字串鍵。
 */
internal fun Tile.stableSortKey(): String = when (this) {
    is Tile.Numeric -> "0:${suit.ordinal}:$value"
    is Tile.Honor -> "1:${HONORS.indexOf(this)}"
    is Tile.Extension -> "2:${typeId.namespace}:${typeId.path}"
}

/** 四人日麻固定玩家數。 */
internal const val PLAYER_COUNT: Int = 4

/** 三人日麻固定玩家數。 */
internal const val THREE_PLAYER_COUNT: Int = 3

/** 未副露時的立牌張數。 */
internal const val INITIAL_HAND_SIZE: Int = 13

/** 宣告立直時支付的點棒分數。 */
internal const val RIICHI_STICK_SCORE: Int = 1000

/** 包牌情境中呼叫者已碰出的兩組三元牌。 */
private val PAO_INVOKING_MELD_TILES: List<Tile> = listOf(Tile.Honor.Green, Tile.Honor.Red)

/** 包牌情境中呼叫者的立牌：碰白即為第 3 組三元牌副露，打出北後聽一、四萬。 */
private val PAO_INVOKING_TILES: List<Tile> = listOf(
    Tile.Honor.White,
    Tile.Honor.White,
    Tile.Numeric(Tile.Suit.Character, 2),
    Tile.Numeric(Tile.Suit.Character, 3),
    Tile.Numeric(Tile.Suit.Dot, 5),
    Tile.Numeric(Tile.Suit.Dot, 5),
    Tile.Honor.North,
)

/**
 * 包牌情境中其他三家的立牌：筒 147、索 258、萬 369 與四張風牌。
 *
 * 各牌種互相隔開，無法聽牌。不含一、四萬與三元牌，每家的北也只有一張，因此無法吃碰呼叫者打出的北與和牌張。
 */
private val PAO_OPPONENT_TILES: List<Tile> = listOf(
    Tile.Numeric(Tile.Suit.Dot, 1),
    Tile.Numeric(Tile.Suit.Dot, 4),
    Tile.Numeric(Tile.Suit.Dot, 7),
    Tile.Numeric(Tile.Suit.Bamboo, 2),
    Tile.Numeric(Tile.Suit.Bamboo, 5),
    Tile.Numeric(Tile.Suit.Bamboo, 8),
    Tile.Numeric(Tile.Suit.Character, 3),
    Tile.Numeric(Tile.Suit.Character, 6),
    Tile.Numeric(Tile.Suit.Character, 9),
    Tile.Honor.East,
    Tile.Honor.South,
    Tile.Honor.West,
    Tile.Honor.North,
)

/** 包牌情境活牌最前端交錯排列的和牌張張數：一萬與四萬各三張。 */
private const val PAO_WINNING_DRAW_COUNT: Int = 6

/** 字牌的穩定排序順序。 */
private val HONORS: List<Tile.Honor> = listOf(
    Tile.Honor.East,
    Tile.Honor.South,
    Tile.Honor.West,
    Tile.Honor.North,
    Tile.Honor.White,
    Tile.Honor.Green,
    Tile.Honor.Red,
)

/**
 * 取得砌牌牆的日麻規則的實體牌牆布局 policy。這些情境驗收牌牆本身，只能在砌牌牆的桌子載入。
 *
 * @return 實體牌牆布局 policy。
 * @throws IllegalArgumentException 桌子的規則不砌牌牆時拋出。
 */
private fun RiichiFamilyRuleModule<*>.wallLayoutPolicy(): PhysicalWallLayoutPolicy = requireNotNull(createPhysicalWallLayoutPolicy()) { "This debug scenario requires a table that builds a wall" }
