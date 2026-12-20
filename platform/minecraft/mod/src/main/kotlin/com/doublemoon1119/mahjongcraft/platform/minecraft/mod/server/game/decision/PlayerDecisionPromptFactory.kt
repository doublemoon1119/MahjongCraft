package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.playerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.logic.base.ExtensionGameAction
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.base.TileOrder
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.vocabularyActionId
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionPlayerRelationDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionActionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionActionTileSelectionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.RuleDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerAiPlayerDisplayNameResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.toAssetKey
import java.security.MessageDigest
import kotlin.uuid.Uuid

/**
 * 只從權威桌況建立指定玩家可見的操作 HUD prompt。
 *
 * @property candidateResolver 解析合法動作及手牌候選。
 * @property moduleRegistry 解析規則模組與牌序。
 * @property tileAssetRegistry 將牌面轉成素材 key。
 * @property analysisDtoMapper 將捨牌分析轉成同步 DTO。
 * @property aiDisplayNames 以當場角色描述及房間順序解析 AI 名稱。
 * @property visibilityPolicy 依接收玩家的讀取權裁切牌面與外觀。
 */
class PlayerDecisionPromptFactory(
    private val candidateResolver: GameActionCandidateResolver,
    private val moduleRegistry: MahjongModuleRegistry,
    private val tileAssetRegistry: MinecraftTileAssetRegistry,
    private val analysisDtoMapper: ReadinessAnalysisDtoMapper,
    private val aiDisplayNames: ServerAiPlayerDisplayNameResolver,
    private val visibilityPolicy: GameVisibilityPolicy,
) {
    /** 依桌況解析操作權，用來取得玩家目前的決策。 */
    private val actionContexts = PlayerActionContextResolver()

    /**
     * 只依 [game] 建立玩家在 [phase] 階段的私人 prompt，不再讀取權威狀態。
     *
     * @param game 已讀到的對局。
     * @param playerId prompt 接收玩家識別碼。
     * @param phase 呼叫端預期的決策階段。
     * @return 對局正在等這位玩家做 [phase] 階段的決策時為 prompt，否則為 null。
     */
    fun create(game: Game, playerId: Uuid, phase: PlayerDecisionPhase): PlayerDecisionPromptDto? = resolve(game, playerId)?.takeIf { it.decision.phase == phase }?.prompt

    /**
     * 只依 [game] 建立目前決策的私人 prompt，並附上它所屬的決策與合法動作，不再讀取權威狀態。
     *
     * @param game 已讀到的對局。
     * @param playerId prompt 接收玩家識別碼。
     * @return prompt 與它所屬的決策。對局沒有在等這位玩家做決策時為 null。
     */
    internal fun resolve(game: Game, playerId: Uuid): ResolvedDecisionPrompt? {
        val gameId = game.id
        val identity = game.playerDecisionIdentity(playerId, actionContexts) ?: return null
        val phase = identity.phase
        val state = game.tableState
        val player = state.players.firstOrNull { it.id == playerId } ?: return null
        val module = moduleRegistry.getModule(state.config)
        val tileOrder = module.tileOrder
        val resolvedCandidates = candidateResolver.resolveActionCandidates(game, playerId) ?: return null
        val actions = resolvedCandidates.actions
        val reactedTile = state.reactedTile()
        val extensionTileIds = actions.flatMap { (it.action as? GameAction.Extension)?.value?.involvedTileIds.orEmpty() }
        val faces = visibilityPolicy.tileFacesFor(game, playerId, player.hand.standingTiles.map { it.id } + listOfNotNull(reactedTile?.id) + extensionTileIds)
        val pendingRuleDecision = game.pendingRuleDecision?.takeIf { playerId !in it.completedPlayerIds }
        val ruleDecisionInput = pendingRuleDecision?.inputSpecsByPlayerId?.get(playerId)
        val previewFaces = (ruleDecisionInput as? RuleDecisionInputSpec.SingleChoice)
            ?.let { choice -> visibilityPolicy.tileFacesFor(game, playerId, choice.previewTileIdsByOptionId.values.flatten()) }
            .orEmpty()
        val ruleDecision = pendingRuleDecision?.let { pending ->
            val knownFaces = faces + previewFaces
            ruleDecisionInput?.toPrompt(
                stepId = pending.stepId,
                handTileAssetKey = { tileId -> faces[tileId]?.takeIf { player.hand.tiles.any { it.id == tileId } }?.toAssetKey(tileAssetRegistry) },
                visibleTileAssetKey = { tileId -> previewFaces[tileId]?.toAssetKey(tileAssetRegistry) },
                tileDisplayOrder = compareBy(nullsLast(tileOrder)) { tileId: Uuid -> knownFaces[tileId]?.tile }.thenBy(Uuid::toString),
            )
        }
        val analyses = if (phase == PlayerDecisionPhase.OWN_TURN) {
            resolvedCandidates.discardAnalyses.map(analysisDtoMapper::toDto)
        } else {
            emptyList()
        }
        val trigger = state.triggerContext(playerId)
        val prompt = PlayerDecisionPromptDto(
            matchId = identity.matchId.toString(),
            ruleModuleId = resolvedCandidates.ruleModuleId,
            decisionKey = buildPlayerDecisionKey(
                gameId = gameId,
                playerId = playerId,
                decision = identity,
                ruleDecision = ruleDecision,
                actionIdentity = if (phase == PlayerDecisionPhase.OWN_TURN) actions.decisionIdentity() else null,
            ),
            actions = actions.map { candidate ->
                val setAsideTile = (candidate.action as? GameAction.Extension)?.let { module.tileSetAsideBy(player, it) }
                val preview = candidate.action.previewTiles(
                    hand = player.hand,
                    faces = faces,
                    tileOrder = tileOrder,
                    setAsideTileId = setAsideTile?.id,
                )
                val requirement = candidate.tileSelectionRequirement
                val selectionTiles = requirement?.let {
                    candidateResolver.listTileSelectionCandidates(game, playerId, candidate)
                }.orEmpty()
                val actionAnalyses = if (phase == PlayerDecisionPhase.OWN_TURN && requirement != null) {
                    candidate.discardAnalyses.map(analysisDtoMapper::toDto)
                } else {
                    emptyList()
                }
                PlayerDecisionActionDto(
                    token = candidate.token,
                    actionId = candidate.action.vocabularyActionId(),
                    referenceTileAssetKey = candidate.referenceTile?.toAssetKey(tileAssetRegistry),
                    previewTileAssetKeys = if (requirement == null) {
                        preview.tiles.map { it.toAssetKey(tileAssetRegistry) }
                    } else {
                        selectionTiles.map { it.tile.toAssetKey(tileAssetRegistry) }.distinct()
                    },
                    claimedTileIndex = preview.claimedTileIndex,
                    tileSelection = requirement?.let {
                        PlayerDecisionActionTileSelectionDto(
                            eligibleTileIds = selectionTiles.map { tile -> tile.tileId.toString() },
                            minCount = it.minCount,
                            maxCount = it.maxCount,
                            discardAnalyses = actionAnalyses,
                        )
                    },
                )
            },
            // 自己回合顯示剛摸到的牌，反應他家時顯示正在反應的那張牌。
            triggerTileAssetKey = when (phase) {
                PlayerDecisionPhase.OWN_TURN -> player.hand.lastDrawn?.let { faces[it.id] }?.toAssetKey(tileAssetRegistry)
                else -> reactedTile?.let { faces[it.id] }?.toAssetKey(tileAssetRegistry)
            },
            triggerPlayerId = trigger?.playerId?.toString(),
            triggerPlayerName = trigger?.playerId?.let { sourceId ->
                if (game.isAi(sourceId)) aiDisplayNames.resolve(game, sourceId) else null
            },
            triggerPlayerRelation = trigger?.relation,
            triggerActionId = trigger?.actionId,
            ruleDecision = ruleDecision,
            discardAnalyses = analyses,
            undiscardableTileIds = if (phase == PlayerDecisionPhase.OWN_TURN && pendingRuleDecision == null) {
                undiscardableTileIds(player.hand.standingTiles.map { it.id }, resolvedCandidates.discardableTileIds)
            } else {
                emptyList()
            },
        )
        return ResolvedDecisionPrompt(prompt = prompt, decision = identity, actions = actions)
    }
}

/**
 * 依同一次讀到的對局建立的 prompt。
 *
 * @property prompt 送給玩家的 prompt。
 * @property decision prompt 所屬的決策，也編進 [PlayerDecisionPromptDto.decisionKey]。
 * @property actions prompt 列出的合法動作。
 */
internal data class ResolvedDecisionPrompt(
    val prompt: PlayerDecisionPromptDto,
    val decision: PlayerDecisionIdentity,
    val actions: List<GameActionCandidate>,
)

/**
 * 依規則限制找出這一手不能打出的手牌。
 *
 * @param standingTileIds 玩家目前的立牌，包含剛摸到的牌。
 * @param discardableTileIds 規則允許打出的牌。沒有限制時為 null。
 * @return 不能打出的手牌 ID，依立牌順序排列。沒有限制時為空。
 */
internal fun undiscardableTileIds(standingTileIds: List<Uuid>, discardableTileIds: Set<Uuid>?): List<String> = if (discardableTileIds == null) emptyList() else standingTileIds.filterNot { it in discardableTileIds }.map(Uuid::toString)

/**
 * 組合不依同步時間變化的決策識別碼。決策（場次、局序、開局世代、種類與回應機會或自己回合的修訂）不同時一定不同。
 *
 * @param gameId 場地識別碼。
 * @param playerId prompt 接收玩家識別碼。
 * @param decision prompt 所屬的決策。
 * @param ruleDecision 目前受控的規則選擇輸入 prompt。
 * @param actionIdentity 目前合法動作候選的穩定識別片段。非自己回合時為 null。
 * @return 由上述狀態組成的穩定識別字串。
 */
internal fun buildPlayerDecisionKey(
    gameId: Uuid,
    playerId: Uuid,
    decision: PlayerDecisionIdentity,
    ruleDecision: RuleDecisionPromptDto?,
    actionIdentity: String?,
): String {
    val base = listOf(
        gameId,
        playerId,
        decision.matchId,
        decision.roundSerial,
        decision.openingGeneration,
        decision.phase,
        decision.occasionId,
        decision.ownTurnRevision,
        ruleDecision?.hashCode(),
    )
    return (base + listOfNotNull(actionIdentity?.let(::decisionIdentityFingerprint))).joinToString(":")
}

/**
 * 將候選清單壓成固定長度，避免決策識別碼隨手牌數量膨脹。
 *
 * @param identity 已排序的候選識別字串。
 * @return SHA-256 摘要的十六進位文字。
 */
private fun decisionIdentityFingerprint(identity: String): String = MessageDigest
    .getInstance("SHA-256")
    .digest(identity.encodeToByteArray())
    .toHexString()

/**
 * 將目前合法動作候選轉成不依物件實例或列表順序變化的識別片段。
 *
 * @receiver 目前可提交的完整候選集合。
 * @return 代表候選動作及其選牌限制的固定字串。候選內容相同時結果相同。
 */
internal fun List<GameActionCandidate>.decisionIdentity(): String = asSequence()
    .map { candidate ->
        listOf(
            "${candidate.token.length}:${candidate.token}",
            candidate.action.decisionIdentity(),
            candidate.tileSelectionRequirement?.let { requirement ->
                listOf(
                    requirement.eligibleTileIds.map(Uuid::toString).sorted().joinToString(","),
                    requirement.minCount.toString(),
                    requirement.maxCount.toString(),
                ).joinToString("/")
            },
        ).joinToString("#")
    }
    .sorted()
    .joinToString(";")

/**
 * 將動作轉成包含其實體牌識別碼的穩定字串。
 *
 * @receiver 目前可送出的動作。
 * @return 動作種類、擴充 ID 與相關牌張組成的識別字串。
 */
private fun GameAction.decisionIdentity(): String = when (this) {
    GameAction.Draw -> "draw"
    is GameAction.Discard -> "discard:$tileId"
    is GameAction.Chi -> "chi:$tileId:${withTiles.map(Uuid::toString).sorted().joinToString(",")}"
    is GameAction.Pon -> "pon:$tileId:${withTiles.map(Uuid::toString).sorted().joinToString(",")}"
    is GameAction.Kan -> "kan:${type.name.lowercase()}:$tileId:${withTiles.map(Uuid::toString).sorted().joinToString(",")}"
    is GameAction.Ron -> "ron:$tileId"
    GameAction.Tsumo -> "tsumo"
    GameAction.Pass -> "pass"
    is GameAction.ExhaustiveDraw -> "exhaustive_draw:${reason.id}"
    is GameAction.Extension -> "extension:${value.id}:${value.involvedTileIds.joinToString(",")}"
    GameAction.GameStarted -> "game_started"
    GameAction.RoundStarted -> "round_started"
    GameAction.MatchEnded -> "match_ended"
    is GameAction.DiceRolled -> "dice_rolled:$roll"
}

/**
 * 將受控 rule decision input 轉成不暴露其他玩家提交的私人 prompt。
 *
 * @param stepId 規則選擇步驟 ID。
 * @param handTileAssetKey 以牌張識別碼取得自己手牌可顯示素材 key 的函式，用於選牌。
 * @param visibleTileAssetKey 以牌張識別碼取得接收玩家看得到的素材 key 的函式，用於選項展示的牌。
 * @param tileDisplayOrder 選牌與選項展示的牌的排列順序，例如依規則的理牌順序。
 * @return 對應的私人規則選擇 prompt。
 */
internal fun RuleDecisionInputSpec.toPrompt(
    stepId: String,
    handTileAssetKey: (Uuid) -> String?,
    visibleTileAssetKey: (Uuid) -> String?,
    tileDisplayOrder: Comparator<Uuid>,
): RuleDecisionPromptDto = when (this) {
    RuleDecisionInputSpec.Confirmation -> RuleDecisionPromptDto.Confirmation(stepId)
    is RuleDecisionInputSpec.SingleChoice -> RuleDecisionPromptDto.SingleChoice(
        stepId = stepId,
        optionIds = optionIds,
        previewTileAssetKeysByOptionId = previewTileIdsByOptionId.mapValues { (_, tileIds) -> tileIds.sortedWith(tileDisplayOrder).mapNotNull(visibleTileAssetKey) },
        passOptionId = passOptionId,
    )
    is RuleDecisionInputSpec.TileSelection -> {
        val sortedTileIds = eligibleTileIds.sortedWith(tileDisplayOrder)
        RuleDecisionPromptDto.TileSelection(
            stepId = stepId,
            eligibleTileIds = sortedTileIds.map(Uuid::toString),
            eligibleTileAssetKeys = sortedTileIds.mapNotNull(handTileAssetKey),
            minCount = minCount,
            maxCount = maxCount,
            groupByTileId = groupByTileId.mapKeys { (tileId, _) -> tileId.toString() },
        )
    }
}

/**
 * 建立動作完成後的牌組預覽。
 *
 * - 每張牌都依動作帶的牌 ID 從 [faces] 查出。來源是自己的手牌（含剛摸到的牌）、正在反應的牌（他家的捨牌，或等待搶和的宣告牌），
 *   以及規則擴充動作用到的牌。牌面已依接收玩家的讀取權裁切，看不到牌面的牌不顯示。
 * - 規則擴充動作顯示它用到的牌 [ExtensionGameAction.involvedTileIds]，可以包含不在自己手上的牌，例如別家副露裡的牌。
 *   沒有用到特定的牌時，移出手牌的動作顯示規則回報要移出的 [setAsideTileId]，規則沒有回報時不顯示牌。不依觸發這次決策的牌去推測。
 * - 卡片預覽一律直立顯示，不套用鳴牌後的桌面朝向，玩家才能一眼看懂。
 * - 只有吃標出 [ActionTilePreview.claimedTileIndex]，因為三張牌數值不同，標出來才有意義。碰與槓的牌都一樣，不標記。
 *
 * @param hand 玩家目前的手牌。
 * @param faces 自己的手牌、正在回應的牌與規則擴充動作用到的牌經讀取權裁切後的牌面。
 * @param tileOrder 該規則的牌序。
 * @param setAsideTileId 規則指定要移出手牌的牌張。無指定時為 null。
 * @return 動作完成後的牌面預覽及必要時標示的鳴取牌索引。
 */
internal fun GameAction.previewTiles(
    hand: Hand,
    faces: Map<Uuid, TileFaceView>,
    tileOrder: TileOrder,
    setAsideTileId: Uuid?,
): ActionTilePreview {
    fun tile(id: Uuid): TileFaceView? = faces[id]
    return when (this) {
        is GameAction.Chi -> {
            val claimed = tile(tileId)
            val sorted = (withTiles + tileId).mapNotNull(::tile).sortedWith(compareBy(tileOrder) { it.tile })
            ActionTilePreview(sorted, claimedTileIndex = claimed?.let { sorted.indexOf(it) }?.takeIf { it >= 0 })
        }
        is GameAction.Pon -> ActionTilePreview((withTiles + tileId).mapNotNull(::tile))
        is GameAction.Kan -> ActionTilePreview((withTiles + tileId).mapNotNull(::tile))
        is GameAction.Ron -> ActionTilePreview(listOfNotNull(tile(tileId)))
        GameAction.Tsumo -> ActionTilePreview(listOfNotNull(hand.lastDrawn?.let { tile(it.id) }))
        is GameAction.ExhaustiveDraw -> ActionTilePreview(reason.previewTiles(hand).map(::TileFaceView))
        is GameAction.Extension -> ActionTilePreview(value.involvedTileIds.ifEmpty { listOfNotNull(setAsideTileId) }.mapNotNull(::tile))
        else -> ActionTilePreview(emptyList())
    }
}

/** 正在反應的那張牌：等待搶和的宣告牌，或等待反應的他家捨牌。不在反應階段時為 null。 */
private fun TableState.reactedTile(): IdentifiedTile? = pendingRobbingReaction?.robbedTile
    ?: pendingReaction?.let { pending ->
        players.firstNotNullOfOrNull { player -> player.discardPile.entries.firstOrNull { it.tile.id == pending.tileId }?.tile }
    }

/**
 * 操作 HUD 一組牌面，[claimedTileIndex] 只有吃才會給值。
 *
 * @property tiles 預覽牌面與外觀。
 * @property claimedTileIndex 吃牌時鳴取牌在預覽中的索引。其他動作為 null。
 */
internal data class ActionTilePreview(
    val tiles: List<TileFaceView>,
    val claimedTileIndex: Int? = null,
)

/**
 * 建立反應 HUD 的來源玩家、相對位置及動作語意。
 *
 * 相對位置沿用 [TableState.relativeDirectionOf]。觸發者是自己（[RelativeDirection.Self]）在反應情境不會
 * 發生，視為沒有觸發者。
 *
 * @param playerId prompt 接收玩家的識別碼。
 * @return 反應觸發者及其相對位置。目前沒有他家反應時為 null。
 */
private fun TableState.triggerContext(playerId: Uuid): TriggerContext? {
    val sourceId = pendingReaction?.discarderId ?: pendingRobbingReaction?.declarerId ?: return null
    val relation = when (relativeDirectionOf(playerId, sourceId)) {
        RelativeDirection.Left -> DecisionPlayerRelationDto.LEFT
        RelativeDirection.Across -> DecisionPlayerRelationDto.ACROSS
        RelativeDirection.Right -> DecisionPlayerRelationDto.RIGHT
        RelativeDirection.Self -> return null
    }
    return TriggerContext(
        playerId = sourceId,
        relation = relation,
        actionId = pendingRobbingReaction?.declaredAction?.vocabularyActionId() ?: BuiltInGameActionIds.DISCARD,
    )
}

/**
 * 一次他家反應的公開來源資訊。
 *
 * @property playerId 觸發反應的玩家識別碼。
 * @property relation 該玩家相對 prompt 接收者的位置。
 * @property actionId 觸發反應的動作識別碼。
 */
private data class TriggerContext(val playerId: Uuid, val relation: DecisionPlayerRelationDto, val actionId: String)
