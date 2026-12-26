package com.doublemoon1119.mahjongcraft.rules.hongkong.logic

import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.TileOrder
import com.doublemoon1119.mahjongcraft.logic.component.ComponentPatch
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.judgment.SwapCallRestriction
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInAutomaticControlIds
import com.doublemoon1119.mahjongcraft.logic.module.DeclinedClaimContext
import com.doublemoon1119.mahjongcraft.logic.module.DeclinedWinContext
import com.doublemoon1119.mahjongcraft.logic.module.ExhaustiveDrawSettlementResult
import com.doublemoon1119.mahjongcraft.logic.module.LegalActionAutomaticControlPolicy
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.MeldCompletedContext
import com.doublemoon1119.mahjongcraft.logic.module.PointPotCollection
import com.doublemoon1119.mahjongcraft.logic.module.WinResolutionResult
import com.doublemoon1119.mahjongcraft.logic.table.DealerAndComboForcedRoundEndDeclaration
import com.doublemoon1119.mahjongcraft.logic.table.DrawFollowUpPolicy
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndDeclaration
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionPolicy
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionContext
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.SupplementalDrawDecision
import com.doublemoon1119.mahjongcraft.logic.table.SupplementalDrawPolicy
import com.doublemoon1119.mahjongcraft.logic.table.SupplementalDrawReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.action.HONG_KONG_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongDiscardPile
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongLiability
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPendingFlower
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongTableComponents
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.flower.HongKongFlowerDrawPolicy
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.flower.HongKongFlowerReplacement
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.judgment.HongKongShantenCalculator
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.layout.HongKongWallLayout
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.opening.HongKongWallOpeningPolicy
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongHandValueCalculator
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongHandValueContextCalculator
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongPaymentCalculator
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.wall.HongKongReplacementWall
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.wall.HongKongWallFactory
import kotlin.uuid.Uuid

/**
 * 香港麻將規則模組。
 *
 * - 四人遊戲，座位固定。流局不付分。
 * - 開槓與補花都從牌牆尾端補牌，沒有保留區。
 * - 出銃由出銃者一人支付，自摸由三位對手各付一份。搶槓與包牌由一人支付三家的分數。
 *
 * @property id 規則模組的穩定識別碼。
 * @property config 規則設定。
 */
class HongKongRuleModule(
    override val id: String,
    override val config: HongKongRuleConfig,
) : MahjongRuleModule<HongKongRuleConfig> {
    private val winEvaluation = HongKongWinEvaluation(config)

    /** 依計分設定計算付分。 */
    private val payments = HongKongPaymentCalculator(config.scoreConfig)

    override val tileOrder: TileOrder = HongKongTileOrder

    override fun getSupportedAutomaticControlIds(): Set<String> = setOf(
        BuiltInAutomaticControlIds.AUTO_WIN,
        BuiltInAutomaticControlIds.DECLINE_CALLS,
        BuiltInAutomaticControlIds.AUTO_TSUMOGIRI,
    )

    override fun createAutomaticControlPolicy(): LegalActionAutomaticControlPolicy = LegalActionAutomaticControlPolicy

    override fun createWallFactory(playerCount: Int): HongKongWallFactory = HongKongWallFactory(config)

    override fun createWallLayout(playerCount: Int): HongKongWallLayout = HongKongWallLayout(config)

    override fun createWallOpeningPolicy(): HongKongWallOpeningPolicy = HongKongWallOpeningPolicy(HongKongWallLayout.stacksPerSide(config))

    override fun createDrawFollowUpPolicy(): DrawFollowUpPolicy = HongKongFlowerDrawPolicy

    /** 開槓後，從牌牆尾端補一張牌。補花由補花流程處理。 */
    override fun createSupplementalDrawPolicy(): SupplementalDrawPolicy = SupplementalDrawPolicy { context ->
        if (context.action !is GameAction.Kan) return@SupplementalDrawPolicy SupplementalDrawDecision.NotRequired
        val drawn = HongKongReplacementWall.draw(context.tableStateAfterAction)
        val tile = drawn.tile ?: return@SupplementalDrawPolicy SupplementalDrawDecision.Rejected(SupplementalDrawReasonIds.WALL_EXHAUSTED)
        SupplementalDrawDecision.Completed(
            drawnTiles = listOf(tile),
            tileWall = drawn.wall,
            reservedWallTiles = emptyList(),
            tableComponents = ComponentPatch(),
        )
    }

    override fun createMatchProgressionPolicy(): MatchProgressionPolicy = HongKongMatchProgressionPolicy(config.scheduledRoundCount)

    /** 可以連莊時，強制結束本局可以指定下一局的莊家去留與連莊次數。 */
    override fun forcedRoundEndDeclaration(): ForcedRoundEndDeclaration = if (config.dealerRepeats) DealerAndComboForcedRoundEndDeclaration else HongKongForcedRoundEndDeclaration

    /** 可以連莊時，莊家食糊後續莊。其他結果都換莊。 */
    override fun resolveRoundTransition(context: RoundTransitionContext): RoundTransitionDirective {
        val isDealerWin = context.classification == RoundCompletionClassification.WIN && context.tableState.dealerPlayerId in context.beneficiaryPlayerIds
        return if (config.dealerRepeats && isDealerWin) RoundTransitionDirective.RepeatDealer else RoundTransitionDirective.PassToNextSeat
    }

    override fun createDiscardPile(): HongKongDiscardPile = HongKongDiscardPile()

    override fun createShantenCalculator(): HongKongShantenCalculator = HongKongShantenCalculator()

    override fun createDiscardReadinessAnalyzer(): HongKongDiscardReadinessAnalyzer = HongKongDiscardReadinessAnalyzer(config)

    override fun createLegalActionValidator(): HongKongLegalActionValidator = HongKongLegalActionValidator(config)

    override fun createPositionRules(): HongKongPositionRules = HongKongPositionRules(config)

    override fun createHandValueCalculator(): HongKongHandValueCalculator = HongKongHandValueCalculator(config.minimumWinConstraint)

    override fun createHandValueContextCalculator(): HongKongHandValueContextCalculator = HongKongHandValueContextCalculator()

    /** 上、碰後不能食換，見 [SwapCallRestriction]。會讓自己無牌可打的上牌不成立，見 [HongKongClaims]。 */
    override fun discardableTileIds(tableState: TableState, player: MahjongPlayer): Set<Uuid>? {
        val forbidden = SwapCallRestriction.forbiddenAfterLastClaim(player)
        if (forbidden.isEmpty()) return null
        return player.hand.standingTiles.filter { it.tile !in forbidden }.mapTo(mutableSetOf()) { it.id }.ifEmpty { null }
    }

    override fun onPlayerDrew(player: MahjongPlayer): ComponentPatch = HongKongPassRules.cleared(player)

    override fun onPlayerDeclinedWin(context: DeclinedWinContext): ComponentPatch = HongKongPassRules.afterDeclinedWin(context.player, context.winningTile.tile)

    override fun onPlayerDeclinedClaim(context: DeclinedClaimContext): ComponentPatch = HongKongPassRules.afterDeclinedClaim(context.player, context.discardedTile.tile)

    override fun onPlayerDiscarded(player: MahjongPlayer): ComponentPatch = HongKongPassRules.afterDiscard(player)

    /** 開槓後會補牌，等同自己摸牌，因此解除放過牌的限制。 */
    override fun onMeldCompleted(context: MeldCompletedContext): Map<Uuid, ComponentPatch> {
        if (context.meldType == MeldType.Chi || context.meldType == MeldType.Pon) return emptyMap()
        val actor = context.playersAfter.first { it.id == context.actorPlayerId }
        return mapOf(actor.id to HongKongPassRules.cleared(actor))
    }

    /** 上、碰或明槓造成包牌時，記下打牌者的方位，取代先前的包牌。 */
    override fun beforeDiscardClaimed(
        claimingPlayer: MahjongPlayer,
        meldType: MeldType,
        calledTile: IdentifiedTile,
        sourceDirection: RelativeDirection,
    ): ComponentPatch {
        val kind = HongKongLiabilityRules.causedBy(claimingPlayer.hand, calledTile.tile, meldType)?.takeIf { config.liability } ?: return ComponentPatch()
        return ComponentPatch.basedOn(
            current = claimingPlayer.components,
            values = ComponentSet.EMPTY.with(HongKongPlayerComponents.LIABILITY, HongKongLiability(kind, sourceDirection)),
        )
    }

    /** 從摸牌位或立牌中找出要亮出的花牌。 */
    override fun tileSetAsideBy(player: MahjongPlayer, action: GameAction.Extension): IdentifiedTile? {
        if (action != HONG_KONG_REVEAL_FLOWER_ACTION) return null
        return (listOfNotNull(player.hand.lastDrawn) + player.hand.tiles).firstOrNull { HongKongTileTypes.isFlower(it.tile) }
    }

    /** 亮出花牌，並記下尚待補牌的進度，由補花流程接續。公開證據由共用的移出流程記錄。 */
    override fun applyTileSetAsideAction(
        tableState: TableState,
        actorPlayerId: Uuid,
        action: GameAction.Extension,
    ): TableState? {
        val player = tableState.players.firstOrNull { it.id == actorPlayerId } ?: return null
        val flower = tileSetAsideBy(player, action) ?: return null
        val revealed = HongKongFlowerReplacement.reveal(tableState, actorPlayerId, flower) ?: return null
        return revealed.copy(
            publicTileEvidenceIds = tableState.publicTileEvidenceIds,
            components = revealed.components.with(
                type = HongKongTableComponents.PENDING_FLOWER,
                value = HongKongPendingFlower(actorPlayerId, replacementsDue = 1, round = 1),
            ),
        )
    }

    /** 自摸由三位對手各付一份，有人包牌時由包牌者支付三家的分數。手牌不成立或未達起糊番數時為 null。 */
    override fun declareTsumo(tableState: TableState, player: MahjongPlayer): WinResolutionResult? {
        val winningTile = player.hand.lastDrawn ?: return null
        val handValue = winEvaluation.evaluateSelfDraw(tableState, player.copy(hand = player.hand.copy(lastDrawn = null)), winningTile)
        if (!handValue.isWinningHand) return null
        val settlement = payments.forSelfDraw(
            totalFan = handValue.totalFan,
            opponentIds = tableState.players.map { it.id } - player.id,
            liablePlayerId = HongKongLiabilityRules.liablePlayerId(tableState, player, winEvaluation.consecutiveKongs(player)),
        )
        return WinResolutionResult(settlement, handValue)
    }

    /**
     * 食出銃依設定由出銃者或三家支付，搶槓由開槓者支付三家自摸的分數。手牌不成立或未達起糊番數時為 null。
     *
     * 搶暗槓時 [isRobbingKan] 不為 true，因此也從桌況中等待搶槓的宣告判斷。
     */
    override fun declareRon(
        tableState: TableState,
        player: MahjongPlayer,
        winningTile: IdentifiedTile,
        discarderId: Uuid,
        isRobbingKan: Boolean,
    ): WinResolutionResult? {
        val isRobbingKong = isRobbingKan || tableState.pendingRobbingReaction?.robbedTile?.id == winningTile.id
        val handValue = winEvaluation.evaluateClaim(tableState, player, winningTile, isRobbingKong)
        if (!handValue.isWinningHand) return null
        val settlement = if (isRobbingKong) {
            payments.forRobbedKong(handValue.totalFan, discarderId)
        } else {
            payments.forDiscard(handValue.totalFan, opponentIds = tableState.players.map { it.id } - player.id, discarderId = discarderId)
        }
        return WinResolutionResult(settlement, handValue)
    }

    /** 香港麻將沒有供託。 */
    override fun collectStickPot(tableState: TableState): PointPotCollection? = null

    /** 流局不付分。牌牆尚未摸完時為 null。 */
    override fun declareExhaustiveDraw(tableState: TableState): ExhaustiveDrawSettlementResult? = if (tableState.tileWall.remainingCount > 0) {
        null
    } else {
        ExhaustiveDrawSettlementResult(
            reason = HongKongExhaustiveDrawReason.Normal,
            tenpaiPlayerIds = emptySet(),
            stickPotCollectorPlayerIds = emptySet(),
            scoreDeltas = tableState.players.associate { it.id to 0 },
        )
    }

    /** 香港麻將不因多人食同一張牌而流局。 */
    override fun resolveMultiRonAbortiveDraw(declaredPlayerCount: Int): ExhaustiveDrawReason? = null
}
