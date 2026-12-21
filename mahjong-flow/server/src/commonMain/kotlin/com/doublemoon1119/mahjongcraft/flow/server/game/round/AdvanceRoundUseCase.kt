package com.doublemoon1119.mahjongcraft.flow.server.game.round

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResultPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundPlayerActivity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.game.service.OpeningWallStructure
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.api.settlement.v0.ScoreChanges
import com.doublemoon1119.mahjongcraft.flow.server.api.settlement.v0.SettlementExtrasResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.abortIfCurrent
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.MatchAbsenceSettings
import com.doublemoon1119.mahjongcraft.flow.server.game.random.RoundRandomnessSource
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.RuleFailureLedger
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withOwnedPresentationReservation
import com.doublemoon1119.mahjongcraft.flow.server.game.rulecall.contractCall
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionWindows
import com.doublemoon1119.mahjongcraft.flow.server.game.start.StartGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.step.isSameRoundAs
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.logic.component.table.platform.initializeRuleComponents
import com.doublemoon1119.mahjongcraft.logic.config.dealBatchSizes
import com.doublemoon1119.mahjongcraft.logic.module.SettlementExtrasOccasion
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInMatchEndReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionContext
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionDecision
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPhysicalLayout
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import com.doublemoon1119.mahjongcraft.logic.table.setup.platform.GameInitializer
import com.doublemoon1119.mahjongcraft.logic.tile.component.resolution.platform.publicFaceUpWallTileIds
import kotlinx.coroutines.CancellationException
import kotlin.uuid.Uuid

/**
 * 依規則的 Match progression 決定結束對局或推進到下一局的用例。
 *
 * 決定方式：
 *
 * - 只處理與讀到時同一局、掛著 [PendingGameTransition.AdvanceRound] 且沒有開著選擇視窗的對局。
 * - 呼叫前必須已有 [Game.roundCompletion]。
 * - 不讀取 `actionHistory` 猜測連莊，也不以固定局數自行判斷終局。
 * - 把結算後桌況、權威結果摘要與規則 comparator 產生的排行交給 `MatchProgressionPolicy`，驗證它的決策後才一次寫回終局或
 *   下一局。
 * - 規則決定繼續時，若連續無人主動操作的局數達到 [MatchAbsenceSettings.inactiveRoundLimit]，改為以
 *   `BuiltInMatchEndReasonIds.PLAYERS_INACTIVE` 結束這場。是否算無人主動操作見 [isInactiveRound]。
 * - 繼續時，摘要指定的下一局本場數（`RoundCompletionSummary.nextComboCountOverride`）取代照常計算的本場數。終局時不用。
 *
 * 終局時：
 *
 * - 把終局事實與完整 reason ID 寫回 [Game]，並記下 `isMatchOver`。`AiTurnDriver` 與 `ForcedAutoPlayDriver` 靠它跳過已結束的
 *   對局，否則牌山已空的桌況會被反覆摸牌、反覆觸發流局結算。
 * - 同一次寫回固定終局結果（[Game.matchResult]），名次與終局呈現使用同一份。
 * - 寫回被採用時，以採用後的對局建立終局呈現，在交易鎖釋放後排定（呼叫端取消也照常排定）。
 * - 終局結果依權威狀態登記的終局事實送出，不由這個用例送出。
 * - `GameFlowCoordinator` 在同一把轉移鎖內接著回房，所以終局呈現一定在回房之前排定；其他呼叫端沒有這個先後保證。
 * - 不開新的一局。`TableState` 只套用規則對結算額外項目的分配（見 `MahjongRuleModule.allocateSettlementExtras`），其餘維持
 *   呼叫前的樣子。
 * - 不處理房間清理。把場地從 Game 轉回 Room 由呼叫端接著呼叫 `ReturnToRoomUseCase`。
 *
 * @property gameRepository 權威對局數據倉庫。
 * @property moduleRegistry 麻將規則模組註冊中心，用於解析當前對局的規則模組。
 * @property handSortPreferenceStore 查詢玩家是否啟用自動整理手牌，見該類別 KDoc。
 * @property presentationPublisher 對局 in-process 呈現觸發器。
 * @property componentRegistry 正式開局與換局使用的組件建立及保留規格。
 * @property resolverRegistry 取得規則提供的局前選擇流程。新局在寫入的同一筆交易開啟局前選擇視窗。
 * @property abortGameHandler 換局時規則違反契約，以交易讀到的對局版本為條件中止它。
 * @property failurePolicy 判斷規則失敗能否回報為無法推進。取消與致命錯誤不得轉成一般錯誤。
 * @property roundRandomnessSource 新一局的亂數來源。
 * @property absenceSettings 連續幾局無人主動操作就結束這場的伺服器設定，見 [MatchAbsenceSettings]。
 * @property ids 規則選擇視窗識別碼的來源。
 */
class AdvanceRoundUseCase(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val handSortPreferenceStore: HandSortPreferenceStore,
    private val presentationPublisher: GamePresentationPublisher,
    private val componentRegistry: ComponentRegistry,
    private val resolverRegistry: RuleDecisionResolverRegistry,
    private val abortGameHandler: GameAbortHandler,
    private val failurePolicy: ExtensionFailurePolicy,
    private val roundRandomnessSource: RoundRandomnessSource = RoundRandomnessSource.SEEDED,
    private val absenceSettings: MatchAbsenceSettings,
    private val ids: IdSource = IdSource.RANDOM,
) {
    /**
     * 執行連莊/過莊、開下一局邏輯。
     *
     * - 新一局與它的局前選擇視窗在同一筆交易寫入，提交之前預備開局呈現。開局呈現由這筆寫入在交易鎖釋放後、返回之前排入
     *   （呼叫端在寫入之後被取消也照常排入），之後才釋放預備。
     * - 換局時規則違反契約：不寫入新局，只在權威對局的版本仍是交易讀到的版本時中止這一場，只處理一次。違反契約包括：
     *   - 本局沒有結算摘要，或摘要的分數與桌況不符。
     *   - 對局推進政策或換局計算丟出可隔離的失敗。
     *   - 開啟局前選擇視窗時規則違反契約。
     *
     * @param round 決定換局時讀到的對局，只用它的場地、場次、局序與開局世代辨認同一局。
     * @return 執行結果，成功時為 [AdvanceRoundResult]，失敗時為 [GameError]：
     *   - 規則違反契約並中止這一場時為 [GameError.MatchAborted]。
     *   - 對局不存在、已不是待換局的同一局，或規則違反契約而交易讀到的版本之後已有其他寫入時為 [GameError.GameNotFound]。
     */
    suspend operator fun invoke(round: Game): Outcome<AdvanceRoundResult, GameError> {
        val gameId = round.id
        val reservation = presentationPublisher.reserveOpening(gameId, round.matchId)
        try {
            return withOwnedPresentationReservation(gameId, reservation) { advanceReserved(round) }
        } finally {
            reservation.release()
        }
    }

    /**
     * 已預備開局呈現時執行連莊/過莊、開下一局。參數與結果見 [invoke]。
     *
     * @param round 決定換局時讀到的對局。
     * @return 執行結果。
     */
    private suspend fun advanceReserved(round: Game): Outcome<AdvanceRoundResult, GameError> {
        val gameId = round.id
        // 1. 以原子方式讀取桌況、計算連莊/過莊結果，連同局前選擇視窗一起寫回
        val ruleFailures = RuleFailureLedger.open()
        val outcome = try {
            ruleFailures.track {
                gameRepository.updateGame(
                    gameId = gameId,
                    history = { before, after, result ->
                        if (result is Outcome.Success && before != null && after != null) {
                            val completed = HistoryEventDraft(null, HistoryFact.RoundCompleted(checkNotNull(before.roundCompletion)))
                            val next = if (after.isMatchOver) {
                                HistoryEventDraft(
                                    actorPlayerId = null,
                                    fact = HistoryFact.MatchCompleted(
                                        reasonId = checkNotNull(after.matchEndReasonId),
                                        finalScoresByPlayerId = after.tableState.players.associate { it.id to it.score },
                                        finalRanksByPlayerId = checkNotNull(result.value.finalRankByPlayerId),
                                    ),
                                )
                            } else {
                                HistoryEventDraft(null, HistoryFact.RoundStarted(after.tableState))
                            }
                            listOf(completed, next) + if (after.isMatchOver) {
                                emptyList()
                            } else {
                                after.tableState.openingDiceRolls.map { roll -> HistoryEventDraft(roll.playerId, HistoryFact.DiceRolled(roll)) } +
                                    result.value.openingHistoryDrafts
                            }
                        } else {
                            emptyList<HistoryEventDraft>()
                        }
                    },
                    afterReleased = { adopted, result ->
                        when {
                            adopted == null || result !is Outcome.Success -> null
                            adopted.isMatchOver -> matchSettlement(adopted, result.value)
                            else -> openingPresentation(adopted, result.value)
                        }
                    },
                ) { game ->
                    val state = game?.tableState
                    val scheduled = game != null &&
                        game.isSameRoundAs(round) &&
                        game.pendingTransition == PendingGameTransition.AdvanceRound &&
                        game.pendingRuleDecision == null
                    when {
                        game == null || state == null || !scheduled -> game to Outcome.Error(GameError.GameNotFound(gameId))
                        else -> {
                            val module = moduleRegistry.getModule(state.config)
                            val completion = game.roundCompletion ?: throw invalidProgression("Missing round completion summary")
                            if (completion.settledScoresByPlayerId != state.players.associate { it.id to it.score }) {
                                throw invalidProgression("Round completion scores do not match table state")
                            }
                            val ruleDecision = try {
                                module.createMatchProgressionPolicy().decide(
                                    context = MatchProgressionContext(
                                        tableState = state,
                                        completion = completion,
                                        rankedPlayerIds = state.players.sortedWith(module.compareForMatchRanking()).map { it.id },
                                    ),
                                )
                            } catch (error: Throwable) {
                                if (error is CancellationException || !failurePolicy.isIsolatable(error)) throw error
                                throw invalidProgression("Match progression policy failed", error)
                            }

                            // 只用來和上限比較，停在可保存的最大值，不會繞回。
                            val inactiveRoundStreak = if (isInactiveRound(game)) (game.inactiveRoundStreak + 1).coerceAtMost(TableState.MAX_ROUND_COUNT) else 0
                            val inactiveRoundLimit = absenceSettings.inactiveRoundLimit
                            val decision = if (ruleDecision !is MatchProgressionDecision.EndMatch && inactiveRoundLimit > 0 && inactiveRoundStreak >= inactiveRoundLimit) {
                                MatchProgressionDecision.EndMatch(BuiltInMatchEndReasonIds.PLAYERS_INACTIVE)
                            } else {
                                ruleDecision
                            }

                            if (decision is MatchProgressionDecision.EndMatch) {
                                // 整場對局結束時，桌上還沒被收下的供託交給規則決定歸屬；候選者依最終排名排列，排名判準與
                                // 平台呈現終局排名時使用同一支 module.compareForMatchRanking()。
                                val extras = SettlementExtrasResolver.resolve(
                                    state = state,
                                    module = module,
                                    occasion = SettlementExtrasOccasion.MATCH_END,
                                    candidatePlayerIds = state.players.sortedWith(module.compareForMatchRanking()).map { it.id },
                                )
                                val finalState = state.copy(
                                    players = ScoreChanges.apply(ruleId = module.id, players = state.players, extras.scoreDeltas).players,
                                    components = extras.components,
                                )
                                // 終局名次在這裡算一次，牌譜、終局畫面與封存共用。
                                val finalRankByPlayerId = finalState.players.sortedWith(module.compareForMatchRanking())
                                    .mapIndexed { index, player -> player.id to index + 1 }
                                    .toMap()
                                val advanceOutcome = AdvanceRoundOutcome(
                                    result = AdvanceRoundResult(finalState, isMatchOver = true),
                                    finalRankByPlayerId = finalRankByPlayerId,
                                    matchSettlementRuleModuleId = module.id,
                                    wallStructure = null,
                                    initialPhysicalWallLayout = null,
                                    dealOrderHandTileIdsBySeatIndex = emptyMap(),
                                    seatOrderChanged = false,
                                )
                                // 對局已經結束：記下這個事實，讓 AiTurnDriver／ForcedAutoPlayDriver 之後都
                                // 跳過這場對局，不會對已經沒有牌可摸的桌況繼續重複嘗試、重複觸發流局結算。
                                game.copy(
                                    tableState = finalState,
                                    inactiveRoundStreak = inactiveRoundStreak,
                                    isMatchOver = true,
                                    pendingTransition = PendingGameTransition.ReturnToRoom,
                                    roundCompletion = null,
                                    deferredWinSettlements = emptyList(),
                                    roundAccounting = null,
                                    concludedWinSettlement = null,
                                    matchEndReasonId = decision.reasonId,
                                    matchResult = MatchResult(
                                        matchId = game.matchId,
                                        players = finalState.players
                                            .map { player ->
                                                MatchResultPlayer(
                                                    playerId = player.id,
                                                    isAi = game.isAi(player.id),
                                                    finalScore = player.score,
                                                    rank = finalRankByPlayerId.getValue(player.id),
                                                )
                                            }
                                            .sortedBy { it.rank },
                                    ),
                                ) to Outcome.Success(advanceOutcome)
                            } else {
                                val continuation = decision as MatchProgressionDecision.ContinueMatch
                                val (roundAdvancement, nextAutomaticControlRevision) = try {
                                    state.advanceRound(
                                        transition = continuation.transition,
                                        directive = completion.transitionDirective,
                                        seatOrder = continuation.seatOrder,
                                        comboCountOverride = completion.nextComboCountOverride,
                                    ) to
                                        game.nextAutomaticControlRevision()
                                } catch (error: Throwable) {
                                    if (error is CancellationException || !failurePolicy.isIsolatable(error)) throw error
                                    throw invalidProgression("Round advancement failed", error)
                                }
                                val randomness = roundRandomnessSource.roundRandomness(game.matchSeed, roundAdvancement.roundSerial)
                                val initializationResult = GameInitializer.startNextRound(
                                    gameId = gameId,
                                    roundAdvancement = roundAdvancement,
                                    module = module,
                                    randomness = randomness,
                                ).initializeRuleComponents(
                                    ruleModuleId = module.id,
                                    registry = componentRegistry,
                                    random = randomness.components,
                                    previousTableState = state,
                                )
                                val dealtState = initializationResult.tableState
                                // 發牌順序（哪張牌在哪一批發出），只提供給呈現使用，不是實際寫回權威狀態的手牌
                                // 順序——實際寫回的是下面整理過的 organizedState，理由同 StartGameUseCase。
                                val dealOrderHandTileIdsBySeatIndex = dealtState.players.withIndex().associate { (seatIndex, player) ->
                                    seatIndex to player.hand.tiles.map { tile -> tile.id }
                                }
                                val organizedPlayers = dealtState.players.map { player ->
                                    if (handSortPreferenceStore.isEnabled(player.id)) {
                                        player.copy(hand = player.hand.organize(module.tileOrder))
                                    } else {
                                        player
                                    }
                                }
                                val newState = dealtState.copy(players = organizedPlayers)
                                val advanceOutcome = AdvanceRoundOutcome(
                                    result = AdvanceRoundResult(newState, isMatchOver = false),
                                    wallStructure = initializationResult.wallStructure,
                                    initialPhysicalWallLayout = initializationResult.initialPhysicalWallLayout,
                                    dealOrderHandTileIdsBySeatIndex = dealOrderHandTileIdsBySeatIndex,
                                    seatOrderChanged = newState.players.map { it.id } != state.players.map { it.id },
                                )
                                val nextRound = game.copy(
                                    tableState = newState,
                                    enabledAutomaticControlIdsByPlayerId = emptyMap(),
                                    automaticControlRevision = nextAutomaticControlRevision,
                                    roundActivity = RoundPlayerActivity(),
                                    inactiveRoundStreak = inactiveRoundStreak,
                                    pendingTransition = null,
                                    roundCompletion = null,
                                    deferredWinSettlements = emptyList(),
                                    roundAccounting = null,
                                    concludedWinSettlement = null,
                                    matchEndReasonId = null,
                                )
                                // 規則違反契約時例外離開交易，不寫入新局。
                                val opened = RuleDecisionWindows.open(nextRound, RuleDecisionTiming.ROUND_START, module, resolverRegistry, ids)
                                // 開局就公開的牌牆牌在交易內算好；查詢會呼叫擴充，失敗時以規則執行失敗中止。
                                val publicFaceUpWallTileIds = if (initializationResult.initialPhysicalWallLayout == null) {
                                    emptySet()
                                } else {
                                    failurePolicy.contractCall(GameAbortReasonIds.RULE_EXECUTION_FAILED, { "Opening public wall tiles failed" }) {
                                        module.publicFaceUpWallTileIds(newState, componentRegistry).toSet()
                                    }
                                }
                                opened.game to Outcome.Success(
                                    value = advanceOutcome.copy(
                                        openingHistoryDrafts = opened.historyDrafts,
                                        openingGeneration = opened.game.openingGeneration,
                                        publicFaceUpWallTileIds = publicFaceUpWallTileIds,
                                        dealBatchSizes = newState.config.dealBatchSizes(),
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        } catch (violation: RuleContractViolationException) {
            val evidence = ruleFailures.claim(violation, gameId) ?: throw violation
            val aborted = abortGameHandler.abortIfCurrent(evidence, violation.reasonId, violation)
            return Outcome.Error(if (aborted) GameError.MatchAborted(gameId, violation.reasonId) else GameError.GameNotFound(gameId))
        }

        if (outcome is Outcome.Error) return outcome
        return Outcome.Success((outcome as Outcome.Success).value.result)
    }

    /**
     * [AdvanceRoundUseCase] 的執行結果。
     *
     * @property tableState 套用後的桌況——整場對局已結束時，除了「桌上未被收下的供託依規則分配」
     *           這個結算之外維持呼叫前的桌況不變（不會開新的一局）。否則為已經開始下一局的新桌況。
     * @property isMatchOver 整場對局是否已依規則的 progression policy 結束。
     */
    data class AdvanceRoundResult(val tableState: TableState, val isMatchOver: Boolean)

    /**
     * 換局無法依規則推進的契約違反。
     *
     * @param diagnostic 僅供伺服器診斷的說明。
     * @param cause 引起違反的例外。不是由例外引起時為 null。
     * @return 以 [GameAbortReasonIds.INVALID_PROGRESSION] 為原因的契約違反。
     */
    private fun invalidProgression(diagnostic: String, cause: Throwable? = null) = RuleContractViolationException(reasonId = GameAbortReasonIds.INVALID_PROGRESSION, diagnostic = diagnostic, cause = cause)

    /**
     * 以採用後的新局建立排入開局呈現的動作。在交易內建立，交易鎖釋放後執行。
     *
     * - 局間換位時先讓玩家移到新座位，再擺下一局的牌與桌上物件。
     * - 牌牆先建、骰子後擲，理由同 [StartGameUseCase]，不能對調順序。規則不砌實體牌牆時牌牆為 null，仍排入牌牆步驟，
     *   讓平台在換位之後清除既有的牌張呈現。
     * - 發牌用整理後的最終立牌與另外保存的發牌順序。
     *
     * @param adopted 採用後的對局，取它的場地與場次。
     * @param outcome 開新局的寫入結果。
     * @return 排入開局呈現的動作。
     */
    private fun openingPresentation(adopted: Game, outcome: AdvanceRoundOutcome): () -> Unit {
        val gameId = adopted.id
        val matchId = adopted.matchId
        val newState = outcome.result.tableState
        val openingGeneration = checkNotNull(outcome.openingGeneration)
        val newDealerId = newState.dealerPlayerId
        val wall = outcome.initialPhysicalWallLayout?.let { layout ->
            OpeningWallStructure(assemblyStructure = requireNotNull(outcome.wallStructure), layout = layout)
        }
        val openingDiceCounts = newState.openingDiceRolls.map { it.dice.values.size }
        return {
            if (outcome.seatOrderChanged) {
                presentationPublisher.publishSeatOrderChanged(gameId, matchId, openingGeneration, newState.roundSerial, newState.players.map { it.id })
            }
            presentationPublisher.publishWallStructure(
                gameId = gameId,
                matchId = matchId,
                openingGeneration = openingGeneration,
                roundSerial = newState.roundSerial,
                wall = wall,
                dealerSeatIndex = newState.players.indexOfFirst { player -> player.id == newDealerId },
                reservedWallTileIds = if (wall == null) emptySet() else newState.reservedWallTiles.map { tile -> tile.id }.toSet(),
                openingDiceCounts = openingDiceCounts,
                revealedTileIds = outcome.publicFaceUpWallTileIds,
            )
            if (newState.openingDiceRolls.isNotEmpty()) {
                presentationPublisher.publishOpeningRolls(
                    gameId = gameId,
                    matchId = matchId,
                    openingGeneration = openingGeneration,
                    roundSerial = newState.roundSerial,
                    rolls = newState.openingDiceRolls,
                )
            }
            presentationPublisher.publishInitialDeal(
                gameId = gameId,
                matchId = matchId,
                openingGeneration = openingGeneration,
                tableState = newState,
                handTileIdsBySeatIndex = outcome.dealOrderHandTileIdsBySeatIndex,
                dealBatchSizes = outcome.dealBatchSizes,
                openingDiceCounts = openingDiceCounts,
            )
        }
    }

    /**
     * 以採用後的已結束對局建立排定終局呈現的動作。在交易內建立，交易鎖釋放後執行。
     *
     * @param adopted 採用後的對局。
     * @param outcome 結束這場的寫入結果。
     * @return 排定終局呈現的動作。
     */
    private fun matchSettlement(adopted: Game, outcome: AdvanceRoundOutcome): () -> Unit {
        val request = MatchSettlementPresentationRequest.of(adopted, checkNotNull(outcome.matchSettlementRuleModuleId))
        return { presentationPublisher.publishMatchSettlement(gameId = adopted.id, matchId = adopted.matchId, request = request) }
    }

    /**
     * [invoke] 內部使用的中介結果，把呈現層需要的牌牆結構資料，跟對外公開的
     * [AdvanceRoundResult] 分開夾帶，避免污染既有呼叫端（例如 `GameFlowCoordinator`）只關心的
     * 對外回傳形狀。[dealOrderHandTileIdsBySeatIndex] 是發牌順序，在
     * [result] 的手牌已經被整理過之後就無法再從它反推出來，理由同 `StartGameUseCase` KDoc。整場對局
     * 已結束（沒有開新的一局）時固定為空 map，不會被用到。
     *
     * @property result 對呼叫端回傳的回合推進結果。
     * @property finalRankByPlayerId 整場結束時規則算出的最終名次，牌譜與終局畫面共用。沒有結束時為 null。
     * @property matchSettlementRuleModuleId 整場結束時結算這一場的規則模組。沒有結束時為 null。
     * @property wallStructure 新局的牌牆位置。沒有開新局時為 null。
     * @property initialPhysicalWallLayout 新局開始時的實體牌牆排列。沒有開新局時為 null。
     * @property dealOrderHandTileIdsBySeatIndex 按座位索引的發牌順序牌識別碼。沒有開新局時為空 map。
     * @property seatOrderChanged 新局是否因局間換位而改變座位順序。沒有開新局時為 false。
     * @property openingHistoryDrafts 新局開啟局前選擇視窗的事實。沒有開窗或沒有開新局時為空。
     * @property openingGeneration 寫入的新局所屬的開局世代。沒有開新局時為 null。
     * @property publicFaceUpWallTileIds 新局牌牆建立當下就公開且正面朝上的牌。沒有開新局或沒有實體牌牆時為空集合。
     * @property dealBatchSizes 新局發牌每一批的張數，在交易內算好。沒有開新局時為空。
     */
    private data class AdvanceRoundOutcome(
        val result: AdvanceRoundResult,
        val finalRankByPlayerId: Map<Uuid, Int>? = null,
        val matchSettlementRuleModuleId: String? = null,
        val wallStructure: Map<Uuid, TileWallPosition>?,
        val initialPhysicalWallLayout: TileWallPhysicalLayout?,
        val dealOrderHandTileIdsBySeatIndex: Map<Int, List<Uuid>>,
        val seatOrderChanged: Boolean,
        val openingHistoryDrafts: List<HistoryEventDraft> = emptyList(),
        val openingGeneration: Long? = null,
        val publicFaceUpWallTileIds: Set<Uuid> = emptySet(),
        val dealBatchSizes: List<Int> = emptyList(),
    )

    /**
     * 剛結束的這一局是否算「無人主動操作」，見 [RoundPlayerActivity.isInactive]。
     *
     * - 有 AI 座位時不算，AI 會讓對局繼續前進。
     * - 基本思考時間為 0 時不算，保留時間用完後玩家來不及主動操作，不代表已經離開。
     *
     * @param game 本局結算後的對局。
     * @return 這一局所有真人都只有逾時代打時為 true。
     */
    private fun isInactiveRound(game: Game): Boolean = game.aiPlayerIds.isEmpty() &&
        game.flowConfig.timeControl.base.isPositive() &&
        game.roundActivity.isInactive(game.humanPlayerIds)
}
