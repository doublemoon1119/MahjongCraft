package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.TileOrder
import com.doublemoon1119.mahjongcraft.logic.component.ComponentPatch
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.module.ActionScoringPolicy
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInAutomaticControlIds
import com.doublemoon1119.mahjongcraft.logic.module.DeclinedWinContext
import com.doublemoon1119.mahjongcraft.logic.module.ExhaustiveDrawSettlementResult
import com.doublemoon1119.mahjongcraft.logic.module.LegalActionAutomaticControlPolicy
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.PointPotCollection
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicatorValue
import com.doublemoon1119.mahjongcraft.logic.module.WinExtraPayment
import com.doublemoon1119.mahjongcraft.logic.module.WinExtraPaymentContext
import com.doublemoon1119.mahjongcraft.logic.module.WinResolutionResult
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionPolicy
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionContext
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.SupplementalDrawDecision
import com.doublemoon1119.mahjongcraft.logic.table.SupplementalDrawPolicy
import com.doublemoon1119.mahjongcraft.logic.table.SupplementalDrawReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.BuiltInTileComponents
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileAreaEntry
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileFaceAccess
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanDiscardPile
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanTableComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPublicIndicatorIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSettlementIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.judgment.SichuanShantenCalculator
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.layout.SichuanWallLayout
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.opening.SichuanWallOpeningPolicy
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanHandValueCalculator
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanHandValueContextCalculator
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanPaymentCalculator
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.wall.SichuanWallFactory
import kotlin.uuid.Uuid

/**
 * 四川麻將的規則與計算元件。
 *
 * @property id 規則模組的完整識別碼。
 * @property config 四川麻將規則設定。
 */
class SichuanRuleModule(
    override val id: String,
    override val config: SichuanRuleConfig,
) : MahjongRuleModule<SichuanRuleConfig> {
    /** 四川麻將支援的本局自動操作控制，與日麻相同。 */
    override fun getSupportedAutomaticControlIds(): Set<String> = setOf(
        BuiltInAutomaticControlIds.AUTO_WIN,
        BuiltInAutomaticControlIds.DECLINE_CALLS,
        BuiltInAutomaticControlIds.AUTO_TSUMOGIRI,
    )

    /** 本局自動操作只依合法動作決定：定缺與放過和牌的限制都已反映在合法動作中。 */
    override fun createAutomaticControlPolicy(): LegalActionAutomaticControlPolicy = LegalActionAutomaticControlPolicy

    /** 打滿選定的局數就結束，連莊的局也算一局。 */
    override fun createMatchProgressionPolicy(): MatchProgressionPolicy = SichuanMatchProgressionPolicy(config.scheduledRoundCount)

    /**
     * 下一局由這局第一次和牌的玩家坐莊；第一次和牌是一炮多響時由點炮者坐莊。沒有人和牌就流局時莊家連莊。
     *
     * @param context 本局結算後的完整結果情境。
     * @return 下一局的莊家。
     */
    override fun resolveRoundTransition(context: RoundTransitionContext): RoundTransitionDirective {
        val state = context.tableState
        val nextDealer = state.components[SichuanTableComponents.NEXT_DEALER]
            ?: context.beneficiaryPlayerIds.singleOrNull().takeIf { context.classification == RoundCompletionClassification.WIN }
            ?: context.responsiblePlayerIds.singleOrNull().takeIf { context.classification == RoundCompletionClassification.WIN }
            ?: return RoundTransitionDirective.RepeatDealer
        return if (nextDealer == state.dealerPlayerId) RoundTransitionDirective.RepeatDealer else RoundTransitionDirective.PassTo(nextDealer)
    }

    /** 四川麻將手牌整理排序規則。 */
    override val tileOrder: TileOrder = SichuanTileOrder

    /** 建立 108 張的四川麻將牌山。 */
    override fun createWallFactory(playerCount: Int): SichuanWallFactory = SichuanWallFactory

    /** 建立兩骰開門的四川麻將開門規則。 */
    override fun createWallOpeningPolicy(): SichuanWallOpeningPolicy = SichuanWallOpeningPolicy

    /** 建立莊家與對家 14 墩、兩側 13 墩的牌牆布局。 */
    override fun createWallLayout(playerCount: Int): SichuanWallLayout = SichuanWallLayout

    /** 槓後從牌牆尾端補一張牌。四川麻將沒有另外保留的牌。 */
    override fun createSupplementalDrawPolicy(): SupplementalDrawPolicy = SupplementalDrawPolicy { context ->
        if (context.action !is GameAction.Kan) return@SupplementalDrawPolicy SupplementalDrawDecision.NotRequired
        val state = context.tableStateAfterAction
        val drawn = state.tileWall.drawLast()
        val tile = drawn.tile ?: return@SupplementalDrawPolicy SupplementalDrawDecision.Rejected(SupplementalDrawReasonIds.WALL_EXHAUSTED)
        SupplementalDrawDecision.Completed(
            drawnTiles = listOf(tile),
            tileWall = drawn.wall,
            reservedWallTiles = state.reservedWallTiles,
            tableComponents = ComponentPatch(),
        )
    }

    /** 槓牌當下收槓錢，並記下來供呼叫轉移與流局退槓錢使用。 */
    override fun createActionScoringPolicy(): ActionScoringPolicy = SichuanKanScoringPolicy(config.scoreConfig)

    /** 建立四川麻將的牌河。 */
    @Suppress("DEPRECATION") // 0.5.0 改用 PlainDiscardPile 之前仍使用這個牌河。
    override fun createDiscardPile(): SichuanDiscardPile = SichuanDiscardPile()

    /** 建立依設定判斷七對的向聽數計算器。 */
    override fun createShantenCalculator(): SichuanShantenCalculator = SichuanShantenCalculator(sevenPairs = config.sevenPairs)

    /** 建立四川麻將的合法動作判定器。 */
    override fun createLegalActionValidator(): SichuanLegalActionValidator = SichuanLegalActionValidator(config)

    /** 建立四川麻將的聽牌分析器，供聽牌提示使用。 */
    override fun createDiscardReadinessAnalyzer(): SichuanDiscardReadinessAnalyzer = SichuanDiscardReadinessAnalyzer(config)

    /** 和過牌、手牌已鎖住時強制打開自動摸切：只剩打剛摸的牌可做時自動打，能和或能槓時照常詢問。 */
    override fun forcedAutomaticControlIds(tableState: TableState, player: MahjongPlayer): Set<String> = if (SichuanWinnerHandLock.isLocked(config, tableState, player)) setOf(BuiltInAutomaticControlIds.AUTO_TSUMOGIRI) else emptySet()

    /** 和過牌、手牌已鎖住時只能打剛摸的牌；否則手上還有定缺花色的牌時只能先打這些牌。 */
    override fun discardableTileIds(tableState: TableState, player: MahjongPlayer): Set<Uuid>? = SichuanDiscardRestriction.discardableTileIds(config, tableState, player)

    /** 換三張途中的牌背面朝上，誰都讀不到牌面；其他牌區沿用標準姿態與讀取權。 */
    override fun tileRegionComponents(tableState: TableState, area: TileAreaEntry): ComponentSet = if (area.playerAreaId == SichuanPlayerTileAreaIds.EXCHANGE) {
        ComponentSet.EMPTY
            .with(BuiltInTileComponents.POSE, TilePose.FACE_DOWN)
            .with(BuiltInTileComponents.FACE_ACCESS, TileFaceAccess.None)
    } else {
        super.tileRegionComponents(tableState, area)
    }

    /** 摸牌後解除放過和牌的限制。 */
    override fun onPlayerDrew(player: MahjongPlayer): ComponentPatch {
        if (player.components[SichuanPlayerComponents.PASSED_WIN_FAN] == null) return ComponentPatch()
        return ComponentPatch.basedOn(player.components, removals = setOf(SichuanPlayerComponents.PASSED_WIN_FAN))
    }

    /**
     * 開啟放過和牌限制時，記下放過的這次和牌的番數。到下次摸牌前只能和番數更高的牌。同一巡放過多次時記最高的番數。
     */
    override fun onPlayerDeclinedWin(context: DeclinedWinContext): ComponentPatch {
        if (!config.passedWinRestriction || context.isTsumo) return ComponentPatch()
        val player = context.player
        val value = SichuanWinEvaluation(config).evaluate(
            tableState = context.tableState,
            player = player,
            winningTile = context.winningTile,
            discarderId = context.discarderId,
            isRobbingKan = context.isRobbingKan,
        )
        if (!value.isWinningHand) return ComponentPatch()
        val passedFan = maxOf(value.totalFan, player.components[SichuanPlayerComponents.PASSED_WIN_FAN] ?: value.totalFan)
        return ComponentPatch.basedOn(player.components, values = ComponentSet.EMPTY.with(SichuanPlayerComponents.PASSED_WIN_FAN, passedFan))
    }

    /** 公開每位玩家定缺的花色。 */
    override fun getPublicPlayerIndicators(tableState: TableState, player: MahjongPlayer): List<PublicPlayerIndicator> = listOfNotNull(
        element = player.components[SichuanPlayerComponents.VOID_SUIT]?.let { suit ->
            PublicPlayerIndicator(SichuanPublicIndicatorIds.VOID_SUIT, PublicPlayerIndicatorValue.Option(SichuanPublicIndicatorIds.voidSuitOption(suit)))
        },
    )

    /** 建立四川麻將的番數計算器。 */
    override fun createHandValueCalculator(): SichuanHandValueCalculator = SichuanHandValueCalculator(config)

    /** 建立四川麻將的計番上下文計算器。 */
    override fun createHandValueContextCalculator(): SichuanHandValueContextCalculator = SichuanHandValueContextCalculator()

    /** 建立與正式結算共用計番與付款計算的四川麻將規則查詢。 */
    override fun createPositionRules(): SichuanPositionRules = SichuanPositionRules(config)

    /** 自摸由其他仍在牌局中的玩家各付一筆。牌型不成立時為 null。 */
    override fun declareTsumo(tableState: TableState, player: MahjongPlayer): WinResolutionResult? {
        val winningTile = player.hand.lastDrawn ?: return null
        return resolveWin(tableState, player.copy(hand = player.hand.copy(lastDrawn = null)), winningTile, discarderId = null, isRobbingKan = false)
    }

    /** 點炮與搶槓由打出或加槓的玩家付款。牌型不成立時為 null。 */
    override fun declareRon(
        tableState: TableState,
        player: MahjongPlayer,
        winningTile: IdentifiedTile,
        discarderId: Uuid,
        isRobbingKan: Boolean,
    ): WinResolutionResult? = resolveWin(tableState, player, winningTile, discarderId, isRobbingKan)

    /**
     * 計番並計算付款。
     *
     * @param tableState 和牌前的桌況。
     * @param player 手牌不含和牌張的玩家。
     * @param winningTile 和牌張。
     * @param discarderId 點炮者。自摸為 null。
     * @param isRobbingKan 是否搶加槓。
     * @return 結算結果。不成立時為 null。
     */
    private fun resolveWin(
        tableState: TableState,
        player: MahjongPlayer,
        winningTile: IdentifiedTile,
        discarderId: Uuid?,
        isRobbingKan: Boolean,
    ): WinResolutionResult? {
        val handValue = SichuanWinEvaluation(config).evaluate(tableState, player, winningTile, discarderId, isRobbingKan)
        if (!handValue.isWinningHand) return null
        val payerIds = discarderId?.let(::listOf) ?: tableState.activePlayers.map { it.id }.filter { it != player.id }
        val settlement = SichuanPaymentCalculator.calculate(
            config = config.scoreConfig,
            payerIds = payerIds,
            totalFan = handValue.totalFan,
            isTsumo = discarderId == null,
        )
        return WinResolutionResult(settlement, handValue)
    }

    /** 四川麻將沒有供託。 */
    override fun collectStickPot(tableState: TableState): PointPotCollection? = null

    /** 牌牆摸完時流局，查花豬、查大叫並退槓錢。牌牆尚未摸完時為 null。 */
    override fun declareExhaustiveDraw(tableState: TableState): ExhaustiveDrawSettlementResult? {
        if (tableState.tileWall.remainingCount > 0) return null
        return SichuanExhaustiveDrawSettlement(config).settle(tableState)
    }

    /**
     * 開啟呼叫轉移時，點炮者槓後補摸打出的牌被人和下，就把這串連續的槓收到的槓錢全部交給從點炮者下家起算的第一位和牌者。
     */
    override fun resolveWinExtraPayments(context: WinExtraPaymentContext): List<WinExtraPayment> {
        val discarderId = context.discarderId
        if (!config.kanTransfer || discarderId == null) return emptyList()
        val total = SichuanKanTransfer.transferredPayments(context.tableState, discarderId).sumOf { it.total }
        if (total == 0) return emptyList()
        return listOf(
            element = WinExtraPayment(
                reasonId = SichuanSettlementIds.KAN_TRANSFER,
                scoreDeltas = mapOf(discarderId to -total, context.winnerIds.first() to total),
            ),
        )
    }

    /** 一炮多響時每位和牌者都和牌，不會因此流局。 */
    override fun resolveMultiRonAbortiveDraw(declaredPlayerCount: Int): ExhaustiveDrawReason? = null
}
