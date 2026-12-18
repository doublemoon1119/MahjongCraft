package com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanExchangeDirection
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanOpeningDiscards
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPublicIndicatorIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanVariant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * 四川麻將的規則選擇。
 *
 * 發牌後、第一次摸牌前，依玩法依序進行：
 *
 * - 換三張：每位玩家選三張同花色的牌，全部選完後一起交給規則決定方向的玩家。
 * - 棄三張：每位玩家選三張同花色的牌直接打進牌河，不補牌。
 * - 定缺：每位玩家選一門花色，這門花色的牌要先打掉，打完前不能和牌。
 *
 * 逾時與電腦玩家的預設選擇：換三張與棄三張選張數最少、但至少三張的花色；定缺選張數最少的花色。
 *
 * 和牌後本局繼續時，不需要玩家選擇，自動完成：
 *
 * - 這局第一次和牌時記下下一局的莊家。
 * - 血流成河自摸的玩家把和下的牌放到面前，繼續用原本的手牌打。
 */
object SichuanRuleDecisionResolver : RuleDecisionResolver {
    override val ruleModuleId: String = SichuanRuleModuleIds.SICHUAN

    /** 換三張的選擇步驟。 */
    val EXCHANGE_STEP: String = MahjongCraftMetadata.id("sichuan/exchange_three")

    /** 棄三張的選擇步驟。 */
    val DISCARD_THREE_STEP: String = MahjongCraftMetadata.id("sichuan/discard_three")

    /** 定缺的選擇步驟。 */
    val VOID_SUIT_STEP: String = MahjongCraftMetadata.id("sichuan/void_suit")

    /** 和牌後本局繼續時自動完成的步驟。 */
    val AFTER_WIN_STEP: String = MahjongCraftMetadata.id("sichuan/after_win")

    /** 每個選擇步驟的倒數時間。 */
    private val DECISION_TIME: Duration = 30.seconds

    override fun ruleDecisionConfig(ruleConfig: MahjongRuleConfig): RuleDecisionConfig? {
        val config = ruleConfig as? SichuanRuleConfig ?: return null
        return RuleDecisionConfig(DECISION_TIME).takeIf { firstStepId(config) != null }
    }

    override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? {
        val config = ruleModule.config as? SichuanRuleConfig ?: return null
        return when (timing) {
            RuleDecisionTiming.ROUND_START -> firstStepId(config)?.let { step(it, stepIndex = 0, tableState = tableState) }
            RuleDecisionTiming.WIN_CONTINUES -> RuleDecisionStep(stepId = AFTER_WIN_STEP, stepIndex = 0, inputSpecsByPlayerId = emptyMap())
            else -> null
        }
    }

    override fun accepts(
        tableState: TableState,
        decision: PendingRuleDecision,
        playerId: Uuid,
        submission: RuleDecisionSubmission,
        ruleModule: MahjongRuleModule<*>,
    ): Boolean = when (decision.stepId) {
        EXCHANGE_STEP, DISCARD_THREE_STEP -> {
            val selected = (submission as? RuleDecisionSubmission.Tiles)?.tileIds
            val standing = tableState.players.first { it.id == playerId }.hand.standingTiles
            selected != null &&
                selected.size == SichuanOpeningDiscards.COUNT &&
                standing.filter { it.id in selected }.mapTo(mutableSetOf()) { suitOf(it) }.size == 1
        }
        VOID_SUIT_STEP -> (submission as? RuleDecisionSubmission.Choice)?.let { SichuanPublicIndicatorIds.suitOf(it.optionId) } != null
        else -> false
    }

    override fun fallbackSubmission(
        tableState: TableState,
        decision: PendingRuleDecision,
        playerId: Uuid,
        ruleModule: MahjongRuleModule<*>,
    ): RuleDecisionSubmission {
        val standing = tableState.players.first { it.id == playerId }.hand.standingTiles
        val bySuit = standing.groupBy(::suitOf)
        return when (decision.stepId) {
            VOID_SUIT_STEP -> {
                val suit = Tile.Suit.entries.minBy { bySuit[it]?.size ?: 0 }
                RuleDecisionSubmission.Choice(SichuanPublicIndicatorIds.voidSuitOption(suit))
            }
            else -> {
                val suit = Tile.Suit.entries.filter { (bySuit[it]?.size ?: 0) >= SichuanOpeningDiscards.COUNT }.minBy { bySuit.getValue(it).size }
                RuleDecisionSubmission.Tiles(bySuit.getValue(suit).take(SichuanOpeningDiscards.COUNT).mapTo(linkedSetOf()) { it.id })
            }
        }
    }

    override fun resolve(
        tableState: TableState,
        decision: PendingRuleDecision,
        ruleModule: MahjongRuleModule<*>,
    ): RuleDecisionResolution {
        val config = ruleModule.config as SichuanRuleConfig
        require(decision.isComplete) { "Sichuan opening decisions require every player to submit" }
        if (decision.stepId == AFTER_WIN_STEP) return RuleDecisionResolution(tableState = SichuanAfterWinTableUpdate.apply(tableState), nextStep = null)
        val offset = exchangeOffset(config.exchangeDirection, tableState)
        val resolved = when (decision.stepId) {
            EXCHANGE_STEP -> exchange(tableState, decision, offset)
            DISCARD_THREE_STEP -> discardThree(tableState, decision)
            VOID_SUIT_STEP -> chooseVoidSuits(tableState, decision)
            else -> error("Unknown Sichuan opening step: ${decision.stepId}")
        }
        val nextStepId = VOID_SUIT_STEP.takeIf { decision.stepId != VOID_SUIT_STEP && config.voidSuitRequired }
        return RuleDecisionResolution(
            tableState = resolved,
            nextStep = nextStepId?.let { step(it, decision.stepIndex + 1, resolved) },
            steps = if (decision.stepId == EXCHANGE_STEP) exchangeSteps(tableState, resolved, decision, offset) else emptyList(),
        )
    }

    /**
     * 依玩法決定第一個選擇步驟。
     *
     * @param config 規則設定。
     * @return 第一個步驟。沒有任何選擇時為 null。
     */
    private fun firstStepId(config: SichuanRuleConfig): String? = when {
        config.variant == SichuanVariant.THREE_TILE_EXCHANGE -> EXCHANGE_STEP
        config.variant == SichuanVariant.DISCARD_THREE -> DISCARD_THREE_STEP
        config.voidSuitRequired -> VOID_SUIT_STEP
        else -> null
    }

    /**
     * 建立選擇步驟，所有玩家同時選擇。
     *
     * @param stepId 步驟。
     * @param stepIndex 步驟順序。
     * @param tableState 目前桌況。
     * @return 選擇步驟。
     */
    private fun step(stepId: String, stepIndex: Int, tableState: TableState): RuleDecisionStep = RuleDecisionStep(
        stepId = stepId,
        stepIndex = stepIndex,
        inputSpecsByPlayerId = tableState.players.associate { player -> player.id to inputSpec(stepId, player) },
    )

    /**
     * 建立一位玩家的輸入方式：選三張牌，或選一門花色。
     *
     * @param stepId 步驟。
     * @param player 玩家。
     * @return 輸入方式。
     */
    private fun inputSpec(stepId: String, player: MahjongPlayer): RuleDecisionInputSpec {
        val standing = player.hand.standingTiles
        if (stepId != VOID_SUIT_STEP) {
            return RuleDecisionInputSpec.TileSelection(
                eligibleTileIds = standing.mapTo(linkedSetOf()) { it.id },
                minCount = SichuanOpeningDiscards.COUNT,
                maxCount = SichuanOpeningDiscards.COUNT,
                groupByTileId = standing.associate { it.id to suitOf(it).name },
            )
        }
        return RuleDecisionInputSpec.SingleChoice(optionIds = Tile.Suit.entries.map(SichuanPublicIndicatorIds::voidSuitOption))
    }

    /**
     * 換牌方向：每位玩家把牌交給座位順序往後數幾位的玩家。隨機時依開局骰子點數除以 3 的餘數決定。
     *
     * @param direction 設定的方向。
     * @param tableState 目前桌況。
     * @return 往後數的位數。
     */
    private fun exchangeOffset(direction: SichuanExchangeDirection, tableState: TableState): Int = when (direction) {
        SichuanExchangeDirection.NEXT_PLAYER -> 1
        SichuanExchangeDirection.OPPOSITE_PLAYER -> 2
        SichuanExchangeDirection.PREVIOUS_PLAYER -> 3
        SichuanExchangeDirection.RANDOM -> tableState.openingDiceRolls.sumOf { it.dice.total } % RANDOM_DIRECTIONS + 1
    }

    /**
     * 每位玩家把選出的三張交給往後數 [offset] 位的玩家。
     *
     * @param tableState 選擇前的桌況。
     * @param decision 收齊的選擇。
     * @param offset 往後數的位數。
     * @return 換牌後的桌況。
     */
    private fun exchange(tableState: TableState, decision: PendingRuleDecision, offset: Int): TableState {
        val players = tableState.players
        val selectedByPlayer = selectedTiles(tableState, decision)
        return tableState.copy(
            players = players.mapIndexed { index, player ->
                val source = players[sourceIndex(index, offset, players.size)]
                val outgoing = selectedByPlayer.getValue(player.id).mapTo(mutableSetOf()) { it.id }
                player.copy(
                    hand = player.hand.copy(
                        tiles = player.hand.standingTiles.filterNot { it.id in outgoing } + selectedByPlayer.getValue(source.id),
                        lastDrawn = null,
                    ),
                )
            },
        )
    }

    /**
     * 換牌途中依序呈現的桌況，最後呈現換牌後的桌況：
     *
     * 1. 每位玩家把選出的三張背面朝上放到自己面前。
     * 2. 這些牌移到收牌玩家面前。
     * 3. 收牌玩家把這些牌收進手牌，接在立牌最右邊。各家接著整理手牌。
     *
     * @param tableState 選擇前的桌況。
     * @param exchanged 換牌後、還沒整理手牌的桌況。
     * @param decision 收齊的選擇。
     * @param offset 往後數的位數。
     * @return 途中的桌況。
     */
    private fun exchangeSteps(tableState: TableState, exchanged: TableState, decision: PendingRuleDecision, offset: Int): List<TableStep> {
        val players = tableState.players
        val selectedByPlayer = selectedTiles(tableState, decision)

        fun staged(holderOf: (Int) -> MahjongPlayer): TableState = tableState.copy(
            players = players.mapIndexed { index, player ->
                val outgoing = selectedByPlayer.getValue(player.id).mapTo(mutableSetOf()) { it.id }
                player.copy(
                    hand = player.hand.copy(tiles = player.hand.standingTiles.filterNot { it.id in outgoing }, lastDrawn = null),
                    tileAreas = player.tileAreas.withArea(SichuanPlayerTileAreaIds.EXCHANGE, selectedByPlayer.getValue(holderOf(index).id)),
                )
            },
        )
        return listOf(
            TableStep(staged { index -> players[index] }, emptyList()),
            TableStep(staged { index -> players[sourceIndex(index, offset, players.size)] }, emptyList()),
            TableStep(exchanged, listOf(TableStepEvent.HandsSorted(players.mapTo(mutableSetOf()) { it.id }))),
        )
    }

    /**
     * 把牌交給這個座位的玩家：往前數 [offset] 位。
     *
     * @param index 收牌玩家的座位。
     * @param offset 換牌往後數的位數。
     * @param playerCount 玩家人數。
     * @return 交牌玩家的座位。
     */
    private fun sourceIndex(index: Int, offset: Int, playerCount: Int): Int = (index - offset + playerCount * offset) % playerCount

    /**
     * 每位玩家把選出的三張依座位順序打進牌河，不補牌。
     *
     * @param tableState 選擇前的桌況。
     * @param decision 收齊的選擇。
     * @return 打牌後的桌況。
     */
    private fun discardThree(tableState: TableState, decision: PendingRuleDecision): TableState {
        val selectedByPlayer = selectedTiles(tableState, decision)
        val players = tableState.players.map { player ->
            val selected = selectedByPlayer.getValue(player.id)
            val ids = selected.mapTo(mutableSetOf()) { it.id }
            player.copy(
                hand = player.hand.copy(tiles = player.hand.standingTiles.filterNot { it.id in ids }, lastDrawn = null),
                discardPile = selected.fold(player.discardPile) { pile, tile -> pile.discardTile(tile) },
            )
        }
        val order = tableState.players.flatMap { player -> selectedByPlayer.getValue(player.id).map { it.id } }
        return tableState.copy(players = players, discardOrder = tableState.discardOrder + order)
    }

    /**
     * 記下每位玩家定缺的花色。
     *
     * @param tableState 選擇前的桌況。
     * @param decision 收齊的選擇。
     * @return 定缺後的桌況。
     */
    private fun chooseVoidSuits(tableState: TableState, decision: PendingRuleDecision): TableState = tableState.copy(
        players = tableState.players.map { player ->
            val choice = decision.submissionsByPlayerId.getValue(player.id) as RuleDecisionSubmission.Choice
            val suit = requireNotNull(SichuanPublicIndicatorIds.suitOf(choice.optionId)) { "Unknown void suit option: ${choice.optionId}" }
            player.copy(components = player.components.with(SichuanPlayerComponents.VOID_SUIT, suit))
        },
    )

    /**
     * 取出每位玩家選出的牌，維持手牌中的順序。
     *
     * @param tableState 選擇前的桌況。
     * @param decision 收齊的選擇。
     * @return 每位玩家選出的牌。
     */
    private fun selectedTiles(tableState: TableState, decision: PendingRuleDecision): Map<Uuid, List<IdentifiedTile>> = tableState.players.associate { player ->
        val ids = (decision.submissionsByPlayerId.getValue(player.id) as RuleDecisionSubmission.Tiles).tileIds
        val selected = player.hand.standingTiles.filter { it.id in ids }
        require(selected.size == SichuanOpeningDiscards.COUNT) { "Sichuan opening selection must name ${SichuanOpeningDiscards.COUNT} standing tiles" }
        player.id to selected
    }

    /**
     * 取得數牌的花色。四川麻將只有數牌。
     *
     * @param tile 牌張。
     * @return 花色。
     */
    private fun suitOf(tile: IdentifiedTile): Tile.Suit = (tile.tile as Tile.Numeric).suit

    /** 隨機換牌方向的種類數：下家、對家、上家。 */
    private const val RANDOM_DIRECTIONS: Int = 3
}
