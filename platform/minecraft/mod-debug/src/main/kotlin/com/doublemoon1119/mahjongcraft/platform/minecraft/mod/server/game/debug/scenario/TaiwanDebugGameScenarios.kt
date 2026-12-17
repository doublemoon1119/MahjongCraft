package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.closedKanFaceDownTileIds
import com.doublemoon1119.mahjongcraft.logic.base.closedKanPubliclyRevealedTileIds
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.layout.InitialPhysicalWallLayoutContext
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallLayoutResult
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPhysicalLayout
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallOpening
import com.doublemoon1119.mahjongcraft.logic.table.layout.policy.InitialPhysicalWallLayoutDecision
import com.doublemoon1119.mahjongcraft.logic.table.layout.policy.platform.createInitialLayoutValidated
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenario
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.formalFirstRoundKeepingSeats
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.scenarioDiscardOrder
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.TaiwanRuleModule
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.TaiwanDiscardPile
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.flower.TAIWAN_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile.TaiwanTileTypes
import kotlin.uuid.Uuid

/**
 * 台灣麻將的驗收情境，四人桌適用。
 *
 * - 所有情境都以正式初始化流程發牌，再交換指定牌張的牌面，讓花牌或指定的牌落在需要的位置。
 * - 牌張識別碼、牌牆結構與實體座標都沿用正式初始化的結果。
 * - 座位與莊家沿用這一桌目前的座位與莊家。
 * - 載入後改用台灣麻將。這一桌原本是台灣麻將時沿用它的設定。
 */
internal object TaiwanDebugGameScenarios {
    /** 所有台灣麻將驗收情境。 */
    val all: List<DebugGameScenario> = listOf(
        // 局首逐輪補花與途中連續補花：莊家先摸開門的第一張，再從莊家開始補花。莊家起手兩張花、下家一張、上家一張，
        // 對家沒有花；莊家第一輪補到的第一張又是花，等這一輪結束後的下一輪再補。莊家打出第一張牌後，下家摸到的牌是花，
        // 補到的牌又是花，當場再補一次。第八張花在活牌中段。
        TaiwanOpeningScenario(id = "mahjongcraft:taiwan/debug/flower_replacement") { dealt, _ ->
            val dealer = dealt.dealerIndex
            val supplementalOrder = dealt.reservedWallTiles
            flowerFaces(
                targets = buildList {
                    addAll(dealt.handTilesOf(dealer).take(2))
                    addAll(dealt.handTilesOf(dealer + 1).take(1))
                    addAll(dealt.handTilesOf(dealer + 3).take(1))
                    add(supplementalOrder[0])
                    add(dealt.tileWall.getAllTiles()[DOWNSTREAM_FIRST_DRAW])
                    add(supplementalOrder[FIRST_MID_GAME_SUPPLEMENT])
                    add(dealt.tileWall.getAllTiles()[dealt.tileWall.remainingCount / 2])
                },
            )
        },
        // 七搶一：呼叫者起手七張花，呼叫者的下家起手一張花；下家亮出第八張花時，呼叫者可以選擇胡牌或放棄。
        TaiwanOpeningScenario(id = "mahjongcraft:taiwan/debug/seven_flowers") { dealt, invoker ->
            flowerFaces(dealt.handTilesOf(invoker).take(SEVEN_FLOWERS) + dealt.handTilesOf(invoker + 1).take(1))
        },
        // 八仙過海：呼叫者起手八張花，補完花後可以選擇胡牌或放棄。
        TaiwanOpeningScenario(id = "mahjongcraft:taiwan/debug/eight_flowers") { dealt, invoker ->
            flowerFaces(dealt.handTilesOf(invoker).take(ALL_FLOWERS))
        },
        // 宣告聽牌：呼叫者起手就是一至九萬、一至六筒、九條，單吊九條聽牌。第一次摸牌後打出摸到的牌就能宣告聽牌：
        // 呼叫者是莊家時為天聽，不是莊家時為地聽。八張花都在活牌尾端，開局不補花。
        TaiwanOpeningScenario(id = "mahjongcraft:taiwan/debug/ready_declaration") { dealt, invoker ->
            dealt.handTilesOf(invoker).zip(READY_HAND) { tile, face -> tile.id to face } +
                flowerFaces(dealt.tileWall.getAllTiles().takeLast(ALL_FLOWERS))
        },
        // 莊家補花：呼叫者當莊家，起手一張花，其餘七張花在活牌尾端。莊家摸開門牌後手上十七張，補花補進的牌接在最右邊、
        // 還沒理過；用來確認莊家手牌在補花前後都不碰到左邊的牌牆。
        TaiwanOpeningScenario(id = "mahjongcraft:taiwan/debug/dealer_flower", dealerAfterInvoker = 0) { dealt, invoker ->
            flowerFaces(dealt.handTilesOf(invoker).take(1) + dealt.tileWall.getAllTiles().takeLast(ALL_FLOWERS - 1))
        },
        // 補進的牌還沒理過時理牌：呼叫者不是莊家（下家當莊家），起手八張花。局首補花把八張補牌接在立牌最右邊、還沒理過，
        // 接著等呼叫者選擇八仙過海或放棄；這段等待中呼叫者沒有摸牌，可以理牌。
        TaiwanOpeningScenario(id = "mahjongcraft:taiwan/debug/unsorted_replacements", dealerAfterInvoker = 1) { dealt, invoker ->
            flowerFaces(dealt.handTilesOf(invoker).take(ALL_FLOWERS))
        },
        TaiwanLastTileFlowerScenario,
        TaiwanBeforePaoPonScenario,
        TaiwanCrowdedMeldsScenario,
        TaiwanClosedKanWinScenario,
        TaiwanCrowdedLateRoundScenario,
    )
}

/**
 * 以正式初始化流程發牌、交換牌面後播放完整開局的台灣麻將情境。載入後與正式開局相同，接著處理局首補花。
 *
 * @property id 完整的 namespaced 情境 ID。
 * @property dealerAfterInvoker 莊家在呼叫者之後第幾個座位，0 為呼叫者自己當莊家。為 null 時沿用這一桌目前的莊家。
 * @property faces 依發牌後的桌況與呼叫者座位，列出要放到各牌張的牌面。
 */
private class TaiwanOpeningScenario(
    override val id: String,
    private val dealerAfterInvoker: Int? = null,
    private val faces: (dealt: TableState, invokerIndex: Int) -> List<Pair<Uuid, Tile>>,
) : DebugGameScenario {
    override fun build(context: DebugGameScenarioContext): DebugGameScenarioResult {
        val currentGame = context.currentGame
        val module = taiwanScenarioModule(currentGame)
        val initialization = if (dealerAfterInvoker == null) {
            formalFirstRoundKeepingSeats(context, module)
        } else {
            val players = currentGame.tableState.players
            val dealer = players[(currentGame.tableState.seatOf(context.invokingPlayerId) + dealerAfterInvoker) % players.size]
            formalFirstRoundKeepingSeats(context, module, dealerPlayerId = dealer.id)
        }
        val dealt = initialization.tableState.withFaces(faces(initialization.tableState, initialization.tableState.seatOf(context.invokingPlayerId)))
        val dealOrderHandTileIdsBySeatIndex = dealt.players.withIndex().associate { (seatIndex, player) ->
            seatIndex to player.hand.tiles.map { tile -> tile.id }
        }
        val organized = dealt.copy(players = dealt.players.map { player -> player.copy(hand = player.hand.organize(module.tileOrder)) })
        val postFlipHandTileIdsBySeatIndex = organized.players.withIndex().associate { (seatIndex, player) ->
            seatIndex to player.hand.tiles.map { tile -> tile.id }
        }
        val diceRoll = requireNotNull(organized.openingDiceRolls.singleOrNull()) {
            "Taiwan initialization did not produce exactly one dice roll"
        }.dice
        return DebugGameScenarioResult(
            game = currentGame.withTableState(organized),
            wallStructure = requireNotNull(initialization.wallStructure) { "Taiwan initialization did not produce wall structure" },
            wallLayout = requireNotNull(initialization.initialPhysicalWallLayout) { "Taiwan initialization did not produce physical wall layout" },
            presentation = DebugGameScenarioPresentation.InitialRound(
                diceRoll = diceRoll,
                dealOrderHandTileIdsBySeatIndex = dealOrderHandTileIdsBySeatIndex,
                postFlipHandTileIdsBySeatIndex = postFlipHandTileIdsBySeatIndex,
            ),
        )
    }
}

/**
 * 尾牌補花流局：活牌只剩一張花，其餘活牌當作先前各家打出的牌與已補出的花。
 *
 * 呼叫者剛摸到牌。呼叫者打出一張牌後，下家摸到最後一張活牌是花，已經沒有牌可以補，本局流局。另外七張花已在各家的
 * 花區。
 */
private object TaiwanLastTileFlowerScenario : DebugGameScenario {
    override val id: String = "mahjongcraft:taiwan/debug/last_tile_flower"

    override fun build(context: DebugGameScenarioContext): DebugGameScenarioResult {
        val currentGame = context.currentGame
        val module = taiwanScenarioModule(currentGame)
        val initialization = formalFirstRoundKeepingSeats(context, module)
        val initial = initialization.tableState.withInvokerToAct(context.invokingPlayerId)
        val liveTiles = initial.tileWall.getAllTiles()
        val lastLiveTile = liveTiles.first()
        val revealedFlowers = liveTiles.drop(1).take(ALL_FLOWERS - 1)
        val dealt = initial.withFaces(flowerFaces(listOf(lastLiveTile) + revealedFlowers))
        val faceById = (dealt.tileWall.getAllTiles()).associateBy { it.id }
        val flowersBySeat = revealedFlowers.map { faceById.getValue(it.id) }.withIndex()
            .groupBy({ (index, _) -> (dealt.dealerIndex + index) % dealt.players.size }, { (_, tile) -> tile })
        val discardsBySeat = liveTiles.drop(ALL_FLOWERS).map { faceById.getValue(it.id) }.withIndex()
            .groupBy({ (index, _) -> (dealt.dealerIndex + index) % dealt.players.size }, { (_, tile) -> tile })
        val players = dealt.players.mapIndexed { seatIndex, player ->
            player.withEarlierTurns(discards = discardsBySeat[seatIndex].orEmpty(), flowers = flowersBySeat[seatIndex].orEmpty())
        }
        val remainingWallIds = (listOf(lastLiveTile) + dealt.reservedWallTiles).mapTo(mutableSetOf()) { it.id }
        val initialPhysicalLayout = requireNotNull(initialization.initialPhysicalWallLayout) { "Taiwan initialization did not produce physical wall layout" }
        val state = dealt.copy(
            players = players.map { player -> player.copy(hand = player.hand.organize(module.tileOrder)) },
            discardOrder = scenarioDiscardOrder(players),
            tileWall = TileWall(listOf(faceById.getValue(lastLiveTile.id))),
            physicalWallLayout = TileWallPhysicalLayout(initialPhysicalLayout.placements.filterKeys { it in remainingWallIds }),
        )
        return DebugGameScenarioResult(
            game = currentGame.withTableState(state),
            wallStructure = requireNotNull(initialization.wallStructure) { "Taiwan initialization did not produce wall structure" },
            wallLayout = initialPhysicalLayout,
        )
    }

    /**
     * 補上先前回合打出的牌與已補出的花，以及對應的摸牌、補花與捨牌紀錄。
     *
     * @param discards 先前打出的牌，依打出順序排列。
     * @param flowers 先前補出的花。
     * @return 補上先前回合後的玩家。
     */
    private fun MahjongPlayer.withEarlierTurns(discards: List<IdentifiedTile>, flowers: List<IdentifiedTile>): MahjongPlayer = copy(
        discardPile = discards.fold(TaiwanDiscardPile()) { pile, tile -> pile.discardTile(tile) },
        tileAreas = tileAreas.withArea(TaiwanPlayerTileAreaIds.FLOWERS, flowers),
        actionHistory = flowers.flatMap { listOf(GameAction.Draw, TAIWAN_REVEAL_FLOWER_ACTION) } +
            discards.flatMap { tile -> listOf(GameAction.Draw, GameAction.Discard(tile.id)) },
    )
}

/**
 * 包牌：呼叫者已碰出發、中兩組，上家剛打出白，呼叫者碰白就以第三組三元牌副露湊齊大三元，上家成為包牌者。
 *
 * - 呼叫者的立牌為白白、二三萬、五五筒、六七八條與一張北。碰白後打出北即聽一、四萬。
 * - 活牌最前端交錯排著四萬與一萬。其他三家摸到後打出即可胡牌：上家打出為包牌者本人放槍，其他兩家打出為平分。
 *   輪到呼叫者時第一張即可自摸（包牌自摸）。
 * - 其他三家的立牌固定為 [PAO_OPPONENT_HAND]：沒有對子，不含三元牌、北與一、四萬，無法聽牌，也無法碰呼叫者打出的牌。
 * - 八張花都在活牌尾端。
 * - 載入後開啟包牌選項。這一桌原本是台灣麻將時沿用其餘設定。
 */
private object TaiwanBeforePaoPonScenario : DebugGameScenario {
    override val id: String = "mahjongcraft:taiwan/debug/before_pao_pon"

    override fun build(context: DebugGameScenarioContext): DebugGameScenarioResult {
        val baseModule = taiwanScenarioModule(context.currentGame)
        val module = TaiwanRuleModule(TaiwanRuleModuleIds.TAIWAN, baseModule.config.copy(paoLiability = true))
        val initialization = formalFirstRoundKeepingSeats(context, module)
        val initial = initialization.tableState
        val invokerIndex = initial.seatOf(context.invokingPlayerId)
        val discarderIndex = (invokerIndex + PLAYER_COUNT - 1) % PLAYER_COUNT
        val liveTiles = initial.tileWall.getAllTiles()
        val handFaces = initial.players.indices.flatMap { seatIndex ->
            val faces = if (seatIndex == invokerIndex) PAO_INVOKER_HAND else PAO_OPPONENT_HAND
            initial.handTilesOf(seatIndex).zip(faces) { tile, face -> tile.id to face }
        }
        val calledFace = liveTiles.first().id to Tile.Honor.White
        val winningFaces = liveTiles.drop(1).take(PAO_WINNING_DRAWS).mapIndexed { index, tile -> tile.id to PAO_WAITS[index % PAO_WAITS.size] }
        val dealt = initial.withFaces(
            assignments = buildList {
                addAll(handFaces)
                add(calledFace)
                addAll(winningFaces)
                addAll(flowerFaces(liveTiles.takeLast(ALL_FLOWERS)))
            },
        )

        val draw = dealt.tileWall.draw()
        val calledTile = requireNotNull(draw.tile) { "The live wall is empty" }
        val players = dealt.players.mapIndexed { seatIndex, player ->
            when (seatIndex) {
                invokerIndex -> player.withPaoInvokerHand(dealt.handTilesOf(seatIndex), module)
                discarderIndex -> player.copy(
                    hand = player.hand.organize(module.tileOrder),
                    discardPile = TaiwanDiscardPile().discardTile(calledTile),
                    actionHistory = listOf(GameAction.Draw, GameAction.Discard(calledTile.id)),
                )
                else -> player.copy(hand = player.hand.organize(module.tileOrder))
            }
        }
        val remainingWallIds = (draw.wall.getAllTiles() + dealt.reservedWallTiles).mapTo(mutableSetOf()) { it.id }
        val state = dealt.copy(
            players = players,
            tileWall = draw.wall,
            physicalWallLayout = dealt.physicalWallLayout?.retainOnly(remainingWallIds),
            currentPlayerIndex = discarderIndex,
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
        )
        return DebugGameScenarioResult(
            game = context.currentGame.withTableState(state),
            wallStructure = requireNotNull(initialization.wallStructure) { "Taiwan initialization did not produce wall structure" },
            wallLayout = requireNotNull(initialization.initialPhysicalWallLayout) { "Taiwan initialization did not produce physical wall layout" },
        )
    }

    /**
     * 把呼叫者的牌排成發、中兩組碰與其餘立牌。
     *
     * @param tiles 已換好牌面的十六張牌，前六張是兩組碰。
     * @param module 用來整理立牌順序的規則模組。
     * @return 排好手牌的呼叫者。
     */
    private fun MahjongPlayer.withPaoInvokerHand(tiles: List<IdentifiedTile>, module: TaiwanRuleModule): MahjongPlayer = copy(
        hand = Hand(
            tiles = tiles.drop(PAO_INVOKER_MELD_TILES),
            melds = tiles.take(PAO_INVOKER_MELD_TILES).chunked(PON_SIZE).map { pon ->
                Meld(
                    type = MeldType.Pon,
                    tiles = pon,
                    sourceTile = pon.last(),
                    sourceDirection = RelativeDirection.Across,
                    publiclyRevealedTileIds = pon.mapTo(mutableSetOf()) { it.id },
                    faceDownTileIds = emptySet(),
                )
            },
        ).organize(module.tileOrder),
    )
}

/**
 * 副露與花牌多到副露那一列放不下：呼叫者已有三組明槓、一組碰與八張花，副露列放不下的部分移到手牌那一列的右手邊。
 *
 * - 呼叫者的明槓依序是一萬、四筒、二條，被鳴的牌分別來自上家、對家、下家。碰的是紅中。
 * - 立牌是兩張白、四條與六條。上家剛打出第三張白，呼叫者可以碰白成為第五組副露。
 * - 全桌只有三個槓，不會觸發四槓流局。碰不需要從牌尾補牌。
 * - 其他三家的立牌固定為 [PAO_OPPONENT_HAND]，不會碰或胡。
 */
private object TaiwanCrowdedMeldsScenario : DebugGameScenario {
    override val id: String = "mahjongcraft:taiwan/debug/crowded_melds"

    override fun build(context: DebugGameScenarioContext): DebugGameScenarioResult {
        val module = taiwanScenarioModule(context.currentGame)
        val initialization = formalFirstRoundKeepingSeats(context, module)
        val initial = initialization.tableState
        val invokerIndex = initial.seatOf(context.invokingPlayerId)
        val discarderIndex = (invokerIndex + PLAYER_COUNT - 1) % PLAYER_COUNT
        val invokerTiles = initial.handTilesOf(invokerIndex)
        val liveTiles = initial.tileWall.getAllTiles()
        // 呼叫者需要的副露與立牌比起手多時，從活牌最前端補足；莊家起手多一張，從活牌取的牌少一張。
        val ownFaces = CROWDED_MELD_FACES + CROWDED_HAND
        val fromLive = ownFaces.size - invokerTiles.size
        val ownTiles = invokerTiles + liveTiles.take(fromLive)
        val calledTile = liveTiles[fromLive]
        val flowerTiles = liveTiles.drop(fromLive + 1).take(ALL_FLOWERS)
        val opponentFaces = initial.players.indices.filter { it != invokerIndex }.flatMap { seatIndex ->
            initial.handTilesOf(seatIndex).zip(PAO_OPPONENT_HAND) { tile, face -> tile.id to face }
        }
        val dealt = initial.withFaces(
            assignments = buildList {
                addAll(ownTiles.zip(ownFaces) { tile, face -> tile.id to face })
                add(calledTile.id to Tile.Honor.White)
                addAll(flowerFaces(flowerTiles))
                addAll(opponentFaces)
            },
        )
        val faceById = (dealt.players.flatMap { player -> player.hand.tiles + listOfNotNull(player.hand.lastDrawn) } + dealt.tileWall.getAllTiles())
            .associateBy { it.id }
        val own = ownTiles.map { faceById.getValue(it.id) }
        val meldTiles = own.take(CROWDED_MELD_FACES.size)
        val kongs = meldTiles.take(CROWDED_KONG_COUNT * KONG_SIZE).chunked(KONG_SIZE).zip(CROWDED_KONG_SOURCES) { kong, direction ->
            claimedMeld(MeldType.OpenKan, kong, direction)
        }
        val pon = claimedMeld(MeldType.Pon, meldTiles.drop(CROWDED_KONG_COUNT * KONG_SIZE), RelativeDirection.Across)
        val called = faceById.getValue(calledTile.id)
        val flowers = flowerTiles.map { faceById.getValue(it.id) }
        val removedIds = buildList {
            addAll(own)
            add(called)
            addAll(flowers)
        }.mapTo(mutableSetOf()) { it.id }
        val wall = TileWall(dealt.tileWall.getAllTiles().filterNot { it.id in removedIds })
        val players = dealt.players.mapIndexed { seatIndex, player ->
            when (seatIndex) {
                invokerIndex -> player.copy(
                    hand = Hand(tiles = own.drop(CROWDED_MELD_FACES.size), melds = kongs + pon).organize(module.tileOrder),
                    tileAreas = player.tileAreas.withArea(TaiwanPlayerTileAreaIds.FLOWERS, flowers),
                )
                discarderIndex -> player.copy(
                    hand = player.hand.organize(module.tileOrder),
                    discardPile = TaiwanDiscardPile().discardTile(called),
                    actionHistory = listOf(GameAction.Draw, GameAction.Discard(called.id)),
                )
                else -> player.copy(hand = player.hand.organize(module.tileOrder))
            }
        }
        val remainingWallIds = (wall.getAllTiles() + dealt.reservedWallTiles).mapTo(mutableSetOf()) { it.id }
        val state = dealt.copy(
            players = players,
            tileWall = wall,
            physicalWallLayout = dealt.physicalWallLayout?.retainOnly(remainingWallIds),
            currentPlayerIndex = discarderIndex,
            discardOrder = scenarioDiscardOrder(players, last = called.id),
            turnPhase = TurnPhase.AwaitingDiscardReaction(
                reaction = PendingReaction(
                    discarderId = players[discarderIndex].id,
                    tileId = called.id,
                    eligiblePlayerIds = setOf(context.invokingPlayerId),
                    ronPlayerIds = emptySet(),
                    id = Uuid.random(),
                ),
            ),
        )
        return DebugGameScenarioResult(
            game = context.currentGame.withTableState(state),
            wallStructure = requireNotNull(initialization.wallStructure) { "Taiwan initialization did not produce wall structure" },
            wallLayout = requireNotNull(initialization.initialPhysicalWallLayout) { "Taiwan initialization did not produce physical wall layout" },
        )
    }
}

/**
 * 和牌時翻開暗槓：呼叫者當莊家，有一組一萬的暗槓，剛摸到南就能自摸。對家也有一組白的暗槓。
 *
 * - 呼叫者的立牌為二三四萬、五六七筒、七八九條、北北北與南，摸到的牌是另一張南。
 * - 對家的立牌是 [PAO_OPPONENT_HAND] 的前十三張，另外兩家是 [PAO_OPPONENT_HAND]：都沒有聽牌。
 * - 台灣麻將不公開暗槓，兩組暗槓都整組朝下。呼叫者自摸攤牌時只有呼叫者的暗槓翻開。
 * - 八張花都在活牌尾端。
 */
private object TaiwanClosedKanWinScenario : DebugGameScenario {
    override val id: String = "mahjongcraft:taiwan/debug/closed_kan_win"

    override fun build(context: DebugGameScenarioContext): DebugGameScenarioResult {
        val module = taiwanScenarioModule(context.currentGame)
        val initialization = formalFirstRoundKeepingSeats(context, module, dealerPlayerId = context.invokingPlayerId)
        val initial = initialization.tableState
        val invokerIndex = initial.seatOf(context.invokingPlayerId)
        val kanOwnerIndex = (invokerIndex + 2) % PLAYER_COUNT
        val liveTiles = initial.tileWall.getAllTiles()
        // 兩家有暗槓的人比起手多拿牌：呼叫者多兩張（暗槓的第四張與摸到的牌），對家多一張（暗槓的第四張）。
        val invokerTiles = initial.handTilesOf(invokerIndex) + liveTiles.take(2)
        val kanOwnerTiles = initial.handTilesOf(kanOwnerIndex) + liveTiles[2]
        val otherFaces = initial.players.indices.filter { it != invokerIndex && it != kanOwnerIndex }.flatMap { seatIndex ->
            initial.handTilesOf(seatIndex).zip(PAO_OPPONENT_HAND) { tile, face -> tile.id to face }
        }
        val dealt = initial.withFaces(
            assignments = buildList {
                addAll(invokerTiles.zip(CLOSED_KAN_WIN_INVOKER) { tile, face -> tile.id to face })
                addAll(kanOwnerTiles.zip(List(KONG_SIZE) { Tile.Honor.White } + PAO_OPPONENT_HAND.take(CLOSED_KAN_STANDING)) { tile, face -> tile.id to face })
                addAll(otherFaces)
                addAll(flowerFaces(liveTiles.takeLast(ALL_FLOWERS)))
            },
        )
        val faceById = (dealt.players.flatMap { player -> player.hand.tiles + listOfNotNull(player.hand.lastDrawn) } + dealt.tileWall.getAllTiles())
            .associateBy { it.id }
        val invokerOwn = invokerTiles.map { faceById.getValue(it.id) }
        val kanOwnerOwn = kanOwnerTiles.map { faceById.getValue(it.id) }
        val wall = TileWall(dealt.tileWall.getAllTiles().drop(CLOSED_KAN_EXTRA_TILES))
        val players = dealt.players.mapIndexed { seatIndex, player ->
            when (seatIndex) {
                invokerIndex -> player.copy(
                    hand = Hand(tiles = invokerOwn.drop(KONG_SIZE).dropLast(1), melds = listOf(closedKan(invokerOwn.take(KONG_SIZE))))
                        .organize(module.tileOrder)
                        .copy(lastDrawn = invokerOwn.last()),
                )
                kanOwnerIndex -> player.copy(
                    hand = Hand(tiles = kanOwnerOwn.drop(KONG_SIZE), melds = listOf(closedKan(kanOwnerOwn.take(KONG_SIZE)))).organize(module.tileOrder),
                )
                else -> player.copy(hand = player.hand.organize(module.tileOrder))
            }
        }
        val remainingWallIds = (wall.getAllTiles() + dealt.reservedWallTiles).mapTo(mutableSetOf()) { it.id }
        val state = dealt.copy(
            players = players,
            tileWall = wall,
            physicalWallLayout = dealt.physicalWallLayout?.retainOnly(remainingWallIds),
            currentPlayerIndex = invokerIndex,
            turnPhase = TurnPhase.AwaitingAction,
        )
        return DebugGameScenarioResult(
            game = context.currentGame.withTableState(state),
            wallStructure = requireNotNull(initialization.wallStructure) { "Taiwan initialization did not produce wall structure" },
            wallLayout = requireNotNull(initialization.initialPhysicalWallLayout) { "Taiwan initialization did not produce physical wall layout" },
        )
    }

    /**
     * 建立一組不公開的暗槓，擺法與正式宣告相同。
     *
     * @param tiles 暗槓的四張牌。
     * @return 暗槓。
     */
    private fun closedKan(tiles: List<IdentifiedTile>): Meld {
        val ordered = tiles.sortedBy { it.id.toString() }
        return Meld(
            type = MeldType.ClosedKan,
            tiles = ordered,
            sourceTile = null,
            sourceDirection = RelativeDirection.Self,
            publiclyRevealedTileIds = closedKanPubliclyRevealedTileIds(ordered, revealsClosedKanTiles = false),
            faceDownTileIds = closedKanFaceDownTileIds(ordered),
        )
    }
}

/**
 * 最擠的局末：呼叫者當莊家，四家都有五組明槓，八張花都在呼叫者的花牌區。活牌已經摸完，其餘的牌已輪流打進四家的牌河，
 * 牌牆只剩保留區。
 *
 * - 每家的立牌只剩一張，呼叫者另外剛摸到一張牌，輪到呼叫者打牌。
 * - 二十組明槓依座位順序用 [CROWDED_LATE_KONG_FACES]，被鳴的牌都來自上家。
 * - 開門位置固定為 [CROWDED_LATE_OPENING]，保留區每次都在同一個地方。
 * - 只用來看擺放：槓與補花的補牌沒有記在牌牆的補牌進度上。
 */
private object TaiwanCrowdedLateRoundScenario : DebugGameScenario {
    override val id: String = "mahjongcraft:taiwan/debug/crowded_late_round"

    override fun build(context: DebugGameScenarioContext): DebugGameScenarioResult {
        val module = taiwanScenarioModule(context.currentGame)
        val initial = formalFirstRoundKeepingSeats(context, module, dealerPlayerId = context.invokingPlayerId).tableState
        val invokerIndex = initial.seatOf(context.invokingPlayerId)
        val inventory = (initial.players.indices.flatMap { initial.handTilesOf(it) } + initial.tileWall.getAllTiles() + initial.reservedWallTiles)
            .sortedBy { it.tile.stableSortKey() }
        val available = inventory.toMutableList()
        val kongs = initial.players.indices.associateWith { seatIndex ->
            CROWDED_LATE_KONG_FACES.drop(seatIndex * CROWDED_LATE_KONGS_PER_SEAT).take(CROWDED_LATE_KONGS_PER_SEAT).map { face ->
                claimedMeld(MeldType.OpenKan, takeTiles(available, List(KONG_SIZE) { face }), RelativeDirection.Left)
            }
        }
        val flowers = takeTiles(available, TaiwanTileTypes.ALL.map(Tile::Extension))
        val standing = initial.players.indices.associateWith { takeDistinctFillers(available, 1) }
        val drawn = takeDistinctFillers(available, 1).single()
        val reserved = available.takeLast(module.config.reservedTileCount)
        val discards = available.dropLast(reserved.size)
        val players = initial.players.mapIndexed { seatIndex, player ->
            val ownDiscards = discards.filterIndexed { index, _ -> index % PLAYER_COUNT == (seatIndex - invokerIndex + PLAYER_COUNT) % PLAYER_COUNT }
            player.copy(
                hand = Hand(tiles = standing.getValue(seatIndex), melds = kongs.getValue(seatIndex), lastDrawn = drawn.takeIf { seatIndex == invokerIndex }),
                tileAreas = if (seatIndex == invokerIndex) player.tileAreas.withArea(TaiwanPlayerTileAreaIds.FLOWERS, flowers) else player.tileAreas,
                discardPile = ownDiscards.fold(TaiwanDiscardPile()) { pile, tile -> pile.discardTile(tile) },
                actionHistory = ownDiscards.flatMap { tile -> listOf(GameAction.Draw, GameAction.Discard(tile.id)) },
            )
        }
        // 開局時的活牌就是現在玩家手上、牌河與花牌區的牌，依序對應到牌牆的格位。
        val consumed = players.flatMap { player -> player.hand.allTiles + player.discardPile.entries.map { it.tile } + player.setAsideTiles }
        val template = module.createWallLayout(PLAYER_COUNT).resolve(inventory, CROWDED_LATE_OPENING)
        val structure = remapStructure(template, consumed, reserved)
        val reservedIds = reserved.mapTo(mutableSetOf()) { it.id }
        val policy = module.createPhysicalWallLayoutPolicy()
        val decision = policy.createInitialLayoutValidated(
            context = InitialPhysicalWallLayoutContext(TileWallLayoutResult(consumed, reserved, structure), CROWDED_LATE_OPENING, reservedIds),
        )
        val layout = when (decision) {
            is InitialPhysicalWallLayoutDecision.Completed -> decision.layout
            is InitialPhysicalWallLayoutDecision.Rejected -> error(decision.reasonId)
        }
        val state = initial.copy(
            players = players,
            tileWall = TileWall(emptyList()),
            reservedWallTiles = reserved,
            wallOpening = CROWDED_LATE_OPENING,
            openingDiceRolls = emptyList(),
            physicalWallLayout = TileWallPhysicalLayout(placements = layout.placements.filterKeys { it in reservedIds }),
            currentPlayerIndex = invokerIndex,
            discardOrder = scenarioDiscardOrder(players),
            turnPhase = TurnPhase.AwaitingAction,
        )
        return DebugGameScenarioResult(game = context.currentGame.withTableState(state), wallStructure = structure, wallLayout = layout)
    }
}

/**
 * 建立一組鳴他家的牌而成立的副露，最後一張是被鳴的牌。
 *
 * @param type 副露種類。
 * @param tiles 副露的牌。
 * @param direction 被鳴的牌的來源。
 * @return 副露。
 */
private fun claimedMeld(type: MeldType, tiles: List<IdentifiedTile>, direction: RelativeDirection): Meld = Meld(
    type = type,
    tiles = tiles,
    sourceTile = tiles.last(),
    sourceDirection = direction,
    publiclyRevealedTileIds = tiles.mapTo(mutableSetOf()) { it.id },
    faceDownTileIds = emptySet(),
)

/**
 * 讓 [invokerId] 從活牌最前端摸一張牌，成為輪到行動的玩家，階段為等行動。
 *
 * @param invokerId 呼叫者。
 * @return 輪到呼叫者行動的桌況。
 */
private fun TableState.withInvokerToAct(invokerId: Uuid): TableState {
    val invokerIndex = seatOf(invokerId)
    val draw = tileWall.draw()
    val drawn = requireNotNull(draw.tile) { "The live wall is empty" }
    return copy(
        players = players.mapIndexed { index, player ->
            if (index == invokerIndex) player.copy(hand = player.hand.copy(lastDrawn = drawn)) else player
        },
        tileWall = draw.wall,
        physicalWallLayout = physicalWallLayout?.retainOnly((draw.wall.getAllTiles() + reservedWallTiles).mapTo(mutableSetOf()) { it.id }),
        currentPlayerIndex = invokerIndex,
        turnPhase = TurnPhase.AwaitingAction,
    )
}

/**
 * 取得玩家的座位索引。
 *
 * @param playerId 玩家識別碼。
 * @return 座位索引。
 * @throws IllegalArgumentException 玩家不在桌上時拋出。
 */
private fun TableState.seatOf(playerId: Uuid): Int = players.indexOfFirst { it.id == playerId }.also { index ->
    require(index >= 0) { "Invoking player does not belong to the game" }
}

/**
 * 情境載入後使用的台灣麻將規則。這一桌原本是台灣麻將時沿用它的設定。
 *
 * @param currentGame 目前同桌的權威遊戲。
 * @return 台灣麻將規則模組。
 */
private fun taiwanScenarioModule(currentGame: Game): TaiwanRuleModule {
    require(currentGame.tableState.players.size == PLAYER_COUNT) { "Taiwan debug scenarios require four players" }
    val config = currentGame.tableState.config as? TaiwanRuleConfig ?: TaiwanRuleConfig()
    require(config.useFlowerTiles) { "Taiwan debug scenarios require flower tiles" }
    return TaiwanRuleModule(TaiwanRuleModuleIds.TAIWAN, config)
}

/**
 * 依序把八張花的牌面放到 [targets]。
 *
 * @param targets 要放花牌的牌張，不可超過八張。
 * @return 牌張與花牌牌面的對應。
 */
private fun flowerFaces(targets: List<IdentifiedTile>): List<Pair<Uuid, Tile>> {
    require(targets.size <= ALL_FLOWERS) { "There are only eight flowers" }
    return targets.zip(TaiwanTileTypes.ALL.map(Tile::Extension)) { tile, face -> tile.id to face }
}

/**
 * 取得座位的全部手牌，包含摸牌位。座位索引超過人數時繞回。
 *
 * @param seatIndex 座位索引。
 * @return 該座位的手牌。
 */
private fun TableState.handTilesOf(seatIndex: Int): List<IdentifiedTile> {
    val hand = players[seatIndex % players.size].hand
    return hand.tiles + listOfNotNull(hand.lastDrawn)
}

/**
 * 把指定牌面放到指定牌張，與目前持有那個牌面、尚未指定的牌張交換牌面。牌張識別碼與位置不變。
 *
 * @param assignments 牌張與要放上的牌面，依序處理。
 * @return 交換牌面後的桌況。
 * @throws IllegalArgumentException 同一張牌指定兩次，或找不到可交換的牌面時拋出。
 */
private fun TableState.withFaces(assignments: List<Pair<Uuid, Tile>>): TableState {
    require(assignments.map { it.first }.distinct().size == assignments.size) { "Each tile may receive one face" }
    val allTiles = buildList {
        players.forEach { player ->
            addAll(player.hand.tiles)
            player.hand.lastDrawn?.let(::add)
        }
        addAll(tileWall.getAllTiles())
        addAll(reservedWallTiles)
    }
    val faces = allTiles.associateTo(mutableMapOf()) { it.id to it.tile }
    val assigned = mutableSetOf<Uuid>()
    assignments.forEach { (targetId, face) ->
        val current = faces.getValue(targetId)
        if (current != face) {
            val partnerId = requireNotNull(allTiles.firstOrNull { it.id !in assigned && it.id != targetId && faces.getValue(it.id) == face }?.id) {
                "No tile left with face $face"
            }
            faces[partnerId] = current
            faces[targetId] = face
        }
        assigned += targetId
    }

    fun IdentifiedTile.withFace(): IdentifiedTile = copy(tile = faces.getValue(id))
    return copy(
        players = players.map { player ->
            player.copy(hand = player.hand.copy(tiles = player.hand.tiles.map { it.withFace() }, lastDrawn = player.hand.lastDrawn?.withFace()))
        },
        tileWall = TileWall(tileWall.getAllTiles().map { it.withFace() }),
        reservedWallTiles = reservedWallTiles.map { it.withFace() },
    )
}

/**
 * 換成 [tableState]，保留其餘對局資料。
 *
 * @param tableState 情境的桌況。
 * @return 新的遊戲。
 */
private fun Game.withTableState(tableState: TableState): Game = Game(
    tableState = tableState,
    flowConfig = flowConfig,
    matchId = matchId,
    aiPlayerStrategyKeys = aiPlayerStrategyKeys,
    hostId = hostId,
    roomPlayerIds = roomPlayerIds,
    roomAdmission = roomAdmission,
)

/** 包牌情境呼叫者的十六張牌：前六張是發、中兩組碰，其餘為立牌，碰白並打出北後聽一、四萬。 */
private val PAO_INVOKER_HAND: List<Tile> = buildList {
    addAll(List(PON_SIZE) { Tile.Honor.Green })
    addAll(List(PON_SIZE) { Tile.Honor.Red })
    add(Tile.Honor.White)
    add(Tile.Honor.White)
    add(Tile.Numeric(Tile.Suit.Character, 2))
    add(Tile.Numeric(Tile.Suit.Character, 3))
    add(Tile.Numeric(Tile.Suit.Dot, 5))
    add(Tile.Numeric(Tile.Suit.Dot, 5))
    add(Tile.Numeric(Tile.Suit.Bamboo, 6))
    add(Tile.Numeric(Tile.Suit.Bamboo, 7))
    add(Tile.Numeric(Tile.Suit.Bamboo, 8))
    add(Tile.Honor.North)
}

/** 包牌情境其他三家的十六張牌：沒有對子，不含三元牌、北與一、四萬。 */
private val PAO_OPPONENT_HAND: List<Tile> = listOf(
    Tile.Numeric(Tile.Suit.Character, 5),
    Tile.Numeric(Tile.Suit.Character, 6),
    Tile.Numeric(Tile.Suit.Character, 7),
    Tile.Numeric(Tile.Suit.Character, 9),
    Tile.Numeric(Tile.Suit.Dot, 1),
    Tile.Numeric(Tile.Suit.Dot, 3),
    Tile.Numeric(Tile.Suit.Dot, 7),
    Tile.Numeric(Tile.Suit.Dot, 8),
    Tile.Numeric(Tile.Suit.Dot, 9),
    Tile.Numeric(Tile.Suit.Bamboo, 1),
    Tile.Numeric(Tile.Suit.Bamboo, 3),
    Tile.Numeric(Tile.Suit.Bamboo, 5),
    Tile.Numeric(Tile.Suit.Bamboo, 9),
    Tile.Honor.East,
    Tile.Honor.South,
    Tile.Honor.West,
)

/** 副露擁擠情境的明槓組數。全桌合計四個槓會流局。 */
private const val CROWDED_KONG_COUNT: Int = 3

/** 副露擁擠情境呼叫者副露的牌面：一萬、四筒、二條各一組明槓，再一組碰紅中。都不在 [PAO_OPPONENT_HAND] 中。 */
private val CROWDED_MELD_FACES: List<Tile> = listOf(
    Tile.Numeric(Tile.Suit.Character, 1),
    Tile.Numeric(Tile.Suit.Dot, 4),
    Tile.Numeric(Tile.Suit.Bamboo, 2),
).flatMap { face -> List(KONG_SIZE) { face } } + List(PON_SIZE) { Tile.Honor.Red }

/** 副露擁擠情境三組明槓被鳴的牌的來源。 */
private val CROWDED_KONG_SOURCES: List<RelativeDirection> = listOf(
    RelativeDirection.Left,
    RelativeDirection.Across,
    RelativeDirection.Right,
)

/** 副露擁擠情境呼叫者的立牌：兩張白、四條與六條，可以碰上家打出的白。 */
private val CROWDED_HAND: List<Tile> = listOf(
    Tile.Honor.White,
    Tile.Honor.White,
    Tile.Numeric(Tile.Suit.Bamboo, 4),
    Tile.Numeric(Tile.Suit.Bamboo, 6),
)

/** 和牌時翻開暗槓情境呼叫者的十八張牌：一萬的暗槓、十三張立牌，最後一張是摸到的南。 */
private val CLOSED_KAN_WIN_INVOKER: List<Tile> = buildList {
    addAll(List(KONG_SIZE) { Tile.Numeric(Tile.Suit.Character, 1) })
    (2..4).mapTo(this) { Tile.Numeric(Tile.Suit.Character, it) }
    (5..7).mapTo(this) { Tile.Numeric(Tile.Suit.Dot, it) }
    (7..9).mapTo(this) { Tile.Numeric(Tile.Suit.Bamboo, it) }
    addAll(List(PON_SIZE) { Tile.Honor.North })
    add(Tile.Honor.South)
    add(Tile.Honor.South)
}

/** 有一組暗槓、還沒輪到的人的立牌張數。 */
private const val CLOSED_KAN_STANDING: Int = 13

/** 和牌時翻開暗槓情境從活牌最前端拿走的張數：呼叫者兩張、對家一張。 */
private const val CLOSED_KAN_EXTRA_TILES: Int = 3

/** 一組槓的張數。 */
private const val KONG_SIZE: Int = 4

/** 最擠的局末每家的明槓組數。 */
private const val CROWDED_LATE_KONGS_PER_SEAT: Int = 5

/** 最擠的局末的開門位置：在莊家那一面、從右邊數來第一墩，與桌面擺放檢查相同。 */
private val CROWDED_LATE_OPENING: WallOpening = WallOpening(wallSideOffsetFromDealer = 0, stacksFromRight = 1)

/** 最擠的局末二十組明槓的牌：一至九萬、一至九筒、一二條。 */
private val CROWDED_LATE_KONG_FACES: List<Tile> = buildList {
    (1..9).mapTo(this) { Tile.Numeric(Tile.Suit.Character, it) }
    (1..9).mapTo(this) { Tile.Numeric(Tile.Suit.Dot, it) }
    (1..2).mapTo(this) { Tile.Numeric(Tile.Suit.Bamboo, it) }
}

/** 包牌情境呼叫者聽的牌，依序交錯排在活牌最前端。 */
private val PAO_WAITS: List<Tile> = listOf(Tile.Numeric(Tile.Suit.Character, 4), Tile.Numeric(Tile.Suit.Character, 1))

/** 包牌情境活牌最前端排放聽牌的張數。 */
private const val PAO_WINNING_DRAWS: Int = 6

/** 包牌情境呼叫者兩組碰的張數。 */
private const val PAO_INVOKER_MELD_TILES: Int = 6

/** 一組碰的張數。 */
private const val PON_SIZE: Int = 3

/** 一至九萬、一至六筒、九條：單吊九條的十六張聽牌。 */
private val READY_HAND: List<Tile> = buildList {
    (1..9).mapTo(this) { Tile.Numeric(Tile.Suit.Character, it) }
    (1..6).mapTo(this) { Tile.Numeric(Tile.Suit.Dot, it) }
    add(Tile.Numeric(Tile.Suit.Bamboo, 9))
}

/** 花牌總數。 */
private const val ALL_FLOWERS: Int = 8

/** 七搶一需要的花牌張數。 */
private const val SEVEN_FLOWERS: Int = 7

/** 下家第一次摸牌摸到的是第幾張活牌：莊家先摸走開門的第一張。 */
private const val DOWNSTREAM_FIRST_DRAW: Int = 1

/** 途中第一次補花時，保留區最前端是開局後的第幾張補牌：莊家兩輪共補三張、下家與上家各一張之後。 */
private const val FIRST_MID_GAME_SUPPLEMENT: Int = 5
