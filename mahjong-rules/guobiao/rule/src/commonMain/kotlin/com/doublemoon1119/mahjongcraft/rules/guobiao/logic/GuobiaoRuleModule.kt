package com.doublemoon1119.mahjongcraft.rules.guobiao.logic

import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.TileOrder
import com.doublemoon1119.mahjongcraft.logic.component.ComponentPatch
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInAutomaticControlIds
import com.doublemoon1119.mahjongcraft.logic.module.ExhaustiveDrawSettlementResult
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.PointPotCollection
import com.doublemoon1119.mahjongcraft.logic.module.WinResolutionResult
import com.doublemoon1119.mahjongcraft.logic.table.DrawFollowUpPolicy
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndDeclaration
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionPolicy
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionContext
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.SupplementalDrawDecision
import com.doublemoon1119.mahjongcraft.logic.table.SupplementalDrawPolicy
import com.doublemoon1119.mahjongcraft.logic.table.SupplementalDrawReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GUOBIAO_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.automatic.GuobiaoAutomaticControlIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.automatic.GuobiaoAutomaticControlPolicy
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoDiscardPile
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoPendingFlowerReplacement
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoTableComponents
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower.GuobiaoFlowerDrawPolicy
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower.GuobiaoFlowerReplacement
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.judgment.GuobiaoShantenCalculator
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.layout.GuobiaoWallLayout
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.opening.GuobiaoRoundOpeningProcedure
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoHandValueCalculator
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoHandValueContextCalculator
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.GuobiaoPaymentCalculator
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.wall.GuobiaoReplacementWall
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.wall.GuobiaoWallFactory
import kotlin.uuid.Uuid

/**
 * 國標麻將規則模組。
 *
 * - 四人遊戲，莊家不連莊，每圈結束後換位。
 * - 一局只有一人能和牌，和牌後本局結束。
 * - 開槓與補花都從牌牆尾端補牌，沒有保留區。
 *
 * @property id 規則模組的穩定識別碼。
 * @property config 規則設定。
 */
class GuobiaoRuleModule(
    override val id: String,
    override val config: GuobiaoRuleConfig,
) : MahjongRuleModule<GuobiaoRuleConfig> {
    override val tileOrder: TileOrder = GuobiaoTileOrder

    /** 玩家可以不補花時，另外提供自動補花。 */
    override fun getSupportedAutomaticControlIds(): Set<String> = setOfNotNull(
        BuiltInAutomaticControlIds.AUTO_WIN,
        BuiltInAutomaticControlIds.DECLINE_CALLS,
        BuiltInAutomaticControlIds.AUTO_TSUMOGIRI,
        GuobiaoAutomaticControlIds.AUTO_REPLACE_FLOWERS.takeIf { config.canKeepFlowers },
    )

    override fun createAutomaticControlPolicy(): GuobiaoAutomaticControlPolicy = GuobiaoAutomaticControlPolicy

    override fun createWallFactory(playerCount: Int): GuobiaoWallFactory = GuobiaoWallFactory(config)

    override fun createWallLayout(playerCount: Int): GuobiaoWallLayout = GuobiaoWallLayout(config)

    override fun createRoundOpeningProcedure(playerCount: Int): GuobiaoRoundOpeningProcedure = GuobiaoRoundOpeningProcedure(GuobiaoWallLayout.stacksPerSide(config))

    override fun createDrawFollowUpPolicy(): DrawFollowUpPolicy = GuobiaoFlowerDrawPolicy

    /** 開槓與補花後，從牌牆尾端補一張牌。 */
    override fun createSupplementalDrawPolicy(): SupplementalDrawPolicy = SupplementalDrawPolicy { context ->
        if (context.action !is GameAction.Kan && context.action != GUOBIAO_REVEAL_FLOWER_ACTION) return@SupplementalDrawPolicy SupplementalDrawDecision.NotRequired
        val state = context.tableStateAfterAction
        val drawn = GuobiaoReplacementWall.draw(state)
        val tile = drawn.tile ?: return@SupplementalDrawPolicy SupplementalDrawDecision.Rejected(SupplementalDrawReasonIds.WALL_EXHAUSTED)
        SupplementalDrawDecision.Completed(
            drawnTiles = listOf(tile),
            tileWall = drawn.wall,
            reservedWallTiles = state.reservedWallTiles,
            tableComponents = ComponentPatch(),
        )
    }

    override fun createMatchProgressionPolicy(): MatchProgressionPolicy = GuobiaoMatchProgressionPolicy(config.scheduledRoundCount)

    override fun forcedRoundEndDeclaration(): ForcedRoundEndDeclaration = GuobiaoForcedRoundEndDeclaration

    /** 無論和牌或荒莊，莊家都交給下一位。換圈時由新的東家坐莊。 */
    override fun resolveRoundTransition(context: RoundTransitionContext): RoundTransitionDirective = GuobiaoSeatRotation.nextDealer(context.tableState)

    override fun createDiscardPile(): GuobiaoDiscardPile = GuobiaoDiscardPile()

    override fun createShantenCalculator(): GuobiaoShantenCalculator = GuobiaoShantenCalculator()

    override fun createDiscardReadinessAnalyzer(): GuobiaoDiscardReadinessAnalyzer = GuobiaoDiscardReadinessAnalyzer(config)

    override fun createLegalActionValidator(): GuobiaoLegalActionValidator = GuobiaoLegalActionValidator(config)

    override fun createPositionRules(): GuobiaoPositionRules = GuobiaoPositionRules(config)

    override fun createHandValueCalculator(): GuobiaoHandValueCalculator = GuobiaoHandValueCalculator(config.minimumWinConstraint)

    override fun createHandValueContextCalculator(): GuobiaoHandValueContextCalculator = GuobiaoHandValueContextCalculator()

    /** 從摸牌位或立牌中找出要亮出的花牌。 */
    override fun tileSetAsideBy(player: MahjongPlayer, action: GameAction.Extension): IdentifiedTile? {
        if (action != GUOBIAO_REVEAL_FLOWER_ACTION) return null
        return player.hand.lastDrawn?.takeIf { GuobiaoTileTypes.isFlower(it.tile) }
            ?: player.hand.tiles.firstOrNull { GuobiaoTileTypes.isFlower(it.tile) }
    }

    /**
     * 亮出花牌，摸牌位上的牌併入立牌。公開證據由共用的移出流程記錄。
     *
     * 花牌一律自動補時，另外記下尚待補牌的玩家，由補花流程接續。玩家自己選擇補花時，共用的移出流程會直接補一張牌。
     */
    override fun applyTileSetAsideAction(
        tableState: TableState,
        actorPlayerId: Uuid,
        action: GameAction.Extension,
    ): TableState? {
        val player = tableState.players.firstOrNull { it.id == actorPlayerId } ?: return null
        val flower = tileSetAsideBy(player, action) ?: return null
        return GuobiaoFlowerReplacement.reveal(tableState, actorPlayerId, flower)?.let { revealed ->
            revealed.copy(
                players = revealed.players.map { if (it.id == actorPlayerId) it.copy(hand = it.hand.withDrawnTileStanding()) else it },
                publicTileEvidenceIds = tableState.publicTileEvidenceIds,
                components = if (config.canKeepFlowers) {
                    revealed.components
                } else {
                    revealed.components.with(
                        type = GuobiaoTableComponents.PENDING_FLOWER_REPLACEMENT,
                        value = GuobiaoPendingFlowerReplacement(actorPlayerId),
                    )
                },
            )
        }
    }

    /**
     * 將摸牌位上的牌併入立牌。
     *
     * @return 摸牌位沒有牌的手牌。
     */
    private fun Hand.withDrawnTileStanding(): Hand = copy(tiles = standingTiles, lastDrawn = null)

    /** 自摸時三位對手各付底分加番數。手牌不成立或未達起和番數時為 null。 */
    override fun declareTsumo(tableState: TableState, player: MahjongPlayer): WinResolutionResult? {
        val winningTile = player.hand.lastDrawn ?: return null
        return resolveWin(
            tableState = tableState,
            player = player.copy(hand = player.hand.copy(lastDrawn = null)),
            winningTile = winningTile,
            discarderId = null,
            isRobbingKong = false,
        )
    }

    /** 打出和牌張的玩家付底分加番數，另外兩位付底分。手牌不成立或未達起和番數時為 null。 */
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
     * @param discarderId 打出或加槓和牌張的玩家。自摸為 null。
     * @param isRobbingKong 是否搶加槓。
     * @return 結算結果。不成立時為 null。
     */
    private fun resolveWin(
        tableState: TableState,
        player: MahjongPlayer,
        winningTile: IdentifiedTile,
        discarderId: Uuid?,
        isRobbingKong: Boolean,
    ): WinResolutionResult? {
        val handValue = GuobiaoWinEvaluation(config).evaluate(
            tableState = tableState,
            player = player,
            winningTile = winningTile,
            isTsumo = discarderId == null,
            isRobbingKong = isRobbingKong,
        )
        if (!handValue.isWinningHand) return null
        val settlement = GuobiaoPaymentCalculator.calculate(
            opponentIds = tableState.players.map { it.id }.filter { it != player.id },
            totalFan = handValue.totalFan,
            discarderId = discarderId,
        )
        return WinResolutionResult(settlement, handValue)
    }

    /** 國標麻將沒有供託。 */
    override fun collectStickPot(tableState: TableState): PointPotCollection? = null

    /** 荒莊不付款。牌牆尚未摸完時為 null。 */
    override fun declareExhaustiveDraw(tableState: TableState): ExhaustiveDrawSettlementResult? {
        if (tableState.tileWall.remainingCount > 0) return null
        return ExhaustiveDrawSettlementResult(
            reason = GuobiaoExhaustiveDrawReason.Normal,
            tenpaiPlayerIds = emptySet(),
            stickPotCollectorPlayerIds = emptySet(),
            scoreDeltas = tableState.players.associate { it.id to 0 },
        )
    }

    /** 國標麻將不因多人和同一張牌而流局。 */
    override fun resolveMultiRonAbortiveDraw(declaredPlayerCount: Int): ExhaustiveDrawReason? = null
}
