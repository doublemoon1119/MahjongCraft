package com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer

import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.base.TileOrder
import com.doublemoon1119.mahjongcraft.logic.component.ComponentPatch
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInAutomaticControlIds
import com.doublemoon1119.mahjongcraft.logic.module.DeclinedWinContext
import com.doublemoon1119.mahjongcraft.logic.module.ExhaustiveDrawSettlementResult
import com.doublemoon1119.mahjongcraft.logic.module.LegalActionAutomaticControlPolicy
import com.doublemoon1119.mahjongcraft.logic.module.MeldCompletedContext
import com.doublemoon1119.mahjongcraft.logic.module.PointPotCollection
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.logic.module.SettlementPaymentReasonIds
import com.doublemoon1119.mahjongcraft.logic.module.WinResolutionResult
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.DealerAndComboForcedRoundEndDeclaration
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndDeclaration
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionPolicy
import com.doublemoon1119.mahjongcraft.logic.table.RevealedHandSettlement
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionContext
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.SupplementalDrawPolicy
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.WallRevealPolicy
import com.doublemoon1119.mahjongcraft.logic.table.layout.policy.PhysicalWallLayoutPolicy
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningProcedure
import com.doublemoon1119.mahjongcraft.logic.tile.TileInterpretationPolicy
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileComponentDescription
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiDiscardReadinessAnalyzer
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiDiscardRestriction
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiFamilyRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiLegalActionValidator
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiMatchProgressionPolicy
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiPositionRules
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiTileOrder
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RIICHI_PULL_NORTH_GAME_ACTION
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RIICHI_STICK_POINTS
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.collectRiichiPot
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.riichiPotPoints
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.riichiTileComponentDescriptions
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiPaymentReasonIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.declaration.RiichiShantenCalculator
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.declaration.riichiDeclaration
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.layout.RiichiPhysicalWallLayoutPolicy
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.opening.RIICHI_WITHOUT_WALL_OPENING_PROCEDURE
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.riichiIppatsuEndPatch
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.riichiPaoLiabilityPatch
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.riichiPermanentFuritenPatch
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.riichiPublicIndicators
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiHandValueCalculator
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiHandValueContextCalculator
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiHandValueResult
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiNagashiManganResolution
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.riichiAbortiveDrawRevealedHands
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.riichiComboBonusPayments
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.riichiExhaustiveDrawSettlement
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.riichiIsBonusTile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.riichiNagashiMangan
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.riichiPaoPlayerId
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.riichiRonResolution
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.riichiSuukanNagare
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.riichiTsumoResolution
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileInterpretationPolicy
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.wall.RiichiSupplementalDrawPolicy
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.wall.RiichiWallRevealPolicy
import kotlin.uuid.Uuid

/**
 * 三人日本麻將規則模組。
 *
 * 與四人日麻共用役種、點數、立直與牌河等元件，差別在牌組（沒有二～八萬）、三面牌牆、不能吃、可以拔北、
 * 自摸損，以及只有九種九牌與四槓散了兩種途中流局。
 */
class ThreePlayerRiichiRuleModule(
    override val id: String,
    override val config: ThreePlayerRiichiRuleConfig,
) : RiichiFamilyRuleModule<ThreePlayerRiichiRuleConfig> {
    /** 與四人日麻相同的本局自動操作控制。 */
    override fun getSupportedAutomaticControlIds(): Set<String> = setOf(
        BuiltInAutomaticControlIds.AUTO_WIN,
        BuiltInAutomaticControlIds.DECLINE_CALLS,
        BuiltInAutomaticControlIds.AUTO_TSUMOGIRI,
    )

    /** 與四人日麻相同的本局自動操作 policy。 */
    override fun createAutomaticControlPolicy(): LegalActionAutomaticControlPolicy = LegalActionAutomaticControlPolicy

    /** 只公開桌上看得到點棒的狀態，見 [riichiPublicIndicators]。 */
    override fun getPublicPlayerIndicators(tableState: TableState, player: MahjongPlayer): List<PublicPlayerIndicator> = riichiPublicIndicators(tableState, player)

    /** 與四人日麻相同的手牌整理排序。 */
    override val tileOrder: TileOrder = RiichiTileOrder

    /** 每圈三局的日麻 progression policy。 */
    override fun createMatchProgressionPolicy(): MatchProgressionPolicy = RiichiMatchProgressionPolicy(config)

    /** 強制結束本局時可以指定下一局的莊家去留與連莊次數。 */
    override fun forcedRoundEndDeclaration(): ForcedRoundEndDeclaration = DealerAndComboForcedRoundEndDeclaration

    /**
     * 莊家和牌、荒牌流局時莊家聽牌，或發生途中流局時，均由莊家連莊。其餘情況過莊。
     *
     * @param context 本局結算後的完整結果情境。
     * @return 三人日本麻將本局後的莊家推進決策。
     */
    override fun resolveRoundTransition(context: RoundTransitionContext): RoundTransitionDirective = when {
        context.classification == RoundCompletionClassification.ABORTIVE_DRAW -> RoundTransitionDirective.RepeatDealer
        context.tableState.dealerPlayerId in context.beneficiaryPlayerIds -> RoundTransitionDirective.RepeatDealer
        else -> RoundTransitionDirective.PassToNextSeat
    }

    /** 建立 108 張的三人麻將牌山。 */
    override fun createWallFactory(playerCount: Int): ThreePlayerRiichiWallFactory = ThreePlayerRiichiWallFactory(config)

    /** 建立在三面牌牆之間數骰子的開門 policy。 */
    override fun createWallOpeningPolicy(): ThreePlayerRiichiWallOpeningPolicy = ThreePlayerRiichiWallOpeningPolicy

    /** 砌牌牆時由莊家擲骰決定開門。不砌牌牆時不擲骰，使用固定開門位置切分摸牌序列與王牌。 */
    override fun createRoundOpeningProcedure(playerCount: Int): RoundOpeningProcedure? = if (config.buildsWall) super.createRoundOpeningProcedure(playerCount) else RIICHI_WITHOUT_WALL_OPENING_PROCEDURE

    /** 建立三面、每面 18 墩的牌牆布局。 */
    override fun createWallLayout(playerCount: Int): ThreePlayerRiichiWallLayout = ThreePlayerRiichiWallLayout(config)

    /** 與四人日麻共用的王牌區布局。嶺上牌為 8 張。不砌牌牆時沒有實體牌牆。 */
    override fun createPhysicalWallLayoutPolicy(): PhysicalWallLayoutPolicy? = if (config.buildsWall) {
        RiichiPhysicalWallLayoutPolicy(
            rinshanTileCount = config.rinshanTileCount,
            sideCount = ThreePlayerRiichiWallLayout.SIDE_COUNT,
            stacksPerSide = ThreePlayerRiichiWallLayout.STACKS_PER_SIDE,
        )
    } else {
        null
    }

    /** 將赤五解讀為普通五的牌面 policy。 */
    override fun createTileInterpretationPolicy(): TileInterpretationPolicy = RiichiTileInterpretationPolicy

    /** 槓與拔北後的嶺上補牌 policy。 */
    override fun createSupplementalDrawPolicy(): SupplementalDrawPolicy = RiichiSupplementalDrawPolicy

    /** 槓寶牌公開時序 policy。拔北不公開槓寶牌。 */
    override fun createWallRevealPolicy(): WallRevealPolicy = RiichiWallRevealPolicy

    /** 與四人日麻相同的牌河。 */
    override fun createDiscardPile(): RiichiDiscardPile = RiichiDiscardPile()

    /** 與四人日麻相同的向聽數計算。 */
    override fun createShantenCalculator(): RiichiShantenCalculator = RiichiShantenCalculator()

    /** 不能吃、可以拔北的合法動作判定。 */
    override fun createLegalActionValidator(): RiichiLegalActionValidator = RiichiLegalActionValidator(
        shantenCalculator = createShantenCalculator(),
        handValueCalculator = createHandValueCalculator(),
        contextCalculator = createHandValueContextCalculator(),
        allowsChi = false,
        allowsPullNorth = true,
    )

    /** 建立手牌分析器。 */
    override fun createDiscardReadinessAnalyzer(): RiichiDiscardReadinessAnalyzer = RiichiDiscardReadinessAnalyzer(
        shantenCalculator = createShantenCalculator(),
        legalActionValidator = createLegalActionValidator(),
    )

    /** 建立與正式結算共用役種、點數與起胡判定的規則查詢。 */
    override fun createPositionRules(): RiichiPositionRules = RiichiPositionRules(
        config = config,
        handValueCalculator = createHandValueCalculator(),
        shantenCalculator = createShantenCalculator(),
    )

    /** 與四人日麻相同的手牌價值計算。拔北寶牌由上下文帶入。 */
    override fun createHandValueCalculator(): RiichiHandValueCalculator = RiichiHandValueCalculator(useLocalYaku = config.useLocalYaku)

    /** 帶入三人麻將牌組與拔北寶牌的手牌價值上下文計算。 */
    override fun createHandValueContextCalculator(): RiichiHandValueContextCalculator = RiichiHandValueContextCalculator(config)

    override fun describeTileComponents(tableState: TableState): List<TileComponentDescription> = riichiTileComponentDescriptions(tableState)

    /** 立直後的下一次捨牌結束一發期限。 */
    override fun onPlayerDiscarded(player: MahjongPlayer): ComponentPatch = player.riichiIppatsuEndPatch()

    /** 任何一次鳴牌都會讓場上所有玩家的一發資格失效。 */
    override fun onMeldCompleted(context: MeldCompletedContext): Map<Uuid, ComponentPatch> = context.playersAfter.associate { it.id to it.riichiIppatsuEndPatch() }

    /** 碰／明槓觸發大三元或大四喜時記錄包牌責任，規則設定不採用包牌時不記錄。三人麻將不能吃。 */
    override fun beforeDiscardClaimed(
        claimingPlayer: MahjongPlayer,
        meldType: MeldType,
        calledTile: IdentifiedTile,
        sourceDirection: RelativeDirection,
    ): ComponentPatch = if (config.paoLiability) claimingPlayer.riichiPaoLiabilityPatch(meldType, calledTile, sourceDirection) else ComponentPatch()

    /** 自摸結算。少一家支付，贏家收到的點數是兩家付款的總和（自摸損）。 */
    override fun declareTsumo(tableState: TableState, player: MahjongPlayer): WinResolutionResult? {
        val winningTile = player.hand.lastDrawn ?: return null
        // 計算時的手牌不含和牌張，和牌張另以 incomingTile 傳入。
        val playerForCalculation = player.copy(hand = player.hand.copy(lastDrawn = null))
        val context = createHandValueContextCalculator().calculate(
            input = RiichiHandValueContextCalculator.Input(
                tableState = tableState,
                player = playerForCalculation,
                incomingTile = winningTile,
                isTsumo = true,
            ),
        )
        return riichiTsumoResolution(tableState, player.id, createHandValueCalculator().calculate(context), isTsumoLoss = true)
    }

    /**
     * 榮和結算。榮和拔出的北時 [discarderId] 是拔北的玩家，不計搶槓。
     */
    override fun declareRon(
        tableState: TableState,
        player: MahjongPlayer,
        winningTile: IdentifiedTile,
        discarderId: Uuid,
        isRobbingKan: Boolean,
    ): WinResolutionResult? {
        val context = createHandValueContextCalculator().calculate(
            input = RiichiHandValueContextCalculator.Input(
                tableState = tableState,
                player = player,
                incomingTile = winningTile,
                isTsumo = false,
                isRobbingKan = isRobbingKan,
            ),
        )
        return riichiRonResolution(tableState, player.id, discarderId, createHandValueCalculator().calculate(context))
    }

    /** 收下供託點數，只將供託組件歸零。 */
    override fun collectStickPot(tableState: TableState): PointPotCollection = collectRiichiPot(tableState)

    /** 放銃、供託與本場用日麻自己的叫法列出。 */
    override val settlementPaymentReasonIds: SettlementPaymentReasonIds = SettlementPaymentReasonIds(
        dealIn = RiichiPaymentReasonIds.DEAL_IN,
        stickPot = RiichiPaymentReasonIds.DEPOSITS,
        comboBonus = RiichiPaymentReasonIds.HONBA,
    )

    /** 每本場 200 點：榮和由放銃者支付，自摸由另外兩家各付 100。 */
    override fun resolveComboBonusPayments(
        tableState: TableState,
        winnerId: Uuid,
        discarderId: Uuid?,
        resolution: WinResolutionResult?,
    ): Map<Uuid, Int> {
        val paoLiability = (resolution?.handValueResult as? RiichiHandValueResult)?.paoLiability
        return riichiComboBonusPayments(
            tableState = tableState,
            winnerId = winnerId,
            discarderId = discarderId,
            paoPlayerId = paoLiability?.let { tableState.riichiPaoPlayerId(winnerId, it) },
        )
    }

    /** 一般流局。不聽罰符總額 2000 點。 */
    override fun declareExhaustiveDraw(tableState: TableState): ExhaustiveDrawSettlementResult = declareExhaustiveDraw(tableState, emptySet())

    override fun declareExhaustiveDraw(
        tableState: TableState,
        notenDeclaredPlayerIds: Set<Uuid>,
    ): ExhaustiveDrawSettlementResult = riichiExhaustiveDrawSettlement(
        tableState = tableState,
        shantenCalculator = createShantenCalculator(),
        notenPenaltyUnit = config.scoreConfig.notenPenaltyUnit,
        notenDeclaredPlayerIds = notenDeclaredPlayerIds,
    )

    /** 流局滿貫。付款方式與自摸相同，少一家支付。 */
    override fun resolveNagashiMangan(tableState: TableState): RiichiNagashiManganResolution? = riichiNagashiMangan(tableState)

    /** 九種九牌需要公開宣告者手牌作為成立證明，其餘途中流局不公開手牌。 */
    override fun resolveAbortiveDrawRevealedHands(
        tableState: TableState,
        declarerId: Uuid?,
        reason: ExhaustiveDrawReason,
    ): List<RevealedHandSettlement> = riichiAbortiveDrawRevealedHands(tableState, declarerId, reason)

    /** 三人對局最多兩家宣告，為雙響流局。 */
    override fun resolveMultiRonAbortiveDraw(declaredPlayerCount: Int): ExhaustiveDrawReason = RiichiExhaustiveDrawReason.forMultiRonAbort(declaredPlayerCount)

    /** 四槓散了。 */
    override fun resolveSuukanNagare(tableState: TableState): ExhaustiveDrawReason? = riichiSuukanNagare(tableState)

    /** 加值牌：帶赤寶牌特徵的牌，或依三人麻將牌組符合任一生效寶牌指示牌下一張的牌。 */
    override fun isBonusTile(face: TileFaceView, wallFaces: List<TileFaceView>): Boolean = riichiIsBonusTile(face, wallFaces, usesThreePlayerTiles = true)

    /** 這位玩家目前是否立直中。 */
    fun isPlayerInRiichi(player: MahjongPlayer): Boolean = player.riichiDeclaration != null

    /** 立直後只能摸切。碰牌後不能食替。 */
    override fun discardableTileIds(tableState: TableState, player: MahjongPlayer): Set<Uuid>? = RiichiDiscardRestriction.discardableTileIds(player = player, inRiichi = isPlayerInRiichi(player))

    /** 場上尚未被收下的立直棒支數。 */
    fun getStickPotCount(tableState: TableState): Int = tableState.riichiPotPoints() / RIICHI_STICK_POINTS

    /** 立直中放過和牌會成為永久振聽。 */
    override fun onPlayerDeclinedWin(context: DeclinedWinContext): ComponentPatch = context.player.riichiPermanentFuritenPatch()

    /** 拔北時移出手牌的北：剛摸到的牌是北時優先拔這張，否則拔手中第一張北。 */
    override fun tileSetAsideBy(player: MahjongPlayer, action: GameAction.Extension): IdentifiedTile? {
        if (action != RIICHI_PULL_NORTH_GAME_ACTION) return null
        val hand = player.hand
        return hand.lastDrawn?.takeIf { it.tile == Tile.Honor.North }
            ?: hand.tiles.firstOrNull { it.tile == Tile.Honor.North }
    }

    /**
     * 拔北：把 [tileSetAsideBy] 選出的北移到拔北區並記錄拔北動作，剛摸到的牌併入手牌，同時讓所有人的一發失效。
     * 是否可以拔北由 [createLegalActionValidator] 判斷，這裡不再檢查。
     */
    override fun applyTileSetAsideAction(
        tableState: TableState,
        actorPlayerId: Uuid,
        action: GameAction.Extension,
    ): TableState? {
        val player = tableState.players.firstOrNull { it.id == actorPlayerId } ?: return null
        val north = tileSetAsideBy(player, action) ?: return null
        val hand = player.hand
        val remaining = (hand.tiles + listOfNotNull(hand.lastDrawn)).filterNot { it.id == north.id }
        val puller = player.copy(
            hand = hand.copy(tiles = remaining, lastDrawn = null),
            tileAreas = player.tileAreas.withArea(RiichiPlayerTileAreaIds.NORTH, player.tileAreas[RiichiPlayerTileAreaIds.NORTH]?.tiles.orEmpty() + north),
        ).recordAction(action)
        val players = tableState.players.map { if (it.id == actorPlayerId) puller else it }.map { player ->
            player.copy(components = player.riichiIppatsuEndPatch().applyTo(player.components, BuiltInComponentOwners.PLAYER))
        }
        return tableState.copy(players = players)
    }
}
