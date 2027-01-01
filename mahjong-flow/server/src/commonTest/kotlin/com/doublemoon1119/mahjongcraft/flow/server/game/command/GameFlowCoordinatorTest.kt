package com.doublemoon1119.mahjongcraft.flow.server.game.command

import com.doublemoon1119.mahjongcraft.ai.ExtensionGameActionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.RandomAiStrategy
import com.doublemoon1119.mahjongcraft.ai.RegisteredAiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.RuleDecisionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategy
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiContext
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.ai.registerBuiltInAiStrategies
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.RoundCompletedEvent
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.RoundCompletionKind
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.RoundSettledEvent
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.RoundSettlementKind
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinCelebrationCueResolver
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinCelebrationCueResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.event.platform.GameEventProjector
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ConcludedWinBasis
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ContinuingWinSettlementDetail
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawHandDisclosure
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExtensionGameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ResolvedRoundOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundDecisionBasis
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundOutcomePresentationClassification
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundPlayerActivity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionWinOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundContinuationContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.BuiltInRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.game.service.PresentationReservation
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueFailureReporter
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistryImpl
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ContinuingWinTileAreaProvider
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ExtensionActionState
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ExtensionGameCommandContext
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ExtensionGameCommandHandler
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ExtensionGameCommandHandlerDefinition
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.PostReactionRoundOutcomeResolver
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionWin
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.WinRoundContinuationResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.abortDiagnostic
import com.doublemoon1119.mahjongcraft.flow.server.game.action.ExtensionGameActionCommandFactoryRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.action.GameActionCommandMapper
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiTurnDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomatedRoundOutcome
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomaticDecisionDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomaticGameCommandResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.ForcedAutoPlayDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.RuleDecisionAiDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionCredential
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.currentRoundConclusionClaimScope
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.AutomaticDecisionEvaluator
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.EndContinuationPresentationWaitUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GetLegalActionsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.playerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.withInterruptedBase
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.MatchAbsenceSettings
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflineMatchPause
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.PlayerPresence
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.ExhaustiveDrawSettlementPresentationService
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.RuleDecisionWinPresentationStager
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.reaction.RespondToDiscardUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.reaction.RespondToRobbingUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.CommandWriteGuard
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.CommandWriteRejection
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ExpectedGameScope
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.RuleFailureLedger
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VenueUnavailableHeldException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VenueWorkSupersededException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.attributeToRule
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.expectedMatchScopeFor
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.getGameVersioned
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.readGame
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.game.round.AdvanceRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.ConcludeRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.DeclareExhaustiveDrawUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.ForceEndRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.ForcedRoundEndResult
import com.doublemoon1119.mahjongcraft.flow.server.game.round.PostReactionRoundOutcomeResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.round.ResolvePostReactionRoundOutcomeUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.RoundConclusionFollowUp
import com.doublemoon1119.mahjongcraft.flow.server.game.round.ScheduleRoundConclusionStepUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.round.testWinSettlement
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.AdvanceAutomaticRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.BeginRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.SubmitRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.start.ReturnToRoomHold
import com.doublemoon1119.mahjongcraft.flow.server.game.start.ReturnToRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.start.RoundStartUntimedResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.start.singleResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.step.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.step.isSameRoundAs
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueCommitReceipt
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteKind
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.collectingCommitReceipts
import com.doublemoon1119.mahjongcraft.format.persistence.state.AuthoritativeStatePersistenceCodec
import com.doublemoon1119.mahjongcraft.logic.base.ExtensionGameAction
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInAutomaticControlIds
import com.doublemoon1119.mahjongcraft.logic.module.ExhaustiveDrawSettlementResult
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.WinSettlementResult
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInPlayerComponents
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndValue
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.PendingRobbingReaction
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.rules.riichi.extension.RiichiMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RIICHI_PULL_NORTH_GAME_ACTION
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiDeclarationComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.testing.bundledComponentValidator
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledExtensionGameCommandExecutor
import com.doublemoon1119.mahjongcraft.rules.testing.bundledGameActionRouter
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledWinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.failOnSkippedHistoryEvent
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.WinPresentationSegment
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import com.doublemoon1119.mahjongcraft.testing.flow.server.game.abort.RecordingGameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.testing.flow.server.observer.RecordingObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeDiscardPile
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * [GameFlowCoordinator] 的單元測試類別。
 *
 * 驗證流局與和牌後的流程銜接、繼續本局的和牌呈現要求、自動操作、決策計時與 AI 決策的條件式提交，
 * 並確認一般操作及錯誤不會誤觸發換局。
 */
class GameFlowCoordinatorTest {

    /** 各測試使用的對局識別碼。 */
    private val gameId = Uuid.random()

    /**
     * 協調者與它依賴的流程服務。
     *
     * @param winRoundContinuationResolverRegistry 胡牌後是否繼續本局的解析器。
     * @param extraStrategies 另外登記的 AI 策略，以策略 key 索引。
     * @param ruleDecisionResolvers 規則選擇的解析器。預設沒有任何規則選擇。
     * @param extraCommandHandlers 另外登記擴充命令 handler 的方式。
     * @param ruleModuleDecorator 覆寫測試日麻模組的行為。未提供時使用內建規則註冊。
     * @param postReactionResolvers 反應完成後判定規則專屬結果的解析器。
     * @param failurePolicy 判斷擴充與 AI 策略失敗能否隔離的規則。
     * @param busyGate 取代 [presentationBusyGate] 給協調器與決策計時使用的呈現忙碌查詢。
     * @param abortFailure 中止提交後由中止處理丟出的失敗，模擬中止收尾故障。
     * @param playerPresence 玩家在線狀態。未提供時不因離線暫停。
     * @param beforeAbort 中止處理比對對局之前執行，可模擬比對前的其他寫入。
     * @param aiSnapshotFailure AI 擷取的可見性投影丟出的失敗。為 null 時照常投影。
     * @param winCelebrationCueResolverRegistry 自摸、榮和與搶槓解析額外展示理由的註冊中心。
     * @param onCommandResultNotAdopted 記下未採用的命令結果後執行的動作，可模擬回報器失敗。
     * @param gameplayAdmission 是否准許遊戲推進。
     * @property gameRepo 保存測試對局與已提交事實的資料倉庫。
     * @property moduleRegistry 內建規則註冊中心。
     * @property handSortPreferenceStore 玩家手牌排序偏好的記憶體儲存。
     * @property postActionExhaustiveDrawResolverRegistry 動作後途中流局解析器註冊中心。
     * @property winSettlementDetailResolverRegistry 和牌明細解析器註冊中心。
     * @property presentationPublisher 記錄呈現要求的發布替身。
     * @property winPresentationHandoff 暫存待發布和牌要求的元件。
     * @property presentationBusyGate 可控制忙碌狀態的呈現替身。
     * @property diagnostics 記錄收尾失敗與未採用命令結果的回報器。
     * @property extensionCommandExecutor 執行擴充命令的元件。
     * @property router 將命令分派給正式用例的路由。
     * @property getLegalActionsUseCase 查詢合法動作的用例。
     * @property aiStrategyRegistry 內建與測試策略的註冊中心。
     * @property aiTurnDriver 解析下一個 AI 命令的元件。
     * @property clock 可手動設定時間的測試時鐘。
     * @property decisionTimerManager 管理決策剩餘時間的元件。
     * @property venueSynchronizer 記下決策計時校正後場地同步請求的同步服務。
     * @property decisionAvailabilityService 依呈現與在線狀態暫停或恢復決策計時的元件。
     * @property adoptedHumanCommands 協調器回報的被採用真人命令，依回報順序。
     * @property coordinator 受測流程協調器。
     */
    private class Fixtures(
        winRoundContinuationResolverRegistry: WinRoundContinuationResolverRegistry = WinRoundContinuationResolverRegistry().apply { freeze() },
        extraStrategies: Map<String, MahjongAiStrategy> = emptyMap(),
        ruleDecisionResolvers: RuleDecisionResolverRegistry = RuleDecisionResolverRegistry().apply { freeze() },
        extraCommandHandlers: (ExtensionGameCommandExecutorRegistry) -> Unit = {},
        ruleModuleDecorator: ((RiichiRuleModule) -> MahjongRuleModule<RiichiRuleConfig>)? = null,
        postReactionResolvers: PostReactionRoundOutcomeResolverRegistry = PostReactionRoundOutcomeResolverRegistry().apply { freeze() },
        failurePolicy: ExtensionFailurePolicy = ExtensionFailurePolicy.Default,
        busyGate: GamePresentationBusyGate? = null,
        abortFailure: Throwable? = null,
        playerPresence: PlayerPresence? = null,
        beforeAbort: suspend () -> Unit = {},
        aiSnapshotFailure: Throwable? = null,
        winCelebrationCueResolverRegistry: WinCelebrationCueResolverRegistry = bundledWinCelebrationCueResolverRegistry(),
        onCommandResultNotAdopted: (RecordingGameFailureDiagnosticsReporter.CommandResultNotAdopted) -> Unit = {},
        gameplayAdmission: GameplayAdmission = GameplayAdmission.ALWAYS,
    ) {
        /**
         * 驗證各交易產生的事件中只有一次指定種類的結算。
         *
         * @param kind 預期的結算種類。
         */
        fun assertSingleSettlement(kind: RoundSettlementKind) {
            assertEquals(listOf(kind), settlementKinds())
        }

        /** 驗證各交易產生的事件中沒有結算。 */
        fun assertNoSettlement() {
            assertEquals(emptyList(), settlementKinds())
        }

        /**
         * 各交易產生的事件中的結算種類。
         *
         * @return 依提交順序排列的結算種類。
         */
        private fun settlementKinds(): List<RoundSettlementKind> = settledEvents().map { it.kind }

        /**
         * 各交易產生的事件中的本局結算。
         *
         * @return 依提交順序排列的本局結算。
         */
        fun settledEvents(): List<RoundSettledEvent> {
            val projector = GameEventProjector(moduleRegistry)
            return gameRepo.committedFacts.flatMap(projector::project).filterIsInstance<RoundSettledEvent>()
        }

        val gameRepo = FakeGameRepository()
        val moduleRegistry = MahjongModuleRegistryImpl().apply {
            if (ruleModuleDecorator == null) {
                registerBundledRuleModules(this)
            } else {
                register(
                    definition = MahjongModuleDefinition(RiichiRuleConfig::class, "test:coordinator-rule") { config, id ->
                        ruleModuleDecorator(RiichiRuleModule(id, config))
                    },
                )
            }
        }
        val handSortPreferenceStore = HandSortPreferenceStore()
        val postActionExhaustiveDrawResolverRegistry = PostActionExhaustiveDrawResolverRegistry().apply {
            RiichiMahjongExtension.registerPostActionExhaustiveDrawResolvers(this)
            freeze()
        }
        val winSettlementDetailResolverRegistry = WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE).apply {
            RiichiMahjongExtension.registerWinSettlementDetailResolvers(this)
            freeze()
        }
        val presentationPublisher = FakeGamePresentationPublisher()
        val winPresentationHandoff = WinPresentationHandoff()
        val presentationBusyGate = FakeGamePresentationBusyGate()
        val extensionCommandExecutor = bundledExtensionGameCommandExecutor(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            presentationPublisher = presentationPublisher,
            handSortPreferenceStore = handSortPreferenceStore,
            postActionExhaustiveDrawResolverRegistry = postActionExhaustiveDrawResolverRegistry,
            registerHandlers = { registry ->
                RiichiMahjongExtension.registerGameCommandHandlers(registry)
                extraCommandHandlers(registry)
            },
        )
        val router = bundledGameActionRouter(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            presentationPublisher = presentationPublisher,
            handSortPreferenceStore = handSortPreferenceStore,
            winPresentationHandoff = winPresentationHandoff,
            winSettlementDetailResolverRegistry = winSettlementDetailResolverRegistry,
            postActionExhaustiveDrawResolverRegistry = postActionExhaustiveDrawResolverRegistry,
            extensionCommandExecutor = extensionCommandExecutor,
            submitRuleDecisionUseCase = SubmitRuleDecisionUseCase(
                gameRepository = gameRepo,
                moduleRegistry = moduleRegistry,
                resolverRegistry = ruleDecisionResolvers,
                presentationPublisher = presentationPublisher,
                winPresentationStager = RuleDecisionWinPresentationStager(winPresentationHandoff, winSettlementDetailResolverRegistry),
                handSortPreferenceStore = handSortPreferenceStore,
            ),
            ruleDecisionResolverRegistry = ruleDecisionResolvers,
            winCelebrationCueResolverRegistry = winCelebrationCueResolverRegistry,
        )
        val getLegalActionsUseCase = GetLegalActionsUseCase(gameRepo, moduleRegistry)
        val aiStrategyServices = RegisteredAiStrategyServices(
            moduleRegistry = moduleRegistry,
            extensionActionRegistry = ExtensionGameActionAiRegistry(moduleRegistry),
            opponentModelRegistry = OpponentModelRegistry().apply { RiichiMahjongExtension.registerOpponentModels(this) },
            ruleDecisionAiRegistry = RuleDecisionAiRegistry(),
        )
        val aiStrategyRegistry = MahjongAiStrategyRegistryImpl(defaultKey = RandomAiStrategy.KEY, services = aiStrategyServices).apply {
            registerBuiltInAiStrategies(this)
            extraStrategies.forEach { (key, strategy) ->
                register(MahjongAiStrategyDefinition(key) { strategy })
            }
        }
        val aiTurnDriver = AiTurnDriver(
            getLegalActionsUseCase = getLegalActionsUseCase,
            aiStrategyRegistry = aiStrategyRegistry,
            visibilityPolicy = aiVisibilityPolicy(moduleRegistry, aiSnapshotFailure),
            moduleRegistry = moduleRegistry,
            decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default),
            commandResolver = AutomaticGameCommandResolver(moduleRegistry),
        )
        val automaticDecisionEvaluator = AutomaticDecisionEvaluator(
            moduleRegistry = moduleRegistry,
            visibilityPolicy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
            actionContextResolver = PlayerActionContextResolver(),
        )
        val clock = MutableMonotonicClock()
        val decisionTimerManager = GameDecisionTimerManager(
            gameRepository = gameRepo,
            authorityResolver = GameDecisionAuthorityResolver(automaticDecisionEvaluator = automaticDecisionEvaluator),
            timerFactory = PlayerDecisionTimerFactory(clock),
            clock = clock,
        )
        val venueSynchronizer = RecordingObserverVenueSynchronizer()

        /** 離線暫停。未提供玩家在線狀態時為 null。 */
        val offlinePause = playerPresence?.let { OfflineMatchPause(gameRepo, it, clock) }
        val decisionAvailabilityService = GameDecisionAvailabilityService(
            busyGate = busyGate ?: presentationBusyGate,
            timerManager = decisionTimerManager,
            synchronizer = venueSynchronizer,
            offlinePause = offlinePause,
        )
        var abortReason: String? = null
        var abortDiagnostic: String? = null
        var abortedGame: Game? = null
        var abortCount = 0
        val abortGameHandler = GameAbortHandler { expectedGame, reasonId, diagnostic ->
            abortCount++
            beforeAbort()
            val current = gameRepo.getGame(expectedGame.id)
            if (current != expectedGame) {
                false
            } else {
                abortReason = reasonId
                abortDiagnostic = diagnostic
                abortedGame = expectedGame
                gameRepo.removeTableState(expectedGame.id)
                abortFailure?.let { throw it }
                true
            }
        }
        val diagnostics = RecordingGameFailureDiagnosticsReporter(onCommandResultNotAdopted = onCommandResultNotAdopted)
        val beginRuleDecisionUseCase = BeginRuleDecisionUseCase(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            resolverRegistry = ruleDecisionResolvers,
            abortGameHandler = abortGameHandler,
        )
        val roundConclusionClaims = RoundConclusionClaims()
        val adoptedHumanCommands = mutableListOf<AdoptedHumanCommand>()
        val coordinator = GameFlowCoordinator(
            gameplayAdmission = gameplayAdmission,
            humanCommandObserver = { adopted -> adoptedHumanCommands += adopted },
            claims = roundConclusionClaims,
            returnToRoomHold = ReturnToRoomHold.NONE,
            failurePolicy = failurePolicy,
            gameActionRouter = router,
            gameRepository = gameRepo,
            roundConclusionFollowUp = RoundConclusionFollowUp(
                gameRepository = gameRepo,
                declareExhaustiveDrawUseCase = DeclareExhaustiveDrawUseCase(
                    gameRepository = gameRepo,
                    moduleRegistry = moduleRegistry,
                    abortGameHandler = abortGameHandler,
                    failurePolicy = failurePolicy,
                ),
                resolvePostReactionRoundOutcomeUseCase = ResolvePostReactionRoundOutcomeUseCase(
                    gameRepository = gameRepo,
                    moduleRegistry = moduleRegistry,
                    resolverRegistry = postReactionResolvers,
                    winSettlementDetailResolverRegistry = winSettlementDetailResolverRegistry,
                    abortGameHandler = abortGameHandler,
                    failurePolicy = failurePolicy,
                ),
                beginRuleDecisionUseCase = beginRuleDecisionUseCase,
                scheduleRoundConclusionStepUseCase = ScheduleRoundConclusionStepUseCase(
                    gameRepository = gameRepo,
                    moduleRegistry = moduleRegistry,
                    resolverRegistry = ruleDecisionResolvers,
                    abortGameHandler = abortGameHandler,
                    failurePolicy = ExtensionFailurePolicy.Default,
                ),
                concludeRoundUseCase = ConcludeRoundUseCase(
                    gameRepository = gameRepo,
                    moduleRegistry = moduleRegistry,
                    resolution = winRoundContinuationResolverRegistry,
                    ruleDecisionResolverRegistry = ruleDecisionResolvers,
                    handSortPreferenceStore = handSortPreferenceStore,
                    componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
                    abortGameHandler = abortGameHandler,
                ),
                endContinuationPresentationWaitUseCase = EndContinuationPresentationWaitUseCase(
                    gameRepository = gameRepo,
                    timerManager = decisionTimerManager,
                    presentationPublisher = presentationPublisher,
                ),
                exhaustiveDrawSettlementPresentationService = ExhaustiveDrawSettlementPresentationService(presentationPublisher, moduleRegistry),
                winPresentationHandoff = winPresentationHandoff,
                presentationPublisher = presentationPublisher,
                diagnostics = diagnostics,
                failurePolicy = ExtensionFailurePolicy.Default,
            ),
            advanceRoundUseCase = AdvanceRoundUseCase(
                gameRepository = gameRepo,
                moduleRegistry = moduleRegistry,
                handSortPreferenceStore = handSortPreferenceStore,
                presentationPublisher = presentationPublisher,
                componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
                resolverRegistry = ruleDecisionResolvers,
                abortGameHandler = abortGameHandler,
                absenceSettings = MatchAbsenceSettings.DISABLED,
                failurePolicy = ExtensionFailurePolicy.Default,
            ),
            // FakeGameRepository 是獨立於 AuthoritativeStateStore 的測試替身，這裡的 ReturnToRoomUseCase
            // 因此接不到同一份對局資料，對本檔案的測試而言只是滿足建構子的無害 no-op；真的驗證
            // Game → Room 轉移的整合測試見 ReturnToRoomUseCaseTest／MahjongAutoDrawServiceTest 那種
            // 共用真正 AuthoritativeStateStore 的 Fixtures 寫法。
            returnToRoomUseCase = ReturnToRoomUseCase(
                authoritativeStateStore = AuthoritativeStateStore(),
                presentationPublisher = presentationPublisher,
                diagnostics = GameFailureDiagnosticsReporter.NONE,
                failurePolicy = ExtensionFailurePolicy.Default,
            ),
            aiTurnDriver = aiTurnDriver,
            forcedAutoPlayDriver = ForcedAutoPlayDriver(AutomaticGameCommandResolver(moduleRegistry)),
            decisionAvailabilityService = decisionAvailabilityService,
            presentationBusyGate = busyGate ?: presentationBusyGate,
            abortGameUseCase = abortGameHandler,
            automaticCommandResolver = AutomaticGameCommandResolver(moduleRegistry),
            diagnostics = diagnostics,
            ruleDecisionAiDriver = RuleDecisionAiDriver(
                moduleRegistry = moduleRegistry,
                resolverRegistry = ruleDecisionResolvers,
                aiStrategyRegistry = aiStrategyRegistry,
                visibilityPolicy = aiVisibilityPolicy(moduleRegistry, aiSnapshotFailure),
                decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default),
            ),
            advanceAutomaticRuleDecisionUseCase = AdvanceAutomaticRuleDecisionUseCase(
                gameRepository = gameRepo,
                moduleRegistry = moduleRegistry,
                resolverRegistry = ruleDecisionResolvers,
                presentationPublisher = presentationPublisher,
                winPresentationStager = RuleDecisionWinPresentationStager(winPresentationHandoff, winSettlementDetailResolverRegistry),
                handSortPreferenceStore = handSortPreferenceStore,
            ),
            beginRuleDecisionUseCase = beginRuleDecisionUseCase,
            automaticDecisionDriver = AutomaticDecisionDriver(
                evaluator = automaticDecisionEvaluator,
                commandMapper = GameActionCommandMapper(ExtensionGameActionCommandFactoryRegistry()),
                actionContextResolver = PlayerActionContextResolver(),
            ),
        )
    }

    /**
     * 保留其餘日麻行為，刻意讓一般流局結算失敗。
     *
     * @property delegate 提供其餘正常日麻行為的規則模組。
     */
    private class MissingExhaustiveDrawSettlementRuleModule(
        private val delegate: RiichiRuleModule,
    ) : MahjongRuleModule<RiichiRuleConfig> by delegate {
        /** 模擬牌牆摸完卻無法結算一般流局。 */
        override fun declareExhaustiveDraw(tableState: TableState): ExhaustiveDrawSettlementResult? = null
    }

    /**
     * 保留日麻其餘行為，流局結算時拋出非預期例外。
     *
     * @property delegate 提供其餘正常日麻行為的規則模組。
     */
    private class ThrowingExhaustiveDrawRuleModule(
        private val delegate: RiichiRuleModule,
    ) : MahjongRuleModule<RiichiRuleConfig> by delegate {
        /** 模擬規則程式在流局結算中出錯。 */
        override fun declareExhaustiveDraw(tableState: TableState): ExhaustiveDrawSettlementResult = error(THROWING_RULE_MESSAGE)
    }

    /**
     * 保留其餘日麻行為，讓一般流局結算在執行中被取消。
     *
     * @property delegate 提供其餘正常日麻行為的規則模組。
     */
    private class CancellingExhaustiveDrawRuleModule(
        private val delegate: RiichiRuleModule,
    ) : MahjongRuleModule<RiichiRuleConfig> by delegate {
        /** 模擬流局結算執行中協程被取消。 */
        override fun declareExhaustiveDraw(tableState: TableState): ExhaustiveDrawSettlementResult = throw CancellationException("cancelled during settlement")
    }

    /**
     * 保留日麻合法動作判定與手牌價值，把和牌結算換成指定的付款。
     *
     * @property delegate 提供其餘正常日麻行為的規則模組。
     * @property settlement 依贏家產生替代結算的函式。
     */
    private class RewrittenWinSettlementRuleModule(
        private val delegate: RiichiRuleModule,
        private val settlement: (winnerId: Uuid) -> WinSettlementResult,
    ) : MahjongRuleModule<RiichiRuleConfig> by delegate {
        /** 以替代結算回應自摸。 */
        override fun declareTsumo(
            tableState: TableState,
            player: MahjongPlayer,
        ) = delegate.declareTsumo(tableState, player)?.copy(settlement = settlement(player.id))

        /** 以替代結算回應榮和。 */
        override fun declareRon(
            tableState: TableState,
            player: MahjongPlayer,
            winningTile: IdentifiedTile,
            discarderId: Uuid,
            isRobbingKan: Boolean,
        ) = delegate.declareRon(tableState, player, winningTile, discarderId, isRobbingKan)?.copy(settlement = settlement(player.id))
    }

    /**
     * 保留日麻合法動作判定，刻意讓和牌結算失敗。
     *
     * @property delegate 提供其餘正常日麻行為的規則模組。
     */
    private class MissingWinSettlementRuleModule(
        private val delegate: RiichiRuleModule,
    ) : MahjongRuleModule<RiichiRuleConfig> by delegate {
        /** 模擬已合法自摸卻無法結算。 */
        override fun declareTsumo(
            tableState: TableState,
            player: MahjongPlayer,
        ) = null

        /** 模擬已合法榮和卻無法結算。 */
        override fun declareRon(
            tableState: TableState,
            player: MahjongPlayer,
            winningTile: IdentifiedTile,
            discarderId: Uuid,
            isRobbingKan: Boolean,
        ) = null
    }

    /** 驗證進入強制自動操作後不再接受玩家手動命令。 */
    @Test
    fun `test forced auto play player command is rejected`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = Game(
            tableState = FakeRiichiTableStateFactory.create(
                id = gameId,
                players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
            ),
            flowConfig = GameFlowConfig(),
            forcedAutoPlayPlayerIds = setOf(playerId),
            matchSeed = testMatchSeed(0),
        )
        fixtures.gameRepo.setGame(game)

        val result = fixtures.coordinator.dispatchThenDrive(gameId, playerId, GameCommand.Draw)

        assertEquals(
            expected = Outcome.Error(GameError.ForcedAutoPlayActive(playerId, gameId)),
            actual = result,
        )
        assertEquals(game.tableState, fixtures.gameRepo.getTableState(gameId))
    }

    /**
     * 驗證強制自動操作只鎖住逾時當下那一次決策——[GameFlowCoordinator.driveAutomatedPlayers]
     * 替強制自動操作玩家送出一次自動捨牌後，該玩家必須立刻從
     * [Game.forcedAutoPlayPlayerIds] 移除，而不是被永久鎖住到對局結束。否則一旦逾時，
     * 玩家之後每一次決策都會被伺服器代打，完全拿不回操作權。
     */
    @Test
    fun `test forced auto play only locks the single timed out decision`() = runTest {
        val fixtures = Fixtures()
        val forcedPlayerId = Uuid.random()
        val lastDrawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        val forcedPlayer = FakeMahjongPlayerFactory.create(
            id = forcedPlayerId,
            initialSeat = Wind.EAST,
            hand = Hand(lastDrawn = lastDrawn),
        )
        val other = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)
        val game = Game(
            tableState = FakeRiichiTableStateFactory.create(
                id = gameId,
                players = listOf(forcedPlayer, other),
                config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
                currentPlayerIndex = 0,
            ),
            flowConfig = GameFlowConfig(),
            forcedAutoPlayPlayerIds = setOf(forcedPlayerId),
            matchSeed = testMatchSeed(0),
        )
        fixtures.gameRepo.setGame(game)

        fixtures.coordinator.driveAutomatedPlayers(gameId)

        val updatedGame = fixtures.gameRepo.getGame(gameId)!!
        assertTrue(
            forcedPlayerId !in updatedGame.forcedAutoPlayPlayerIds,
            message = "Player must regain control after their single missed decision is auto-played.",
        )
        assertEquals(lastDrawn, updatedGame.tableState.players.first { it.id == forcedPlayerId }.discardPile.entries.single().tile)
        assertEquals(RoundPlayerActivity(timedOutPlayerIds = setOf(forcedPlayerId)), updatedGame.roundActivity)
    }

    /** 驗證玩家自己開啟的自動操作代為送出的決策算主動操作，不算逾時。 */
    @Test
    fun `test an enabled automatic control counts as the player acting`() = runTest {
        val fixtures = Fixtures()
        val discarded = FakeIdentifiedTileFactory.create(Tile.Honor.South)
        val discarder = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST, discardPile = FakeDiscardPile().discardTile(discarded))
        val respondent = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = List(2) { FakeIdentifiedTileFactory.create(Tile.Honor.South) } + FakeIdentifiedTileFactory.create(Tile.Honor.North)),
            components = riichiDeclarationComponents(),
        )
        val game = Game(
            tableState = FakeRiichiTableStateFactory.create(
                id = gameId,
                players = listOf(discarder, respondent),
                config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
                pendingReaction = PendingReaction(discarder.id, discarded.id, setOf(respondent.id), ronPlayerIds = emptySet(), id = Uuid.random()),
            ),
            flowConfig = GameFlowConfig(),
            enabledAutomaticControlIdsByPlayerId = mapOf(respondent.id to setOf(BuiltInAutomaticControlIds.DECLINE_CALLS)),
            matchSeed = testMatchSeed(0),
        )
        fixtures.gameRepo.setGame(game)

        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        val updated = fixtures.gameRepo.getGame(gameId)!!
        assertEquals(null, updated.tableState.pendingReaction, "The declined call should close the reaction window.")
        assertEquals(RoundPlayerActivity(activePlayerIds = setOf(respondent.id)), updated.roundActivity)
    }

    /** 驗證單步入口只執行一個自動命令，不會在同一次呼叫中遞迴驅動後續玩家。 */
    @Test
    fun `test advance automated player step performs one automatic action`() = runTest {
        val fixtures = Fixtures()
        val forcedPlayerId = Uuid.random()
        val lastDrawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        val forcedPlayer = FakeMahjongPlayerFactory.create(
            id = forcedPlayerId,
            initialSeat = Wind.EAST,
            hand = Hand(lastDrawn = lastDrawn),
        )
        val ai = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.SOUTH,
            components = riichiDeclarationComponents(),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(forcedPlayer, ai),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            tileWall = TileWall(List(20) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 9)) }),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setGame(
            game = Game(
                tableState = table,
                flowConfig = GameFlowConfig(),
                forcedAutoPlayPlayerIds = setOf(forcedPlayerId),
                aiPlayerStrategyKeys = mapOf(ai.id to RandomAiStrategy.KEY),
                matchSeed = testMatchSeed(0),
            ),
        )

        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        val updated = fixtures.gameRepo.getGame(gameId)!!
        assertTrue(forcedPlayerId !in updated.forcedAutoPlayPlayerIds, "The forced decision should be cleared.")
        assertEquals(1, updated.tableState.players.first { it.id == forcedPlayerId }.discardPile.entries.size)
        assertTrue(
            actual = updated.tableState.players.first { it.id == ai.id }.discardPile.entries.isEmpty(),
            message = "A single step must not execute the following AI decision.",
        )
    }

    /** 不准許遊戲推進時，自動推進的一輪等到准許才開始，之前不改變對局。 */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `an automated round waits until gameplay is admitted`() = runTest {
        val admission = ControlledGameplayAdmission(initiallyOpen = false)
        val fixtures = Fixtures(gameplayAdmission = admission)
        val forcedPlayerId = setUpForcedDiscard(fixtures)
        val before = fixtures.gameRepo.getGame(gameId)

        val round = backgroundScope.launch(StandardTestDispatcher(testScheduler)) { fixtures.coordinator.advanceRound(gameId) }
        runCurrent()
        assertEquals(before, fixtures.gameRepo.getGame(gameId))
        assertTrue(round.isActive)

        admission.open()
        round.join()
        assertTrue(forcedPlayerId !in fixtures.gameRepo.getGame(gameId)!!.forcedAutoPlayPlayerIds)
    }

    /** 一輪推進途中不准許時，被擋下的寫入沒有發生；再次准許後從頭推進這一輪。 */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a write held mid round does not happen and the round restarts once admitted`() = runTest {
        val admission = ControlledGameplayAdmission(initiallyOpen = true)
        val fixtures = Fixtures(gameplayAdmission = admission)
        val forcedPlayerId = setUpForcedDiscard(fixtures)
        val before = fixtures.gameRepo.getGame(gameId)
        var writes = 0
        fixtures.gameRepo.beforeWrite = { if (writes++ == 0) admission.close() }

        val round = backgroundScope.launch(StandardTestDispatcher(testScheduler)) { fixtures.coordinator.advanceRound(gameId) }
        runCurrent()
        assertEquals(before, fixtures.gameRepo.getGame(gameId), "The held write did not happen")
        assertTrue(round.isActive, "The round waits for admission")

        admission.open()
        round.join()
        val updated = fixtures.gameRepo.getGame(gameId)!!
        assertTrue(forcedPlayerId !in updated.forcedAutoPlayPlayerIds)
        assertEquals(1, updated.tableState.players.first { it.id == forcedPlayerId }.discardPile.entries.size, "The forced discard happens once")
    }

    /** 寫入因場地不可用被拒時，這一輪停下、不中止對局也不改送後備命令；之後再推進時照常寫入一次。 */
    @Test
    fun `a write rejected for an unavailable venue stops the round without aborting`() = runTest {
        val fixtures = Fixtures()
        val forcedPlayerId = setUpForcedDiscard(fixtures)
        val before = fixtures.gameRepo.getGame(gameId)
        var unavailable = true
        fixtures.gameRepo.beforeWrite = { if (unavailable) throw VenueUnavailableHeldException(gameId) }

        fixtures.coordinator.advanceRound(gameId)
        assertEquals(before, fixtures.gameRepo.getGame(gameId), "The rejected write did not happen and the match was not aborted")

        unavailable = false
        fixtures.coordinator.advanceRound(gameId)
        val updated = fixtures.gameRepo.getGame(gameId)!!
        assertTrue(forcedPlayerId !in updated.forcedAutoPlayPlayerIds)
        assertEquals(1, updated.tableState.players.first { it.id == forcedPlayerId }.discardPile.entries.size, "The forced discard happens once")
    }

    /** AI 算出結果之後不准許時，提交等到再次准許；等待期間對局不變，之後提交一次。 */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `an ai result waits for admission before its commit`() = runTest {
        val strategy = GatedStrategy()
        val admission = ControlledGameplayAdmission(initiallyOpen = true)
        val fixtures = Fixtures(extraStrategies = mapOf(GATED_STRATEGY_KEY to strategy), gameplayAdmission = admission)
        fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = GATED_STRATEGY_KEY)
        val before = fixtures.gameRepo.getGame(gameId)

        val step = async { fixtures.coordinator.advanceAutomatedPlayerStep(gameId) }
        runCurrent()
        assertTrue(strategy.entered.isCompleted)
        admission.close()
        strategy.release.complete(Unit)
        runCurrent()
        assertTrue(step.isActive, "The commit waits for admission")
        assertEquals(before, fixtures.gameRepo.getGame(gameId))

        admission.open()
        assertTrue(step.await())
        assertNotEquals(before, fixtures.gameRepo.getGame(gameId))
        assertEquals(1, strategy.calls)
    }

    /** 一輪推進被擋下、場地在不准許期間換成另一場時，再次准許後不推進新的那一場。 */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a held round does not drive a replacement match`() = runTest {
        val admission = ControlledGameplayAdmission(initiallyOpen = true)
        val fixtures = Fixtures(gameplayAdmission = admission)
        setUpForcedDiscard(fixtures)
        var writes = 0
        fixtures.gameRepo.beforeWrite = { if (writes++ == 0) admission.close() }

        val round = backgroundScope.launch(StandardTestDispatcher(testScheduler)) { fixtures.coordinator.advanceRound(gameId) }
        runCurrent()
        assertTrue(round.isActive)
        fixtures.gameRepo.beforeWrite = null
        val replacement = fixtures.gameRepo.getGame(gameId)!!.copy(matchId = Uuid.random())
        fixtures.gameRepo.setGame(replacement)

        admission.open()
        round.join()
        assertEquals(replacement, fixtures.gameRepo.getGame(gameId), "The replacement match is left to its own advance")
    }

    /** 推進之後的流程檢查寫入時被擋下，寫入沒有發生；再次准許後從新的呼叫重新檢查，寫入一次。 */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a follow up held at its write runs again once admitted`() = runTest {
        val admission = ControlledGameplayAdmission(initiallyOpen = true)
        val fixtures = Fixtures(gameplayAdmission = admission)
        seedSingleAiDiscard(fixtures)
        var followUps = 0
        var closeAtWrite = true
        val failures = mutableListOf<Exception>()
        val manager = AutomatedAdvanceManager.forCoordinator(
            scope = backgroundScope,
            dispatcher = StandardTestDispatcher(testScheduler),
            coordinator = fixtures.coordinator,
            followUp = { followedGameId, _ ->
                followUps++
                fixtures.gameRepo.beforeWrite = {
                    if (closeAtWrite) admission.close()
                    closeAtWrite = false
                }
                val table = fixtures.gameRepo.getTableState(followedGameId)!!
                fixtures.gameRepo.setTableState(table.copy(comboCount = table.comboCount + 1), held = null)
                fixtures.gameRepo.beforeWrite = null
                false
            },
            failureReporter = { _, error -> failures += error },
        )
        val comboCount = fixtures.gameRepo.getTableState(gameId)!!.comboCount

        manager.request(gameId)
        runCurrent()
        assertEquals(1, followUps)
        assertEquals(comboCount, fixtures.gameRepo.getTableState(gameId)!!.comboCount, "The held write did not happen")
        assertTrue(manager.isAdvancing(gameId))

        admission.open()
        runCurrent()
        assertEquals(2, followUps)
        assertEquals(comboCount + 1, fixtures.gameRepo.getTableState(gameId)!!.comboCount)
        assertEquals(emptyList(), failures)
        assertFalse(manager.isAdvancing(gameId))
    }

    /**
     * 擺好一局：被強制自動操作的真人玩家輪到出牌，下一位是 AI。
     *
     * @param fixtures 測試環境。
     * @return 被強制自動操作的玩家。
     */
    private fun setUpForcedDiscard(fixtures: Fixtures): Uuid {
        val forcedPlayerId = Uuid.random()
        val lastDrawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        val forcedPlayer = FakeMahjongPlayerFactory.create(id = forcedPlayerId, initialSeat = Wind.EAST, hand = Hand(lastDrawn = lastDrawn))
        val ai = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH, components = riichiDeclarationComponents())
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(forcedPlayer, ai),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            tileWall = TileWall(List(20) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 9)) }),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setGame(
            game = Game(
                tableState = table,
                flowConfig = GameFlowConfig(),
                forcedAutoPlayPlayerIds = setOf(forcedPlayerId),
                aiPlayerStrategyKeys = mapOf(ai.id to RandomAiStrategy.KEY),
                matchSeed = testMatchSeed(0),
            ),
        )
        return forcedPlayerId
    }

    /** 驗證呈現忙碌時單步入口回傳無進展，且不會修改權威桌況。 */
    @Test
    fun `test advance automated player step returns false while presentation is busy`() = runTest {
        val fixtures = Fixtures()
        val player = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST)
        val table = FakeRiichiTableStateFactory.create(id = gameId, players = listOf(player))
        fixtures.gameRepo.setTableState(table)
        fixtures.presentationBusyGate.setBusy(gameId, true)

        assertEquals(false, fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        assertEquals(table, fixtures.gameRepo.getTableState(gameId))
    }

    // ---- 一般流局：WallExhausted 銜接 ----

    /**
     * 驗證任一命令回傳 [GameError.WallExhausted] 時，立即銜接一般流局並接著開下一局：
     * 呼叫端仍然看到原始的 `WallExhausted` 錯誤，但桌況已經自動流局、重新發牌。
     */
    @Test
    fun `test wall exhausted chains exhaustive draw and advance round`() = runTest {
        var settlementCalls = 0
        val fixtures = Fixtures(
            ruleModuleDecorator = { delegate ->
                object : MahjongRuleModule<RiichiRuleConfig> by delegate {
                    /** 計算一次正式流局結算，記錄是否被呈現階段重算。 */
                    override fun declareExhaustiveDraw(tableState: TableState) = delegate.declareExhaustiveDraw(tableState).also {
                        settlementCalls++
                    }
                }
            },
        )
        val playerId = Uuid.random()
        val player = FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST)
        val otherPlayer = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(player, otherPlayer),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            tileWall = TileWall(emptyList()),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table)
        val exhaustedAt = RoundDecisionBasis.of(checkNotNull(fixtures.gameRepo.getGame(gameId)))

        val result = fixtures.coordinator.dispatchThenDrive(gameId, playerId, GameCommand.Draw)

        assertTrue(result is Outcome.Error)
        assertEquals(GameError.WallExhausted(gameId, exhaustedAt), result.error)
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertTrue(newState.tileWall.remainingCount > 0, "The wall should have been rebuilt for the next hand.")
        assertTrue(newState.players.first { it.id == playerId }.actionHistory.isEmpty(), "A fresh hand's actionHistory should be empty.")
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
        assertEquals(1, settlementCalls, "Settlement and presentation must share the same calculated result.")
    }

    /**
     * 驗證規則在一般流局結算前開啟選擇時，流局要等視窗關閉才結算。結算只做一次，接著開啟本局結算後的視窗，
     * 換局要等那個視窗也關閉。
     */
    @Test
    fun `test rule decision windows pause the exhaustive draw settlement and the next round`() = runTest {
        var settlementCalls = 0
        val fixtures = Fixtures(
            ruleDecisionResolvers = RuleDecisionResolverRegistry().apply { register(TimedConfirmationResolver(setOf(RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW, RuleDecisionTiming.ROUND_END), "test:coordinator-rule")) },
            ruleModuleDecorator = { delegate ->
                object : MahjongRuleModule<RiichiRuleConfig> by delegate {
                    /** 計算一次正式流局結算，記錄被呼叫的次數。 */
                    override fun declareExhaustiveDraw(tableState: TableState) = delegate.declareExhaustiveDraw(tableState).also {
                        settlementCalls++
                    }
                }
            },
        )
        val playerId = Uuid.random()
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(
                FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST),
                FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH),
            ),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            tileWall = TileWall(emptyList()),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)), matchSeed = testMatchSeed(0)))

        assertWallExhausted(fixtures, gameId) { fixtures.coordinator.dispatchThenDrive(gameId, playerId, GameCommand.Draw) }
        val beforeDraw = assertNotNull(fixtures.gameRepo.getGame(gameId))
        val drawWindow = assertNotNull(beforeDraw.pendingRuleDecision)
        assertEquals(RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW, drawWindow.timing)
        assertNull(beforeDraw.roundCompletion)
        assertEquals(PendingGameTransition.SettleExhaustiveDraw, beforeDraw.pendingTransition)
        assertEquals(0, settlementCalls, "The draw must not be settled while the window is open.")

        assertIs<Outcome.Success<Unit>>(
            value = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.SubmitRuleDecision(drawWindow.id, RuleDecisionSubmission.Confirmed)).outcome,
        )
        assertEquals(PendingGameTransition.SettleExhaustiveDraw, fixtures.gameRepo.getGame(gameId)?.pendingTransition)
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))

        val afterDraw = assertNotNull(fixtures.gameRepo.getGame(gameId))
        val roundEndWindow = assertNotNull(afterDraw.pendingRuleDecision)
        assertEquals(RuleDecisionTiming.ROUND_END, roundEndWindow.timing)
        assertNotEquals(drawWindow.id, roundEndWindow.id)
        assertNotNull(afterDraw.roundCompletion)
        assertEquals(PendingGameTransition.AdvanceRound, afterDraw.pendingTransition)
        assertEquals(1, settlementCalls)
        assertTrue(!fixtures.coordinator.resumePendingGameTransition(gameId), "The round must not advance while the window is open.")
        assertEquals(0, fixtures.gameRepo.getTableState(gameId)!!.tileWall.remainingCount)

        assertIs<Outcome.Success<Unit>>(
            value = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.SubmitRuleDecision(roundEndWindow.id, RuleDecisionSubmission.Confirmed)).outcome,
        )
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))

        val nextRound = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertTrue(nextRound.tableState.tileWall.remainingCount > 0, "The wall should have been rebuilt for the next hand.")
        assertNull(nextRound.pendingTransition)
        assertEquals(1, settlementCalls)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /** 牌山還有牌時登記的待流局結算，接續時只結算一次，之後照常換局。 */
    @Test
    fun `a draw settlement scheduled before the wall runs out settles once and advances`() = runTest {
        var settlementCalls = 0
        val fixtures = Fixtures(
            ruleModuleDecorator = { delegate ->
                object : MahjongRuleModule<RiichiRuleConfig> by delegate {
                    /** 計算一次正式流局結算，記錄被呼叫的次數。 */
                    override fun declareExhaustiveDraw(tableState: TableState) = delegate.declareExhaustiveDraw(tableState).also {
                        settlementCalls++
                    }
                }
            },
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST), FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
        )
        assertTrue(table.tileWall.remainingCount > 0)
        fixtures.gameRepo.setGame(
            game = Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), pendingTransition = PendingGameTransition.SettleExhaustiveDraw),
        )

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))

        val settled = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertNotNull(settled.roundCompletion)
        assertEquals(PendingGameTransition.AdvanceRound, settled.pendingTransition)
        assertEquals(1, settlementCalls)

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))

        val nextRound = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(table.roundSerial + 1, nextRound.tableState.roundSerial)
        assertNull(nextRound.pendingTransition)
        assertEquals(1, settlementCalls)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /**
     * 驗證流局結算提交後、開啟本局結算後的選擇前中斷時，結算已和待完成流程一起寫入，結算呈現也已由結算的寫入排入一次。
     * 接續時開啟選擇，不重新結算或重新呈現；選擇關閉後照常換局。
     */
    @Test
    fun `an interruption after the draw settlement resumes the round end without settling again`() = runTest {
        var settlementCalls = 0
        val fixtures = Fixtures(
            ruleDecisionResolvers = RuleDecisionResolverRegistry().apply { register(TimedConfirmationResolver(setOf(RuleDecisionTiming.ROUND_END), "test:coordinator-rule")) },
            ruleModuleDecorator = countingExhaustiveDraw { settlementCalls++ },
        )
        val playerId = Uuid.random()
        val table = exhaustedWallTable(playerId)
        fixtures.gameRepo.setGame(
            game = Game(tableState = table, flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)), matchSeed = testMatchSeed(0), pendingTransition = PendingGameTransition.SettleExhaustiveDraw),
        )
        fixtures.interruptOnceAfterWritingRoundEndDecision()

        assertFailsWith<CancellationException> { fixtures.coordinator.resumePendingGameTransition(gameId) }

        val settled = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(PendingGameTransition.BeginRoundEndDecision(settled.decisionRevision), settled.pendingTransition)
        assertNotNull(settled.roundCompletion)
        assertNull(settled.pendingRuleDecision)
        assertEquals(listOf(FakeGamePresentationPublisher.RESERVED, FakeGamePresentationPublisher.RELEASED), fixtures.presentationPublisher.getRoundConclusionReservationEvents(gameId))
        assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId), "The settlement write must queue its presentation.")

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))

        val waiting = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(RuleDecisionTiming.ROUND_END, assertNotNull(waiting.pendingRuleDecision).timing)
        assertEquals(PendingGameTransition.AdvanceRound, waiting.pendingTransition)
        assertEquals(settled.roundCompletion, waiting.roundCompletion)
        assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId), "Resuming must not present the settlement again.")
        assertEquals(2, fixtures.presentationPublisher.getRoundConclusionReservationEvents(gameId).size, "Resuming must not reserve another conclusion.")
        assertFalse(fixtures.coordinator.resumePendingGameTransition(gameId), "The round must not advance while the window is open.")

        assertIs<Outcome.Success<Unit>>(
            value = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.SubmitRuleDecision(assertNotNull(waiting.pendingRuleDecision).id, RuleDecisionSubmission.Confirmed)).outcome,
        )
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))

        val nextRound = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(table.roundSerial + 1, nextRound.tableState.roundSerial)
        assertNull(nextRound.pendingTransition)
        assertEquals(1, settlementCalls)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /** 驗證規則不需要本局結算後的選擇時，中斷後的接續直接排定換局，下一次接續才換局。 */
    @Test
    fun `an interrupted draw settlement without a round end window schedules the next round on resume`() = runTest {
        var settlementCalls = 0
        val fixtures = Fixtures(ruleModuleDecorator = countingExhaustiveDraw { settlementCalls++ })
        val table = exhaustedWallTable(Uuid.random())
        fixtures.gameRepo.setGame(
            game = Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), pendingTransition = PendingGameTransition.SettleExhaustiveDraw),
        )
        fixtures.interruptOnceAfterWritingRoundEndDecision()
        assertFailsWith<CancellationException> { fixtures.coordinator.resumePendingGameTransition(gameId) }

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))

        val scheduled = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(PendingGameTransition.AdvanceRound, scheduled.pendingTransition)
        assertNull(scheduled.pendingRuleDecision)
        assertEquals(table.roundSerial, scheduled.tableState.roundSerial)

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))

        val nextRound = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(table.roundSerial + 1, nextRound.tableState.roundSerial)
        assertNull(nextRound.pendingTransition)
        assertEquals(1, settlementCalls)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /**
     * 驗證流局結算到開啟本局結算後的選擇之間都保有本局結算的呈現預備：期間其他接續被呈現忙碌擋下，
     * 預備在換局排定後才釋放。
     */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `the round conclusion reservation holds back other resumes until the round end is scheduled`() = runTest {
        val busyGate = RoundConclusionReservationBusyGate()
        val fixtures = Fixtures(busyGate = busyGate)
        busyGate.publisher = fixtures.presentationPublisher
        val table = exhaustedWallTable(Uuid.random())
        fixtures.gameRepo.setGame(
            game = Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), pendingTransition = PendingGameTransition.SettleExhaustiveDraw),
        )
        val reservedDuringWrites = mutableListOf<Boolean>()
        val settlementWritten = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        fixtures.gameRepo.afterUpdateGame = {
            reservedDuringWrites += fixtures.presentationPublisher.isRoundConclusionReserved(gameId)
            if (!settlementWritten.isCompleted) {
                settlementWritten.complete(Unit)
                release.await()
            }
        }

        val settling = async { fixtures.coordinator.resumePendingGameTransition(gameId) }
        runCurrent()
        assertTrue(settlementWritten.isCompleted)
        val competing = async { fixtures.coordinator.resumePendingGameTransition(gameId) }
        runCurrent()

        assertTrue(competing.isCompleted, "A resume during the reservation must return instead of waiting for the lock.")
        assertFalse(competing.await())
        val settled = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(PendingGameTransition.BeginRoundEndDecision(settled.decisionRevision), settled.pendingTransition)

        release.complete(Unit)
        assertTrue(settling.await())

        assertEquals(listOf(true, true), reservedDuringWrites)
        assertFalse(fixtures.presentationPublisher.isRoundConclusionReserved(gameId))
        assertNotNull(fixtures.presentationPublisher.getPublishedExhaustiveDrawSettlement(gameId))
        assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.getGame(gameId)?.pendingTransition)
        assertEquals(table.roundSerial, fixtures.gameRepo.getGame(gameId)?.tableState?.roundSerial)
    }

    /** 驗證等待接續鎖期間開始呈現時，取得鎖後不接續待完成流程。 */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a resume that waited for the lock rechecks the presentation before continuing`() = runTest {
        val fixtures = Fixtures()
        val table = exhaustedWallTable(Uuid.random())
        fixtures.gameRepo.setGame(
            game = Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), pendingTransition = PendingGameTransition.SettleExhaustiveDraw),
        )
        val settlementWritten = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        fixtures.gameRepo.afterUpdateGame = {
            if (!settlementWritten.isCompleted) {
                settlementWritten.complete(Unit)
                release.await()
            }
        }

        val settling = async { fixtures.coordinator.resumePendingGameTransition(gameId) }
        runCurrent()
        val waiting = async { fixtures.coordinator.resumePendingGameTransition(gameId) }
        runCurrent()
        assertFalse(waiting.isCompleted, "The second resume should be waiting for the lock.")
        fixtures.presentationBusyGate.setBusy(gameId, true)
        release.complete(Unit)

        assertTrue(settling.await())
        assertFalse(waiting.await())
        val scheduled = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(PendingGameTransition.AdvanceRound, scheduled.pendingTransition)
        assertEquals(table.roundSerial, scheduled.tableState.roundSerial)
    }

    /** 一張桌的恢復卡在接續中時，另一張桌的恢復照常結算並排定換局。 */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a resume stuck on one table does not hold up another table`() = runTest {
        val fixtures = Fixtures()
        val otherId = Uuid.random()
        listOf(gameId, otherId).forEach { id ->
            fixtures.gameRepo.setGame(
                game = Game(
                    tableState = exhaustedWallTable(Uuid.random()).copy(id = id),
                    flowConfig = GameFlowConfig(),
                    matchSeed = testMatchSeed(0),
                    pendingTransition = PendingGameTransition.SettleExhaustiveDraw,
                ),
            )
        }
        val release = CompletableDeferred<Unit>()
        fixtures.gameRepo.afterUpdateGame = {
            fixtures.gameRepo.afterUpdateGame = null
            release.await()
        }
        val stuck = async { fixtures.coordinator.resumePendingGameTransition(gameId) }
        runCurrent()

        assertTrue(withTimeout(1.seconds) { fixtures.coordinator.resumePendingGameTransition(otherId) })

        assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.getGame(otherId)?.pendingTransition)
        assertFalse(stuck.isCompleted)
        release.complete(Unit)
        assertTrue(stuck.await())
    }

    /**
     * 驗證牌山摸盡後、排定流局結算的寫入提交前中斷時，對局只保留牌山摸完的意圖、結算預備已釋放；
     * 摸牌被拒絕，恢復流程消費同一個意圖，不再摸牌，只結算一次。
     */
    @Test
    fun `an interruption before the settlement is scheduled settles the recorded wall exhaustion on resume`() = runTest {
        var settlementCalls = 0
        val fixtures = Fixtures(
            ruleDecisionResolvers = singleResolverRegistry(CancelOnceResolver(RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW, "test:coordinator-rule")),
            ruleModuleDecorator = countingExhaustiveDraw { settlementCalls++ },
        )
        val playerId = Uuid.random()
        val table = exhaustedWallTable(playerId)
        val original = Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0))
        fixtures.gameRepo.setGame(original)

        assertFailsWith<CancellationException> { fixtures.coordinator.dispatchThenDrive(gameId, playerId, GameCommand.Draw) }

        val recorded = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(original.copy(pendingTransition = PendingGameTransition.ResolveExhaustedWall(recorded.decisionRevision)), recorded.copy(decisionRevision = original.decisionRevision))
        assertEquals(
            expected = listOf(FakeGamePresentationPublisher.RESERVED, FakeGamePresentationPublisher.RELEASED),
            actual = fixtures.presentationPublisher.getRoundConclusionReservationEvents(gameId),
        )
        assertEquals(Outcome.Error(GameError.UnsupportedAction(gameId, playerId)), fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome)

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.getGame(gameId)?.pendingTransition)
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))

        val nextRound = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(table.roundSerial + 1, nextRound.tableState.roundSerial)
        assertEquals(1, settlementCalls)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /**
     * 驗證流局結算排定後、結算提交前中斷時，排定的結算已保存並釋放結算預備；摸牌被拒絕，恢復流程接著結算，只結算一次。
     */
    @Test
    fun `an interruption after the settlement is scheduled settles it on resume`() = runTest {
        var settlementCalls = 0
        var cancelled = false
        val fixtures = Fixtures(
            ruleModuleDecorator = { delegate ->
                object : MahjongRuleModule<RiichiRuleConfig> by delegate {
                    /** 第一次結算時模擬中斷，之後照常結算並計數。 */
                    override fun declareExhaustiveDraw(tableState: TableState): ExhaustiveDrawSettlementResult? {
                        if (!cancelled) {
                            cancelled = true
                            throw CancellationException("interrupted before the settlement")
                        }
                        settlementCalls++
                        return delegate.declareExhaustiveDraw(tableState)
                    }
                }
            },
        )
        val playerId = Uuid.random()
        val table = exhaustedWallTable(playerId)
        fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))

        assertFailsWith<CancellationException> { fixtures.coordinator.dispatchThenDrive(gameId, playerId, GameCommand.Draw) }

        val scheduled = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(PendingGameTransition.SettleExhaustiveDraw, scheduled.pendingTransition)
        assertNull(scheduled.roundCompletion)
        assertEquals(listOf(FakeGamePresentationPublisher.RESERVED, FakeGamePresentationPublisher.RELEASED), fixtures.presentationPublisher.getRoundConclusionReservationEvents(gameId))
        assertEquals(Outcome.Error(GameError.UnsupportedAction(gameId, playerId)), fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome)

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.getGame(gameId)?.pendingTransition)
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))

        val nextRound = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(table.roundSerial + 1, nextRound.tableState.roundSerial)
        assertEquals(1, settlementCalls)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /** 驗證讀取待完成流程期間開始呈現時，讀到對局後不接續。 */
    @Test
    fun `a resume rechecks the presentation after reading the game`() = runTest {
        val fixtures = Fixtures()
        val table = exhaustedWallTable(Uuid.random())
        val waiting = Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), pendingTransition = PendingGameTransition.BeginRoundEndDecision(instance = 1L), decisionRevision = 1L)
        fixtures.gameRepo.setGame(waiting)
        fixtures.gameRepo.afterGetGame = { fixtures.presentationBusyGate.setBusy(gameId, true) }

        assertFalse(fixtures.coordinator.resumePendingGameTransition(gameId))

        assertEquals(waiting, fixtures.gameRepo.peekGame(gameId))
    }

    /** 呈現在換局的交易讀到對局之前開始時，這次換局延後：對局與待完成流程原樣保留、不中止，呈現結束後才換局。 */
    @Test
    fun `a presentation that starts right before the round change write defers it`() = runTest {
        val fixtures = Fixtures()
        val table = exhaustedWallTable(Uuid.random())
        val over = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi)))
        fixtures.gameRepo.setGame(
            game = Game(
                tableState = over,
                flowConfig = GameFlowConfig(),
                matchSeed = testMatchSeed(0),
                pendingTransition = PendingGameTransition.ConcludeRound(instance = 1L, previousTableState = table, winBasis = null),
                decisionRevision = 1L,
            ),
        )
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        val scheduled = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(PendingGameTransition.AdvanceRound, scheduled.pendingTransition)
        fixtures.gameRepo.beforeWrite = {
            fixtures.gameRepo.beforeWrite = null
            fixtures.presentationBusyGate.setBusy(gameId, true)
        }

        assertFalse(fixtures.coordinator.resumePendingGameTransition(gameId))

        assertEquals(scheduled, fixtures.gameRepo.getGame(gameId))
        fixtures.presentationBusyGate.setBusy(gameId, false)
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertEquals(table.roundSerial + 1, fixtures.gameRepo.getGame(gameId)?.tableState?.roundSerial)
    }

    /** 恢復的換局只排除自己的開局呈現預備：自己的預備不擋下換局，交易前出現的另一個開局預備讓換局延後。 */
    @Test
    fun `a resumed round change ignores only its own opening reservation`() = runTest {
        val busyGate = OpeningReservationBusyGate()
        val fixtures = Fixtures(busyGate = busyGate)
        busyGate.publisher = fixtures.presentationPublisher
        val table = exhaustedWallTable(Uuid.random())
        val over = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi)))
        fixtures.gameRepo.setGame(
            game = Game(
                tableState = over,
                flowConfig = GameFlowConfig(),
                matchSeed = testMatchSeed(0),
                pendingTransition = PendingGameTransition.ConcludeRound(instance = 1L, previousTableState = table, winBasis = null),
                decisionRevision = 1L,
            ),
        )
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        val scheduled = assertNotNull(fixtures.gameRepo.getGame(gameId))
        var other: PresentationReservation? = null
        fixtures.gameRepo.beforeWrite = {
            fixtures.gameRepo.beforeWrite = null
            other = fixtures.presentationPublisher.reserveOpening(gameId, scheduled.matchId)
        }

        assertFalse(fixtures.coordinator.resumePendingGameTransition(gameId))

        assertEquals(scheduled, fixtures.gameRepo.getGame(gameId))
        checkNotNull(other).release()
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertEquals(table.roundSerial + 1, fixtures.gameRepo.getGame(gameId)?.tableState?.roundSerial)
    }

    /** 恢復的牌山已摸完處理與本局結束各自持有結算呈現預備，交易內的閒置核對不算自己的預備，收斂照常完成。 */
    @Test
    fun `resumed round conclusion steps ignore their own reservation`() = runTest {
        val table = exhaustedWallTable(Uuid.random())
        val over = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi)))
        val pendings = listOf(
            Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), pendingTransition = PendingGameTransition.ResolveExhaustedWall(1L), decisionRevision = 1L),
            Game(
                tableState = over,
                flowConfig = GameFlowConfig(),
                matchSeed = testMatchSeed(0),
                pendingTransition = PendingGameTransition.ConcludeRound(instance = 1L, previousTableState = table, winBasis = null),
                decisionRevision = 1L,
            ),
        )
        pendings.forEach { pending ->
            val busyGate = RoundConclusionReservationBusyGate()
            val fixtures = Fixtures(busyGate = busyGate)
            busyGate.publisher = fixtures.presentationPublisher
            fixtures.gameRepo.setGame(pending)

            assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId), "pending: ${pending.pendingTransition}")

            assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.getGame(gameId)?.pendingTransition, "pending: ${pending.pendingTransition}")
        }
    }

    /** 中途和牌的呈現在換局的交易讀到對局之前開始時，同樣延後換局。 */
    @Test
    fun `a continuing win presentation that starts right before the round change write defers it`() = runTest {
        val fixtures = Fixtures()
        val table = exhaustedWallTable(Uuid.random())
        val over = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi)))
        val scheduled = Game(
            tableState = over,
            flowConfig = GameFlowConfig(),
            matchSeed = testMatchSeed(0),
            pendingTransition = PendingGameTransition.ConcludeRound(instance = 1L, previousTableState = table, winBasis = null),
            decisionRevision = 1L,
        )
        fixtures.gameRepo.setGame(scheduled)
        fixtures.gameRepo.beforeWrite = {
            fixtures.gameRepo.beforeWrite = null
            fixtures.presentationBusyGate.setPresentingContinuingWin(gameId, true)
        }

        assertFalse(fixtures.coordinator.resumePendingGameTransition(gameId))

        assertEquals(scheduled, fixtures.gameRepo.getGame(gameId))
        fixtures.presentationBusyGate.setPresentingContinuingWin(gameId, false)
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.getGame(gameId)?.pendingTransition)
    }

    /**
     * 恢復的流局結算只排除自己的結算呈現預備：自己的預備不擋下結算；交易前另一個預備出現時延後，
     * 對局與待完成流程原樣保留，那個預備釋放後才結算一次。
     */
    @Test
    fun `a resumed settlement ignores only its own reservation`() = runTest {
        val busyGate = RoundConclusionReservationBusyGate()
        val fixtures = Fixtures(busyGate = busyGate)
        busyGate.publisher = fixtures.presentationPublisher
        val table = exhaustedWallTable(Uuid.random())
        val pending = Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), pendingTransition = PendingGameTransition.SettleExhaustiveDraw)
        fixtures.gameRepo.setGame(pending)
        var other: PresentationReservation? = null
        fixtures.gameRepo.beforeWrite = {
            fixtures.gameRepo.beforeWrite = null
            other = fixtures.presentationPublisher.reserveRoundConclusion(gameId, pending.matchId)
        }

        assertFalse(fixtures.coordinator.resumePendingGameTransition(gameId))

        assertEquals(pending, fixtures.gameRepo.getGame(gameId))
        assertNull(fixtures.presentationPublisher.getPublishedExhaustiveDrawSettlement(gameId))
        checkNotNull(other).release()
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.getGame(gameId)?.pendingTransition)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /** 收斂第一次改變對局之後才開始的呈現不擋下同一次收斂接著的寫入：流局結算之後照常排定換局，不重複結算。 */
    @Test
    fun `a presentation that starts after the settlement commit does not stop the same resume`() = runTest {
        val fixtures = Fixtures()
        val table = exhaustedWallTable(Uuid.random())
        fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), pendingTransition = PendingGameTransition.SettleExhaustiveDraw))
        fixtures.gameRepo.afterUpdateGame = {
            fixtures.gameRepo.afterUpdateGame = null
            fixtures.presentationBusyGate.setBusy(gameId, true)
        }

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))

        assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.getGame(gameId)?.pendingTransition)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /** 驗證恢復本局已結束、待補摘要的流局時只補上摘要並排定換局，不發布結算呈現，下一次接續才換局。 */
    @Test
    fun `a concluded draw is summarised on resume without presenting it again`() = runTest {
        val fixtures = Fixtures()
        val table = exhaustedWallTable(Uuid.random())
        val over = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi)))
        fixtures.gameRepo.setGame(
            game = Game(
                tableState = over,
                flowConfig = GameFlowConfig(),
                matchSeed = testMatchSeed(0),
                pendingTransition = PendingGameTransition.ConcludeRound(instance = 1L, previousTableState = table, winBasis = null),
                decisionRevision = 1L,
            ),
        )

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))

        val scheduled = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(PendingGameTransition.AdvanceRound, scheduled.pendingTransition)
        assertEquals(RoundCompletionClassification.ABORTIVE_DRAW, scheduled.roundCompletion?.classification)
        assertEquals(over, scheduled.tableState)
        assertNull(fixtures.presentationPublisher.getPublishedExhaustiveDrawSettlement(gameId))
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertEquals(table.roundSerial + 1, fixtures.gameRepo.getGame(gameId)?.tableState?.roundSerial)
    }

    /** 驗證恢復流程不接手仍由提交它的工作登記著的本局收尾，登記結束後才接手。 */
    @Test
    fun `a resume leaves a claimed round conclusion to its claimant`() = runTest {
        val fixtures = Fixtures()
        val table = exhaustedWallTable(Uuid.random())
        val concluded = Game(
            tableState = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi))),
            flowConfig = GameFlowConfig(),
            matchSeed = testMatchSeed(0),
            pendingTransition = PendingGameTransition.ConcludeRound(instance = 1L, previousTableState = table, winBasis = null),
            decisionRevision = 1L,
        )
        fixtures.gameRepo.setGame(concluded)

        fixtures.roundConclusionClaims.withScope(gameId) { scope ->
            scope.accept(RoundConclusionCredential.of(concluded, 0L))
            assertFalse(fixtures.coordinator.resumePendingGameTransition(gameId))
            assertEquals(concluded, fixtures.gameRepo.getGame(gameId))
        }

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.getGame(gameId)?.pendingTransition)
    }

    /** 驗證讀檔之前登記的本局收尾不擋讀檔之後的恢復：同一場、同一局、同一實例的待完成流程由新載入的恢復接手。 */
    @Test
    fun `a resume after a reload takes over a conclusion claimed before the reload`() = runTest {
        val fixtures = Fixtures()
        val table = exhaustedWallTable(Uuid.random())
        val concluded = Game(
            tableState = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi))),
            flowConfig = GameFlowConfig(),
            matchSeed = testMatchSeed(0),
            pendingTransition = PendingGameTransition.ConcludeRound(instance = 1L, previousTableState = table, winBasis = null),
            decisionRevision = 1L,
        )
        fixtures.gameRepo.setGame(concluded)

        fixtures.roundConclusionClaims.withScope(gameId) { scope ->
            scope.accept(RoundConclusionCredential.of(concluded, fixtures.gameRepo.getGameVersioned(gameId).version.loadGeneration))
            fixtures.gameRepo.reload()
            assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
            assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.getGame(gameId)?.pendingTransition)
        }
    }

    /** 驗證恢復本局以和牌結束的待完成流程時，依保存的和牌依據寫入摘要並開啟本局結算後的選擇，不發布和牌呈現。 */
    @Test
    fun `a concluded win is summarised from its stored basis on resume`() = runTest {
        val fixtures = Fixtures(
            ruleDecisionResolvers = RuleDecisionResolverRegistry().apply { register(TimedConfirmationResolver(setOf(RuleDecisionTiming.ROUND_END))) },
        )
        val winnerId = Uuid.random()
        val table = exhaustedWallTable(winnerId)
        val discarderId = table.players.last().id
        fixtures.gameRepo.setGame(
            game = Game(
                tableState = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.Win(setOf(winnerId)))),
                flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
                matchSeed = testMatchSeed(0),
                pendingTransition = PendingGameTransition.ConcludeRound(
                    instance = 1L,
                    previousTableState = table,
                    winBasis = ConcludedWinBasis("test:ron", setOf(winnerId), Uuid.random(), reactionSourcePlayerId = discarderId, responsiblePlayerIds = setOf(discarderId)),
                ),
                decisionRevision = 1L,
            ),
        )

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))

        val waiting = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(PendingGameTransition.AdvanceRound, waiting.pendingTransition)
        assertEquals(RuleDecisionTiming.ROUND_END, waiting.pendingRuleDecision?.timing)
        val summary = assertNotNull(waiting.roundCompletion)
        assertEquals("test:ron", summary.outcomeId)
        assertEquals(setOf(discarderId), summary.responsiblePlayerIds)
        assertTrue(fixtures.presentationPublisher.getPublishedWinPresentations(gameId).isEmpty())
    }

    /** 驗證恢復和牌後本局繼續的待完成流程時，回到局內並移除待完成流程，不排定換局。 */
    @Test
    fun `a concluded win that continues resumes the round on resume`() = runTest {
        val winnerId = Uuid.random()
        val table = exhaustedWallTable(winnerId)
        val nextId = table.players.last().id
        val fixtures = Fixtures(
            winRoundContinuationResolverRegistry = WinRoundContinuationResolverRegistry().apply {
                register(
                    resolver = object : WinRoundContinuationResolver {
                        override val id: String = "test:continue"
                        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI
                        override val priority: Int = 0

                        override fun resolve(context: WinRoundContinuationContext, ruleModule: MahjongRuleModule<*>): WinRoundDirective = WinRoundDirective.ContinueRound(
                            newlyFinishedPlayerIds = setOf(winnerId),
                            nextPlayerId = nextId,
                            settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
                        )
                    },
                )
                freeze()
            },
        )
        fixtures.gameRepo.setGame(
            game = Game(
                tableState = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.Win(setOf(winnerId)))),
                flowConfig = GameFlowConfig(),
                matchSeed = testMatchSeed(0),
                pendingTransition = PendingGameTransition.ConcludeRound(
                    instance = 1L,
                    previousTableState = table,
                    winBasis = ConcludedWinBasis("test:tsumo", setOf(winnerId), Uuid.random(), reactionSourcePlayerId = null, responsiblePlayerIds = emptySet()),
                ),
                decisionRevision = 1L,
            ),
        )

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))

        val continued = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertNull(continued.pendingTransition)
        assertNull(continued.roundCompletion)
        assertEquals(table.roundSerial, continued.tableState.roundSerial)
        assertEquals(setOf(winnerId), continued.tableState.finishedPlayerIds)
        assertTrue(continued.tableState.turnPhase !is TurnPhase.RoundOver)
        assertTrue(fixtures.presentationPublisher.getPublishedWinPresentations(gameId).isEmpty())
        assertFalse(fixtures.coordinator.resumePendingGameTransition(gameId))
    }

    /** 驗證流局結算呈現發布失敗時只留下診斷，對局不中止，照常排定換局並釋放結算預備。 */
    @Test
    fun `a failed draw presentation is reported and the round still moves on`() = runTest {
        val fixtures = Fixtures()
        val failure = IllegalStateException("presentation failed")
        fixtures.presentationPublisher.onPublishExhaustiveDrawSettlement = { throw failure }
        val table = exhaustedWallTable(Uuid.random())
        fixtures.gameRepo.setGame(
            game = Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), pendingTransition = PendingGameTransition.SettleExhaustiveDraw),
        )

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))

        assertEquals(0, fixtures.abortCount)
        val scheduled = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(PendingGameTransition.AdvanceRound, scheduled.pendingTransition)
        assertNotNull(scheduled.roundCompletion)
        assertEquals(listOf(failure), fixtures.diagnostics.cleanupFailures.map { it.failure })
        assertFalse(fixtures.presentationPublisher.isRoundConclusionReserved(gameId))
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertEquals(table.roundSerial + 1, fixtures.gameRepo.getGame(gameId)?.tableState?.roundSerial)
    }

    /** 驗證本局結算後的選擇違反規則契約時，只由開窗的用例中止一次，協調器不再按場次中止。 */
    @Test
    fun `a round end contract violation after the draw settlement aborts the match once`() = runTest {
        val fixtures = Fixtures(ruleDecisionResolvers = singleResolverRegistry(UntimedConfirmationResolver(RuleDecisionTiming.ROUND_END)))
        val table = exhaustedWallTable(Uuid.random())
        fixtures.gameRepo.setGame(
            game = Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), pendingTransition = PendingGameTransition.SettleExhaustiveDraw),
        )

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))

        assertEquals(1, fixtures.abortCount)
        val aborted = assertNotNull(fixtures.abortedGame)
        assertEquals(PendingGameTransition.BeginRoundEndDecision(aborted.decisionRevision), aborted.pendingTransition)
        assertNull(fixtures.gameRepo.getGame(gameId))
    }

    /**
     * 驗證沒有開啟結算前選擇時，排定的一般流局結算一提交就已持有本局結算的呈現預備：這時的其他接續被擋下，
     * 由這次摸牌結算一次並發布結算呈現。
     */
    @Test
    fun `a resume right after the draw settlement is scheduled is held back by the reservation`() = runTest {
        var settlementCalls = 0
        val busyGate = RoundConclusionReservationBusyGate()
        val fixtures = Fixtures(busyGate = busyGate, ruleModuleDecorator = countingExhaustiveDraw { settlementCalls++ })
        busyGate.publisher = fixtures.presentationPublisher
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
        val competingResumes = mutableListOf<Boolean>()
        fixtures.gameRepo.afterUpdateGame = {
            val scheduled = fixtures.gameRepo.getGame(gameId)?.pendingTransition == PendingGameTransition.SettleExhaustiveDraw
            if (scheduled && competingResumes.isEmpty()) competingResumes += fixtures.coordinator.resumePendingGameTransition(gameId)
        }

        assertWallExhausted(fixtures, gameId) { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome }

        assertEquals(listOf(false), competingResumes)
        assertEquals(1, settlementCalls)
        assertNotNull(fixtures.presentationPublisher.getPublishedExhaustiveDrawSettlement(gameId))
        assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.getGame(gameId)?.pendingTransition)
        assertFalse(fixtures.presentationPublisher.isRoundConclusionReserved(gameId))
    }

    /** 驗證結算前的選擇關閉後、原提交返回前由恢復流程完成流局結算時，提交不再銜接本局結束，結算與呈現都只一次。 */
    @Test
    fun `a submission whose draw settlement was taken by a resume does not follow up the round again`() = runTest {
        var settlementCalls = 0
        var drawPresentations = 0
        val fixtures = Fixtures(
            ruleDecisionResolvers = singleResolverRegistry(TimedConfirmationResolver(setOf(RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW), "test:coordinator-rule")),
            ruleModuleDecorator = countingExhaustiveDraw { settlementCalls++ },
        )
        fixtures.presentationPublisher.onPublishExhaustiveDrawSettlement = { drawPresentations++ }
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)), matchSeed = testMatchSeed(0)))
        assertWallExhausted(fixtures, gameId) { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome }
        val window = assertNotNull(fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision)
        val competingResumes = mutableListOf<Boolean>()
        fixtures.gameRepo.afterUpdateGame = {
            val game = fixtures.gameRepo.peekGame(gameId)
            val settlementWaits = game?.pendingTransition == PendingGameTransition.SettleExhaustiveDraw && game.pendingRuleDecision == null
            if (settlementWaits && competingResumes.isEmpty()) competingResumes += fixtures.coordinator.resumePendingGameTransition(gameId)
        }

        assertEquals(Outcome.Success(Unit), fixtures.coordinator.dispatch(gameId, playerId, GameCommand.SubmitRuleDecision(window.id, RuleDecisionSubmission.Confirmed)).outcome)

        assertEquals(listOf(true), competingResumes)
        assertEquals(1, settlementCalls)
        assertEquals(1, drawPresentations)
        assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.getGame(gameId)?.pendingTransition)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /** 驗證一般流局結算前的選擇直接成立和牌時，本局以和牌結算並排定換局，不再進行一般流局結算。 */
    @Test
    fun `a win chosen before the exhaustive draw settlement ends the round without the draw`() = runTest {
        val fixtures = Fixtures(ruleDecisionResolvers = singleResolverRegistry(WinBeforeDrawResolver()))
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)), matchSeed = testMatchSeed(0)))

        assertWallExhausted(fixtures, gameId) { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome }
        val window = assertNotNull(fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision)
        assertEquals(Outcome.Success(Unit), fixtures.coordinator.dispatch(gameId, playerId, GameCommand.SubmitRuleDecision(window.id, RuleDecisionSubmission.Confirmed)).outcome)

        val settled = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(RoundCompletionClassification.WIN, settled.roundCompletion?.classification)
        assertEquals(PendingGameTransition.AdvanceRound, settled.pendingTransition)
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertNull(fixtures.presentationPublisher.getPublishedExhaustiveDrawSettlement(gameId))
    }

    /** 驗證一般流局結算前的選擇直接成立和牌且本局繼續時，不留下一般流局結算，其他玩家照常行動。 */
    @Test
    fun `a continuing win chosen before the exhaustive draw settlement leaves no draw pending`() = runTest {
        val fixtures = Fixtures(
            winRoundContinuationResolverRegistry = continuingWinRegistry(ContinuingWinSettlementDetail.WINNER_DETAILS),
            ruleDecisionResolvers = singleResolverRegistry(WinBeforeDrawResolver()),
        )
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)), matchSeed = testMatchSeed(0)))

        assertWallExhausted(fixtures, gameId) { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome }
        val window = assertNotNull(fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision)
        assertEquals(Outcome.Success(Unit), fixtures.coordinator.dispatch(gameId, playerId, GameCommand.SubmitRuleDecision(window.id, RuleDecisionSubmission.Confirmed)).outcome)

        val continued = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertNull(continued.pendingTransition)
        assertNull(continued.roundCompletion)
        assertEquals(setOf(playerId), continued.tableState.finishedPlayerIds)
        assertFalse(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertNull(fixtures.presentationPublisher.getPublishedExhaustiveDrawSettlement(gameId))
    }

    /** 驗證結算前的選擇成立和牌且本局繼續後，牌山再次摸完時重新排定一般流局，只結算一次並接著收尾。 */
    @Test
    fun `a draw after a continuing win chosen before the settlement is settled once`() = runTest {
        var settlementCalls = 0
        val fixtures = Fixtures(
            winRoundContinuationResolverRegistry = continuingWinRegistry(
                settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
                ruleModuleId = "test:coordinator-rule",
            ),
            ruleDecisionResolvers = singleResolverRegistry(WinBeforeDrawResolver(ruleModuleId = "test:coordinator-rule", opensOnce = true)),
            ruleModuleDecorator = countingExhaustiveDraw { settlementCalls++ },
        )
        val playerId = Uuid.random()
        val table = exhaustedWallTable(playerId)
        val start = Game(tableState = table, flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)), matchSeed = testMatchSeed(0))
        fixtures.gameRepo.setGame(start)

        assertWallExhausted(fixtures, gameId) { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome }
        val window = assertNotNull(fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision)
        assertEquals(Outcome.Success(Unit), fixtures.coordinator.dispatch(gameId, playerId, GameCommand.SubmitRuleDecision(window.id, RuleDecisionSubmission.Confirmed)).outcome)
        val continued = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertNull(continued.pendingTransition)
        assertTrue(continued.isSameRoundAs(start))
        val nextPlayerId = continued.tableState.players[continued.tableState.currentPlayerIndex].id
        assertNotEquals(playerId, nextPlayerId)

        assertWallExhausted(fixtures, gameId) { fixtures.coordinator.dispatchThenDrive(gameId, nextPlayerId, GameCommand.Draw) }

        val after = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertIs<RoundConclusion.ExhaustiveDraw>(assertIs<TurnPhase.RoundOver>(after.tableState.turnPhase).conclusion)
        assertEquals(PendingGameTransition.ReturnToRoom, after.pendingTransition)
        assertNotNull(fixtures.presentationPublisher.getPublishedExhaustiveDrawSettlement(gameId))
        assertEquals(1, settlementCalls)
    }

    /** 驗證摸牌結算流局後，本局結算後的選擇違反規則契約時只中止一次，摸牌保留牌山摸完的回報，銜接回報中止。 */
    @Test
    fun `a round end contract violation after a draw settles the round is reported to the draw`() = runTest {
        val fixtures = Fixtures(ruleDecisionResolvers = singleResolverRegistry(UntimedConfirmationResolver(RuleDecisionTiming.ROUND_END)))
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw)

        assertIs<GameError.WallExhausted>(assertIs<Outcome.Error<GameError>>(result.outcome).error)
        assertIs<CommandFollowUp.Aborted>(result.followUp)
        assertEquals(1, fixtures.abortCount)
        val aborted = assertNotNull(fixtures.abortedGame)
        assertEquals(PendingGameTransition.BeginRoundEndDecision(aborted.decisionRevision), aborted.pendingTransition)
        assertNull(fixtures.gameRepo.getGame(gameId))
    }

    /** 驗證一般流局結算前的選擇違反規則契約時，以牌山摸完的意圖中止一次，摸牌保留牌山摸完的回報，銜接回報中止。 */
    @Test
    fun `a contract violation before the draw settlement aborts the match once`() = runTest {
        val fixtures = Fixtures(ruleDecisionResolvers = singleResolverRegistry(UntimedConfirmationResolver(RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW)))
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw)

        assertIs<GameError.WallExhausted>(assertIs<Outcome.Error<GameError>>(result.outcome).error)
        assertIs<CommandFollowUp.Aborted>(result.followUp)
        assertEquals(1, fixtures.abortCount)
        val aborted = assertNotNull(fixtures.abortedGame)
        assertEquals(PendingGameTransition.ResolveExhaustedWall(aborted.decisionRevision), aborted.pendingTransition)
        assertNull(fixtures.gameRepo.getGame(gameId))
    }

    /**
     * 包裝日麻模組，每次一般流局結算時呼叫 [onSettlement]。
     *
     * @param onSettlement 每次結算時執行的動作。
     * @return 給 [Fixtures] 使用的規則模組包裝。
     */
    private fun countingExhaustiveDraw(onSettlement: () -> Unit): (RiichiRuleModule) -> MahjongRuleModule<RiichiRuleConfig> = { delegate ->
        object : MahjongRuleModule<RiichiRuleConfig> by delegate {
            /** 計算一次正式流局結算，記錄被呼叫的次數。 */
            override fun declareExhaustiveDraw(tableState: TableState) = delegate.declareExhaustiveDraw(tableState).also { onSettlement() }
        }
    }

    /**
     * 只在本局結算後開窗、而且開窗時失敗的規則選擇；失敗之前先執行 [beforeFailure]。
     *
     * @param beforeFailure 開窗失敗之前執行的動作，例如模擬同場另一個工作先提交。
     * @return 規則選擇解析器註冊中心。
     */
    private fun failingRoundEndWindow(beforeFailure: () -> Unit): RuleDecisionResolverRegistry = RuleDecisionResolverRegistry().apply {
        register(
            resolver = object : RuleDecisionResolver {
                override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

                override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? {
                    if (timing != RuleDecisionTiming.ROUND_END) return null
                    beforeFailure()
                    error("test round end window failure")
                }

                override fun resolve(tableState: TableState, decision: PendingRuleDecision, ruleModule: MahjongRuleModule<*>) = RuleDecisionResolution(tableState, null)
            },
        )
        freeze()
    }

    /**
     * 第一次寫入排定的一般流局結算後，立刻把對局換成下一個開局世代，讓排定的結算不再屬於目前的局面。
     *
     * @receiver 測試環境。
     * @return 換上的對局；換上之前為 null。
     */
    private fun Fixtures.overtakeScheduledDrawSettlement(): Ref<Game?> {
        val changed = Ref<Game?>(null)
        gameRepo.afterUpdateGame = {
            val current = checkNotNull(gameRepo.getGame(gameId))
            if (changed.value == null && current.pendingTransition == PendingGameTransition.SettleExhaustiveDraw) {
                changed.value = current.copy(openingGeneration = current.openingGeneration + 1).also(gameRepo::setGame)
            }
        }
        return changed
    }

    /**
     * 第一筆寫入後讓 [interruptsAfter] 成立時，在那筆寫入返回之前模擬中斷。只中斷一次。
     *
     * @param interruptsAfter 由寫入後的對局判斷是否中斷。
     */
    private fun Fixtures.interruptOnceAfterWriting(interruptsAfter: (Game?) -> Boolean) {
        gameRepo.afterUpdateGame = {
            if (interruptsAfter(gameRepo.peekGame(gameId))) {
                gameRepo.afterUpdateGame = null
                throw CancellationException("interrupted after the write")
            }
        }
    }

    /** 第一次寫入掛著 [PendingGameTransition.BeginRoundEndDecision] 的對局後模擬中斷，之後的寫入照常。 */
    private fun Fixtures.interruptOnceAfterWritingRoundEndDecision() {
        var interrupted = false
        gameRepo.afterUpdateGame = {
            if (!interrupted && gameRepo.peekGame(gameId)?.pendingTransition is PendingGameTransition.BeginRoundEndDecision) {
                interrupted = true
                throw CancellationException("interrupted after writing the round end decision")
            }
        }
    }

    /** 驗證本局結算後的視窗關閉、尚未換局時，摸牌會被拒絕，不會重新開啟流局前的選擇或再結算一次。 */
    @Test
    fun `test a draw after the round end window closes is rejected until the next round`() = runTest {
        val fixtures = Fixtures(
            ruleDecisionResolvers = RuleDecisionResolverRegistry().apply { register(TimedConfirmationResolver(setOf(RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW, RuleDecisionTiming.ROUND_END))) },
        )
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)), matchSeed = testMatchSeed(0)))
        fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome
        val drawWindow = assertNotNull(fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision)
        fixtures.coordinator.dispatch(gameId, playerId, GameCommand.SubmitRuleDecision(drawWindow.id, RuleDecisionSubmission.Confirmed)).outcome
        fixtures.coordinator.resumePendingGameTransition(gameId)
        val roundEndWindow = assertNotNull(fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision)
        fixtures.coordinator.dispatch(gameId, playerId, GameCommand.SubmitRuleDecision(roundEndWindow.id, RuleDecisionSubmission.Confirmed)).outcome

        val draw = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome

        assertEquals(Outcome.Error(GameError.UnsupportedAction(gameId, playerId)), draw)
        val waiting = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertNull(waiting.pendingRuleDecision)
        assertEquals(PendingGameTransition.AdvanceRound, waiting.pendingTransition)
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertTrue(fixtures.gameRepo.getTableState(gameId)!!.tileWall.remainingCount > 0, "The next round should have started.")
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /** 驗證逾時自動送出流局前的選擇後，排定的結算完成前摸牌會被拒絕，不會再問一次。 */
    @Test
    fun `test a draw after a timed out choice is rejected until the draw is settled`() = runTest {
        val fixtures = Fixtures(
            ruleDecisionResolvers = RuleDecisionResolverRegistry().apply { register(TimedConfirmationResolver(setOf(RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW))) },
        )
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)), matchSeed = testMatchSeed(0)))
        fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome
        assertNotNull(fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision)
        fixtures.coordinator.driveAutomatedPlayers(gameId)
        fixtures.clock.now += 31_000.milliseconds
        assertEquals(listOf(playerId), fixtures.decisionTimerManager.claimTimedOutDecisions(onClaimed = { _, _ -> }).map { it.playerId })
        fixtures.coordinator.driveAutomatedPlayers(gameId)
        val submitted = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertNull(submitted.pendingRuleDecision)
        assertEquals(PendingGameTransition.SettleExhaustiveDraw, submitted.pendingTransition)
        assertTrue(playerId !in submitted.forcedAutoPlayPlayerIds)

        val draw = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome

        assertEquals(Outcome.Error(GameError.UnsupportedAction(gameId, playerId)), draw)
        assertNull(fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision)
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertNotNull(fixtures.gameRepo.getGame(gameId)?.roundCompletion)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /** 換局時新局的局前選擇違反規則契約：協調器只經換局用例以讀到的對局中止一次，不再按場次中止，也不寫入新局。 */
    @Test
    fun `a round start contract violation during the round change aborts the match once`() = runTest {
        val fixtures = Fixtures(ruleDecisionResolvers = singleResolverRegistry(RoundStartUntimedResolver))
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))

        fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome
        fixtures.coordinator.resumePendingGameTransition(gameId)

        assertEquals(1, fixtures.abortCount)
        assertEquals(PendingGameTransition.AdvanceRound, fixtures.abortedGame?.pendingTransition)
        assertNull(fixtures.gameRepo.getGame(gameId))
    }

    /**
     * 確認 [dispatch] 回傳牌山摸完的回饋，而且它的依據是分派前讀到的對局。
     *
     * @param fixtures 測試環境。
     * @param gameId 對局識別碼。
     * @param dispatch 分派命令。
     */
    private suspend fun assertWallExhausted(fixtures: Fixtures, gameId: Uuid, dispatch: suspend () -> Outcome<Unit, GameError>?) {
        val basis = RoundDecisionBasis.of(checkNotNull(fixtures.gameRepo.getGame(gameId)))
        assertEquals(Outcome.Error(GameError.WallExhausted(gameId, basis)), dispatch())
    }

    /**
     * 建立牌山已摸完、輪到 [playerId] 摸牌的兩人桌。
     *
     * @param playerId 莊家，也是下一個摸牌的玩家。
     * @return 下一次摸牌就會流局的桌況。
     */
    private fun exhaustedWallTable(playerId: Uuid): TableState = FakeRiichiTableStateFactory.create(
        id = gameId,
        players = listOf(
            FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST),
            FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH),
        ),
        config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
        tileWall = TileWall(emptyList()),
        currentPlayerIndex = 0,
    )

    /** 驗證規則不在一般流局結算前開啟選擇時，流局立即結算，只在本局結算後等待確認。 */
    @Test
    fun `test exhaustive draw settles immediately when the rule opens no window before it`() = runTest {
        val fixtures = Fixtures(
            ruleDecisionResolvers = RuleDecisionResolverRegistry().apply { register(TimedConfirmationResolver(setOf(RuleDecisionTiming.ROUND_END))) },
        )
        val playerId = Uuid.random()
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(
                FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST),
                FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH),
            ),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            tileWall = TileWall(emptyList()),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)), matchSeed = testMatchSeed(0)))

        fixtures.coordinator.dispatchThenDrive(gameId, playerId, GameCommand.Draw)

        val game = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertNotNull(game.roundCompletion)
        assertEquals(RuleDecisionTiming.ROUND_END, game.pendingRuleDecision?.timing)
        assertEquals(PendingGameTransition.AdvanceRound, game.pendingTransition)
    }

    /** 驗證規則不支援一般流局結算時，會以明確原因中止對局，不偽造流局或換局結果。 */
    @Test
    fun `test wall exhausted does not chain advance round when exhaustive draw is unsupported`() = runTest {
        val fixtures = Fixtures(ruleModuleDecorator = ::MissingExhaustiveDrawSettlementRuleModule)
        val playerId = Uuid.random()
        val player = FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(player),
            config = RiichiRuleConfig(),
            tileWall = TileWall(emptyList()),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw)

        assertIs<GameError.WallExhausted>(assertIs<Outcome.Error<GameError>>(result.outcome).error)
        assertEquals(CommandFollowUp.Aborted(GameAbortReasonIds.MISSING_DRAW_SETTLEMENT), result.followUp)
        assertEquals(GameAbortReasonIds.MISSING_DRAW_SETTLEMENT, fixtures.abortReason)
        assertNull(fixtures.gameRepo.getGame(gameId))
    }

    /** 規則程式本身拋出例外時，以規則執行失敗中止，診斷附上指出出錯位置的完整堆疊。 */
    @Test
    fun `test unexpected rule failure aborts with its stack trace in the diagnostic`() = runTest {
        val fixtures = Fixtures(ruleModuleDecorator = ::ThrowingExhaustiveDrawRuleModule)
        val playerId = Uuid.random()
        val player = FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(player),
            config = RiichiRuleConfig(),
            tileWall = TileWall(emptyList()),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw)

        assertIs<GameError.WallExhausted>(assertIs<Outcome.Error<GameError>>(result.outcome).error)
        assertEquals(CommandFollowUp.Aborted(GameAbortReasonIds.RULE_EXECUTION_FAILED), result.followUp)
        val diagnostic = assertNotNull(fixtures.abortDiagnostic)
        assertTrue(THROWING_RULE_MESSAGE in diagnostic, diagnostic)
        assertTrue("${ThrowingExhaustiveDrawRuleModule::class.simpleName}.declareExhaustiveDraw" in diagnostic, diagnostic)
    }

    /** 規則程式中途被取消時，取消往外傳，不當成規則失敗中止對局，即使失敗政策把它當成可隔離。 */
    @Test
    fun `test cancellation during a guarded rule step propagates instead of aborting`() = runTest {
        val fixtures = Fixtures(ruleModuleDecorator = ::CancellingExhaustiveDrawRuleModule, failurePolicy = ISOLATE_EVERY_FAILURE)
        val playerId = Uuid.random()
        val player = FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(player),
            config = RiichiRuleConfig(),
            tileWall = TileWall(emptyList()),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table)

        assertFailsWith<CancellationException> { fixtures.coordinator.dispatchThenDrive(gameId, playerId, GameCommand.Draw) }

        assertNull(fixtures.abortReason)
        assertNotNull(fixtures.gameRepo.getGame(gameId))
    }

    /** AI 決策中途被取消時，自動推進把取消往外傳，不中止對局，即使失敗政策把它當成可隔離。 */
    @Test
    fun `test cancellation during an automated step propagates instead of aborting`() = runTest {
        val fixtures = Fixtures(extraStrategies = mapOf(CANCELLING_STRATEGY_KEY to CancellingStrategy), failurePolicy = ISOLATE_EVERY_FAILURE)
        val aiId = Uuid.random()
        val ai = FakeMahjongPlayerFactory.create(
            id = aiId,
            initialSeat = Wind.EAST,
            hand = Hand(lastDrawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5))),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(ai, FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table, mapOf(aiId to CANCELLING_STRATEGY_KEY))

        assertFailsWith<CancellationException> { fixtures.coordinator.advanceAutomatedPlayerStep(gameId) }

        assertNull(fixtures.abortReason)
        assertNotNull(fixtures.gameRepo.getGame(gameId))
    }

    /** 規則 AI 決策中途被取消時，取消往外傳，不提交預設值，也不中止對局，即使失敗政策把它當成可隔離。 */
    @Test
    fun `cancellation during a rule ai decision propagates instead of aborting`() = runTest {
        val fixtures = Fixtures(
            extraStrategies = mapOf(CANCELLING_STRATEGY_KEY to CancellingStrategy),
            ruleDecisionResolvers = confirmationResolvers(),
            failurePolicy = ISOLATE_EVERY_FAILURE,
        )
        val aiId = Uuid.random()
        val seeded = fixtures.seedRuleDecision(players = listOf(Uuid.random(), aiId), participants = listOf(aiId), strategyKeys = mapOf(aiId to CANCELLING_STRATEGY_KEY))

        assertFailsWith<CancellationException> { fixtures.coordinator.advanceAutomatedPlayerStep(gameId) }

        assertEquals(0, fixtures.abortCount)
        assertEquals(seeded.pendingRuleDecision, fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision)
    }

    // ---- 四槓散了：捨牌後收斂 ----

    /**
     * 為每種指定牌建立一組暗槓。
     *
     * @param tileValues 各組暗槓的牌種。
     * @return 與輸入順序相同的暗槓列表。
     */
    private fun kanMeldsOf(vararg tileValues: Tile): List<Meld> = tileValues.map { tile ->
        val tiles = List(4) { FakeIdentifiedTileFactory.create(tile) }
        Meld(MeldType.ClosedKan, tiles, sourceTile = null, sourceDirection = RelativeDirection.Self, publiclyRevealedTileIds = tiles.map { it.id }.toSet(), faceDownTileIds = setOf(tiles.first().id, tiles.last().id))
    }

    /**
     * 建立兩位玩家各有兩槓、莊家待捨牌的四槓散了情境。
     *
     * @param dealerId 莊家識別碼。
     * @param otherId 另一位持有槓子的玩家。
     * @param dealerLastDrawn 莊家待捨出的摸牌。
     * @return 尚未執行最後捨牌的測試桌況。
     */
    private fun suukanNagareTable(dealerId: Uuid, otherId: Uuid, dealerLastDrawn: IdentifiedTile): TableState {
        val completedKan = GameAction.Kan(
            type = GameAction.KanType.CLOSED_KAN,
            tileId = Uuid.random(),
            withTiles = List(3) { Uuid.random() },
        )
        val dealer = FakeMahjongPlayerFactory.create(
            id = dealerId,
            initialSeat = Wind.EAST,
            hand = Hand(melds = kanMeldsOf(Tile.Honor.East, Tile.Honor.South), lastDrawn = dealerLastDrawn),
        ).recordAction(completedKan).recordAction(GameAction.Draw)
        val other = FakeMahjongPlayerFactory.create(
            id = otherId,
            initialSeat = Wind.SOUTH,
            hand = Hand(melds = kanMeldsOf(Tile.Honor.West, Tile.Honor.North)),
        )
        return FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(dealer, other),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            currentPlayerIndex = 0,
        )
    }

    /**
     * 驗證四槓散了成立（4 個槓子分屬不同玩家）時，[GameCommand.Discard] 會先正常執行，再由通用
     * 本局結束流程收斂並開下一局。莊家固定連莊（`comboCount + 1`、莊家方位不變）。
     */
    @Test
    fun `test completed discard is followed by suukan nagare when pending`() = runTest {
        val fixtures = Fixtures()
        val dealerId = Uuid.random()
        val otherId = Uuid.random()
        val lastDrawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        fixtures.gameRepo.setTableState(suukanNagareTable(dealerId, otherId, lastDrawn))

        val result = fixtures.coordinator.dispatchThenDrive(gameId, dealerId, GameCommand.Discard(lastDrawn.id))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertEquals(1, newState.comboCount, "Suukan nagare is an abortive draw; the dealer always repeats.")
        assertEquals(Wind.EAST, newState.players.first { it.id == dealerId }.seatWind)
        assertTrue(newState.players.first { it.id == dealerId }.hand.melds.isEmpty(), "A fresh hand should have no melds left over.")
    }

    /**
     * 驗證槓子總數未滿 4 個時，四槓散了不成立，[GameCommand.Discard] 正常執行（不被攔截）。
     */
    @Test
    fun `test discard command proceeds normally when suukan nagare is not pending`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val lastDrawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        val player = FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST, hand = Hand(lastDrawn = lastDrawn))
        val table = FakeRiichiTableStateFactory.create(id = gameId, players = listOf(player), config = RiichiRuleConfig(gameLength = RiichiGameLength.East), currentPlayerIndex = 0)
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.coordinator.dispatchThenDrive(gameId, playerId, GameCommand.Discard(lastDrawn.id))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertEquals(0, newState.comboCount, "No hand-ending event occurred; the round should not have advanced.")
        assertEquals(lastDrawn, newState.players.first { it.id == playerId }.discardPile.entries.single().tile)
    }

    // ---- 連莊/過莊：一定結束本局的命令 ----

    // 中中、發發發、白白白、123m、55p（大三元役滿，13 張立牌）
    private val daisangenTiles = listOf(
        Tile.Honor.Red, Tile.Honor.Red,
        Tile.Honor.Green, Tile.Honor.Green, Tile.Honor.Green,
        Tile.Honor.White, Tile.Honor.White, Tile.Honor.White,
        Tile.Numeric(Tile.Suit.Character, 1),
        Tile.Numeric(Tile.Suit.Character, 2),
        Tile.Numeric(Tile.Suit.Character, 3),
        Tile.Numeric(Tile.Suit.Dot, 5),
        Tile.Numeric(Tile.Suit.Dot, 5),
    )

    /** 非法 AI 命令只後備一次，且後備仍遵守指定捨牌，不重新詢問策略。 */
    @Test
    fun `invalid ai command falls back once to the required discard`() = runTest {
        val required = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val drawn = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val strategy = FixedCommandStrategy(GameCommand.Discard(Uuid.random()))
        val fixtures = Fixtures(
            extraStrategies = mapOf(FIXED_STRATEGY_KEY to strategy),
            ruleModuleDecorator = { delegate ->
                object : MahjongRuleModule<RiichiRuleConfig> by delegate {
                    /** 強制捨出立牌，確保後備不會直接摸切。 */
                    override fun discardableTileIds(tableState: TableState, player: MahjongPlayer): Set<Uuid> = setOf(required.id)
                }
            },
        )
        val player = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.EAST,
            hand = Hand(tiles = listOf(required), lastDrawn = drawn),
            components = riichiDeclarationComponents(),
        )
        fixtures.gameRepo.setTableState(
            state = FakeRiichiTableStateFactory.create(
                id = gameId,
                config = RiichiRuleConfig(),
                players = listOf(player, FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH, components = riichiDeclarationComponents())),
                currentPlayerIndex = 0,
            ),
            aiPlayerStrategyKeys = mapOf(player.id to FIXED_STRATEGY_KEY),
        )

        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        val current = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(required.id, current.tableState.players.first().discardPile.entries.single().tile.id)
        assertEquals(1, strategy.calls)
        assertNull(fixtures.abortReason)
    }

    /** 合法自摸卻缺少結算時，中止而不是回覆普通非法動作。 */
    @Test
    fun `legal tsumo without settlement aborts the match`() = runTest {
        assertMissingWinSettlementAborts(isTsumo = true)
    }

    /** 合法榮和卻缺少結算時，不留下全員回應完畢的反應視窗。 */
    @Test
    fun `legal ron without settlement aborts the match`() = runTest {
        assertMissingWinSettlementAborts(isTsumo = false)
    }

    /** 自摸結算向本場以外的玩家收款時，中止對局而不是只替贏家加分。 */
    @Test
    fun `tsumo settlement charging a player outside the game aborts the match`() = runTest {
        val fixtures = Fixtures(
            ruleModuleDecorator = { RewrittenWinSettlementRuleModule(it) { WinSettlementResult(1000, mapOf(Uuid.random() to 1000)) } },
        )

        assertWinSettlementAborts(fixtures, isTsumo = true, reasonId = GameAbortReasonIds.RULE_EXECUTION_FAILED)
    }

    /** 榮和結算讓分數超出整數範圍時，中止對局而不是讓分數正負反轉。 */
    @Test
    fun `ron settlement that overflows a score aborts the match`() = runTest {
        var discarderId: Uuid? = null
        val fixtures = Fixtures(
            ruleModuleDecorator = { module ->
                RewrittenWinSettlementRuleModule(module) { WinSettlementResult(Int.MAX_VALUE, mapOf(checkNotNull(discarderId) to Int.MAX_VALUE)) }
            },
        )

        assertWinSettlementAborts(
            fixtures = fixtures,
            isTsumo = false,
            reasonId = GameAbortReasonIds.RULE_EXECUTION_FAILED,
            onDiscarder = { discarderId = it },
        )
    }

    /** 建立確實有大三元的手牌，驗證結算失敗會經正式命令入口收尾。 */
    private suspend fun assertMissingWinSettlementAborts(isTsumo: Boolean) {
        assertWinSettlementAborts(
            fixtures = Fixtures(ruleModuleDecorator = ::MissingWinSettlementRuleModule),
            isTsumo = isTsumo,
            reasonId = GameAbortReasonIds.MISSING_WIN_SETTLEMENT,
        )
    }

    /**
     * 建立確實有大三元的手牌，送出自摸或榮和，驗證結算不合法時經正式命令入口中止對局。
     *
     * @param fixtures 使用指定規則模組的測試環境。
     * @param isTsumo 送出自摸還是榮和。
     * @param reasonId 預期的中止原因。
     * @param onDiscarder 取得放銃者識別碼，供規則產生結算。
     */
    private suspend fun assertWinSettlementAborts(
        fixtures: Fixtures,
        isTsumo: Boolean,
        reasonId: String,
        onDiscarder: (Uuid) -> Unit = {},
    ) {
        val winningTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val winner = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.EAST,
            hand = Hand(
                tiles = daisangenTiles.map { FakeIdentifiedTileFactory.create(it) },
                lastDrawn = winningTile.takeIf { isTsumo },
            ),
            components = riichiDeclarationComponents(),
        ).copy(score = 25000)
        val other = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.SOUTH,
            discardPile = if (isTsumo) FakeDiscardPile() else FakeDiscardPile().discardTile(winningTile),
            components = riichiDeclarationComponents(),
        ).copy(score = 25000)
        onDiscarder(other.id)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(winner, other),
            config = RiichiRuleConfig(),
            currentPlayerIndex = if (isTsumo) 0 else 1,
            pendingReaction = if (isTsumo) {
                null
            } else {
                PendingReaction(
                    discarderId = other.id,
                    tileId = winningTile.id,
                    eligiblePlayerIds = setOf(winner.id),
                    ronPlayerIds = setOf(winner.id),
                    id = Uuid.random(),
                )
            },
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.coordinator.dispatch(
            gameId = gameId,
            playerId = winner.id,
            command = if (isTsumo) {
                GameCommand.Tsumo
            } else {
                GameCommand.RespondToDiscard(GameAction.Ron(winningTile.id), checkNotNull(table.pendingReaction).id)
            },
        ).outcome

        assertEquals(Outcome.Error(GameError.MatchAborted(gameId, reasonId)), result)
        assertEquals(null, fixtures.gameRepo.getGame(gameId))
        assertTrue(fixtures.presentationPublisher.getPublishedWinPresentations(gameId).isEmpty())
    }

    /** 驗證使用預設後續判定時，自摸後換局：新的一局已發牌，動作紀錄已清空。 */
    @Test
    fun `test tsumo command chains advance round`() = runTest {
        val fixtures = Fixtures()
        val winnerId = Uuid.random()
        val winningTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val winner = FakeMahjongPlayerFactory.create(
            id = winnerId,
            initialSeat = Wind.EAST,
            hand = Hand(tiles = daisangenTiles.map { FakeIdentifiedTileFactory.create(it) }, lastDrawn = winningTile),
            discardPile = FakeDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        ).copy(score = 25000)
        val other = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH, components = riichiDeclarationComponents()).copy(score = 25000)
        val bystanders = listOf(Wind.WEST, Wind.NORTH).map { wind ->
            FakeMahjongPlayerFactory.create(initialSeat = wind, components = riichiDeclarationComponents()).copy(score = 25000)
        }
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(winner, other) + bystanders,
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.coordinator.dispatchThenDrive(gameId, winnerId, GameCommand.Tsumo)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertTrue(newState.players.first { it.id == winnerId }.actionHistory.isEmpty(), "A fresh hand's actionHistory should be empty.")
        assertEquals(1, newState.comboCount, "The winner is the dealer, so the dealer should repeat.")
        // 胡牌演出由 use case 交給 handoff、再由 coordinator 在取得 EndRound 後立即發布到所有玩家共用
        // 時間軸——這是既有規則一直以來的可觀察行為，只是呼叫點從 use case 內部移到了這裡。
        val celebrations = fixtures.presentationPublisher.getPublishedWinCelebrations(gameId)
        assertEquals(1, celebrations.size)
        assertEquals(winningTile.id, celebrations.single().winningTileId)
        assertTrue(celebrations.single().isTsumo)
        val published = fixtures.presentationPublisher.getPublishedWinPresentations(gameId).single()
        assertTrue(!published.roundContinues, "The round ended, so the whole presentation blocks every player.")
        val matchId = checkNotNull(fixtures.gameRepo.getGame(gameId)).matchId
        assertTrue(fixtures.presentationPublisher.getPresentedMatches(gameId).any { it.operation == "publishWinPresentation" })
        assertTrue(fixtures.presentationPublisher.getPresentedMatches(gameId).all { it.matchId == matchId })
        assertEquals(
            expected = listOf(listOf(WinPresentationSegment.CELEBRATION, WinPresentationSegment.SETTLEMENT)),
            actual = fixtures.presentationPublisher.getWinPresentationSegmentOrder(gameId),
            message = "Celebration must always be ordered before settlement.",
        )
        assertFalse(fixtures.winPresentationHandoff.hasStaged(gameId), "The handoff must be consumed.")
        fixtures.assertSingleSettlement(RoundSettlementKind.WIN)
    }

    /**
     * 自摸交易提交後通知接收者時發生不可隔離的錯誤，命令仍完成收尾：結算呈現照常發布、局間轉換照常排定，
     * 錯誤在收尾完成後才往外丟。之後平台的心跳照常接續到下一局。
     */
    @Test
    fun `a fatal failure after the tsumo commit still finishes the round before it is rethrown`() = runTest {
        val fixtures = Fixtures()
        val winnerId = Uuid.random()
        val winningTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val winner = FakeMahjongPlayerFactory.create(
            id = winnerId,
            initialSeat = Wind.EAST,
            hand = Hand(tiles = daisangenTiles.map { FakeIdentifiedTileFactory.create(it) }, lastDrawn = winningTile),
            discardPile = FakeDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        ).copy(score = 25000)
        val others = listOf(Wind.SOUTH, Wind.WEST, Wind.NORTH).map { wind ->
            FakeMahjongPlayerFactory.create(initialSeat = wind, components = riichiDeclarationComponents()).copy(score = 25000)
        }
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(winner) + others,
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table)
        fixtures.gameRepo.committedFactsFailure = PostCommitFatalError()

        assertFailsWith<PostCommitFatalError> { fixtures.coordinator.dispatch(gameId, winnerId, GameCommand.Tsumo).outcome }

        assertEquals(1, fixtures.presentationPublisher.getPublishedWinPresentations(gameId).size)
        assertFalse(fixtures.winPresentationHandoff.hasStaged(gameId), "The handoff must be consumed.")
        assertNotNull(fixtures.gameRepo.getGame(gameId)?.pendingTransition, "The round transition must be scheduled.")

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertTrue(newState.players.first { it.id == winnerId }.actionHistory.isEmpty(), "The next hand must be dealt.")
    }

    /**
     * 驗證規則模組登記了 [WinRoundContinuationResolver] 且回傳 [WinRoundDirective.ContinueRound]
     * 時，自摸不會結束本局：不銜接 `AdvanceRoundUseCase`（`pendingTransition` 維持 null、贏家的
     * `Tsumo` 記錄原樣保留，不會被新一手牌重置），改為原子套用 `finishedPlayerIds`／
     * `currentPlayerIndex` 的變化。
     */
    @Test
    fun `test tsumo command does not chain advance round when a resolver returns ContinueRound`() = runTest {
        val winnerId = Uuid.random()
        val otherId = Uuid.random()
        val winningTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        val fixtures = runContinuingWinTsumo(
            winnerId = winnerId,
            otherId = otherId,
            winningTile = winningTile,
            settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
        )
        val game = fixtures.gameRepo.getGame(gameId)!!
        assertEquals(null, game.pendingTransition, "ContinueRound must not chain AdvanceRound.")
        val newState = game.tableState
        assertTrue(
            actual = newState.players.first { it.id == winnerId }.actionHistory.any { it is GameAction.Tsumo },
            message = "The hand did not end, so the Tsumo record must not be reset by a fresh deal.",
        )
        assertEquals(setOf(winnerId), newState.finishedPlayerIds)
        assertEquals(1, newState.currentPlayerIndex, "Turn should be handed to nextPlayerId from the directive.")

        // FULL 模式：演出照樣發布，但改走中途胡牌專用時間軸——它不列入阻擋所有玩家的忙碌判定，因此其他仍在
        // 本局中的玩家可以繼續摸打，只有換局要等它播完。
        val published = fixtures.presentationPublisher.getPublishedWinPresentations(gameId).single()
        assertTrue(published.roundContinues, "A continuing win must tell the platform the round goes on.")
        assertTrue(
            actual = published.celebration.winners.any { it.cueIds.isNotEmpty() },
            message = "Daisangen is a yakuman, so this continuing win still carries a showcase reason.",
        )
        assertEquals(setOf(winnerId), published.winnerPlayerIds)
        assertEquals(
            expected = listOf(listOf(WinPresentationSegment.CELEBRATION, WinPresentationSegment.SETTLEMENT)),
            actual = fixtures.presentationPublisher.getWinPresentationSegmentOrder(gameId),
            message = "Celebration must always be ordered before settlement.",
        )
        assertFalse(fixtures.winPresentationHandoff.hasStaged(gameId), "The handoff must be consumed.")

        // 中途胡牌演出還在播時本局不該換局；播完後才會真的推進。
        fixtures.gameRepo.updateGame(gameId) { current ->
            current!!.copy(pendingTransition = PendingGameTransition.AdvanceRound) to Unit
        }
        fixtures.presentationBusyGate.setPresentingContinuingWin(gameId, true)
        assertTrue(!fixtures.coordinator.resumePendingGameTransition(gameId))
        fixtures.presentationBusyGate.setPresentingContinuingWin(gameId, false)
        assertTrue(
            actual = fixtures.coordinator.resumePendingGameTransition(gameId),
            message = "Once the queue drains, the pending round transition should finally run.",
        )
    }

    /** 驗證胡牌後本局繼續時，規則可以開啟選擇視窗，剩下的玩家要等視窗關閉才繼續摸打。 */
    @Test
    fun `test continuing win opens the win continues rule decision window`() = runTest {
        val winnerId = Uuid.random()
        val otherId = Uuid.random()
        val fixtures = runContinuingWinTsumo(
            winnerId = winnerId,
            otherId = otherId,
            winningTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red),
            settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
            ruleDecisionResolvers = RuleDecisionResolverRegistry().apply { register(TimedConfirmationResolver(setOf(RuleDecisionTiming.WIN_CONTINUES))) },
        )

        val game = assertNotNull(fixtures.gameRepo.getGame(gameId))
        val window = assertNotNull(game.pendingRuleDecision)
        assertEquals(RuleDecisionTiming.WIN_CONTINUES, window.timing)
        assertEquals(
            expected = RuleDecisionTiming.WIN_CONTINUES,
            actual = fixtures.gameRepo.historyDrafts.map { it.fact }.filterIsInstance<HistoryFact.RuleDecisionStarted>().single().timing,
        )
        assertEquals(setOf(winnerId), game.tableState.finishedPlayerIds)
        assertNull(game.pendingTransition)
        assertEquals(
            expected = Outcome.Error(GameError.UnsupportedAction(gameId, otherId)),
            actual = fixtures.coordinator.dispatch(gameId, otherId, GameCommand.Draw).outcome,
            message = "Play must wait for the window to close.",
        )
    }

    /** 驗證只顯示分數變動時，要求仍包含和牌呈現及展示理由，但省略贏家明細。 */
    @Test
    fun `test continuing win in brief mode only shrinks the settlement panel`() = runTest {
        val fixtures = runContinuingWinTsumo(
            winnerId = Uuid.random(),
            otherId = Uuid.random(),
            winningTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red),
            settlementDetail = ContinuingWinSettlementDetail.SCORE_CHANGES_ONLY,
        )

        val published = fixtures.presentationPublisher.getPublishedWinPresentations(gameId).single()
        assertFalse(published.settlement.includesWinnerDetails, "SCORE_CHANGES_ONLY must leave out the winner details.")
        assertTrue(published.roundContinues)
        assertEquals(
            expected = listOf(listOf(WinPresentationSegment.CELEBRATION, WinPresentationSegment.SETTLEMENT)),
            actual = fixtures.presentationPublisher.getWinPresentationSegmentOrder(gameId),
            message = "The win celebration is never skipped, whatever the settlement mode.",
        )
        // 手牌是大三元役滿：即使面板精簡，仍帶著展示理由。
        assertTrue(
            actual = published.celebration.winners.any { it.cueIds.isNotEmpty() },
            message = "A yakuman showcase reason must still be published even when the panel is brief.",
        )
    }

    /**
     * 規則把詳情留到本局結束時：
     *
     * - 中途胡牌只送出分數變化，完整結算存進對局。
     * - 結束本局的胡牌先帶上存下的結算的贏家詳情，再列出自己的完整結算，排行從本局開始合計。
     */
    @Test
    fun `test continuing win details wait for the round end`() = runTest {
        val firstWinnerId = Uuid.random()
        val secondWinnerId = Uuid.random()
        val fixtures = runContinuingWinTsumo(
            winnerId = firstWinnerId,
            otherId = secondWinnerId,
            winningTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red),
            settlementDetail = ContinuingWinSettlementDetail.DETAILS_AT_ROUND_END,
            endsAfterFirstWin = true,
        )

        val first = fixtures.presentationPublisher.getPublishedWinPresentations(gameId).single()
        assertFalse(first.settlement.includesWinnerDetails, "A continuing win shows only the score changes.")
        assertTrue(first.earlierWinSettlements.isEmpty())
        val deferred = assertNotNull(fixtures.gameRepo.getGame(gameId)).deferredWinSettlements.single()
        assertTrue(deferred.includesWinnerDetails)
        assertEquals(listOf(firstWinnerId), deferred.winners.map { it.playerId })
        assertEquals(first.settlement.ranking, deferred.ranking)

        fixtures.gameRepo.updateGame(gameId) { game ->
            val state = game!!.tableState
            val updated = state.players.map { player ->
                if (player.id == secondWinnerId) {
                    val tiles = daisangenTiles.map { FakeIdentifiedTileFactory.create(it) }
                    player.copy(hand = Hand(tiles = tiles, lastDrawn = FakeIdentifiedTileFactory.create(Tile.Honor.Red)))
                } else {
                    player
                }
            }
            game.copy(tableState = state.copy(players = updated, turnPhase = TurnPhase.AwaitingAction)) to Unit
        }
        fixtures.coordinator.dispatchThenDrive(gameId, secondWinnerId, GameCommand.Tsumo)

        val last = fixtures.presentationPublisher.getPublishedWinPresentations(gameId).last()
        assertFalse(last.roundContinues)
        assertEquals(listOf(deferred.copy(includesScoreRanking = false, winnerTotal = 2)), last.earlierWinSettlements)
        assertTrue(last.settlement.includesWinnerDetails)
        assertEquals(deferred.ranking.players.map { it.previousScore }, last.settlement.ranking.players.map { it.previousScore })
        assertEquals(listOf(secondWinnerId), last.settlement.winners.map { it.playerId })
    }

    /**
     * 胡牌時牌牆已摸不到下一張牌：
     *
     * - 這次只呈現胡牌演出，結算存進對局，即使規則要求當下列出贏家詳情。
     * - 下一位摸牌時牌牆摸完，本局結束的結算先列出存下的結算的贏家詳情，排行從本局開始合計。
     */
    @Test
    fun `test a continuing win on the last tile leaves its settlement to the round end`() = runTest {
        val winnerId = Uuid.random()
        val otherId = Uuid.random()
        val fixtures = continuingWinFixtures(
            winnerId = winnerId,
            otherId = otherId,
            winningTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red),
            settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
        )
        fixtures.gameRepo.updateGame(gameId) { game ->
            val state = game!!.tableState
            val reservedIds = state.reservedWallTiles.mapTo(mutableSetOf()) { it.id }
            game.copy(tableState = state.copy(tileWall = TileWall(emptyList()), physicalWallLayout = state.physicalWallLayout?.retainOnly(reservedIds))) to Unit
        }

        assertTrue(fixtures.coordinator.dispatchThenDrive(gameId, winnerId, GameCommand.Tsumo) is Outcome.Success)

        val published = fixtures.presentationPublisher.getPublishedWinPresentations(gameId).single()
        assertTrue(published.roundContinues)
        assertTrue(published.settlementAtRoundEnd, "The last tile leaves nothing to draw, so the settlement waits for the round end.")
        val deferred = assertNotNull(fixtures.gameRepo.getGame(gameId)).deferredWinSettlements.single()
        assertTrue(deferred.includesWinnerDetails)
        assertEquals(listOf(winnerId), deferred.winners.map { it.playerId })

        assertWallExhausted(fixtures, gameId) { fixtures.coordinator.dispatchThenDrive(gameId, otherId, GameCommand.Draw) }

        val draw = assertNotNull(fixtures.presentationPublisher.getPublishedExhaustiveDrawSettlement(gameId))
        assertTrue(draw.afterWins)
        assertEquals(listOf(deferred.copy(includesScoreRanking = false)), draw.earlierWinSettlements)
        assertEquals(
            expected = deferred.ranking.players.map { it.previousScore },
            actual = draw.players.map { it.ranking.previousScore },
            message = "The draw ranking counts from the start of the round.",
        )
    }

    /** 規則回報不倒牌時，自摸也不倒牌，結算不列贏家的手牌，贏家身上記下演出之後的擺法。 */
    @Test
    fun `test continuing win without reveal keeps the winner hand standing`() = runTest {
        val winnerId = Uuid.random()
        val fixtures = runContinuingWinTsumo(
            winnerId = winnerId,
            otherId = Uuid.random(),
            winningTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red),
            settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
            revealsWinnerHands = false,
        )

        val published = fixtures.presentationPublisher.getPublishedWinPresentations(gameId).single()
        assertFalse(published.celebration.revealsWinnerHands)
        assertTrue(published.settlement.winners.all { it.standingTileIds.isEmpty() && it.melds.isEmpty() })
        val winner = fixtures.gameRepo.getTableState(gameId)!!.players.single { it.id == winnerId }
        assertNotNull(winner.components[BuiltInPlayerComponents.WINNER_HAND])
    }

    /** 胡牌當下不倒牌、結算留到本局結束的胡牌，到時候的結算仍列出贏家胡牌當下的手牌。 */
    @Test
    fun `test a win settled at the round end lists the winner hand even without a reveal`() = runTest {
        val fixtures = runContinuingWinTsumo(
            winnerId = Uuid.random(),
            otherId = Uuid.random(),
            winningTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red),
            settlementDetail = ContinuingWinSettlementDetail.DETAILS_AT_ROUND_END,
            revealsWinnerHands = false,
        )

        val published = fixtures.presentationPublisher.getPublishedWinPresentations(gameId).single()
        assertFalse(published.celebration.revealsWinnerHands, "The table still keeps the winner hand standing.")
        val deferred = assertNotNull(fixtures.gameRepo.getGame(gameId)).deferredWinSettlements.single()
        assertTrue(deferred.winners.all { it.standingTileIds.isNotEmpty() })
    }

    // 234m 567m 234p 567p 5s（斷么九，13 張立牌）——一般役，**不是**役滿，因此不會有 showcase cue。
    private val tanyaoTiles = listOf(
        Tile.Numeric(Tile.Suit.Character, 2), Tile.Numeric(Tile.Suit.Character, 3), Tile.Numeric(Tile.Suit.Character, 4),
        Tile.Numeric(Tile.Suit.Character, 5), Tile.Numeric(Tile.Suit.Character, 6), Tile.Numeric(Tile.Suit.Character, 7),
        Tile.Numeric(Tile.Suit.Dot, 2), Tile.Numeric(Tile.Suit.Dot, 3), Tile.Numeric(Tile.Suit.Dot, 4),
        Tile.Numeric(Tile.Suit.Dot, 5), Tile.Numeric(Tile.Suit.Dot, 6), Tile.Numeric(Tile.Suit.Dot, 7),
        Tile.Numeric(Tile.Suit.Bamboo, 5),
    )

    /** 驗證一般役的中途和牌仍標記本局繼續，且不包含役滿展示理由。 */
    @Test
    fun `test ordinary continuing win does not need to pause the other players`() = runTest {
        val fixtures = runContinuingWinTsumo(
            winnerId = Uuid.random(),
            otherId = Uuid.random(),
            winningTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5)),
            settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
            handTiles = tanyaoTiles,
        )

        val published = fixtures.presentationPublisher.getPublishedWinPresentations(gameId).single()
        assertTrue(published.roundContinues)
        val celebration = assertNotNull(published.celebration)
        assertTrue(
            actual = celebration.winners.all { it.cueIds.isEmpty() },
            message = "Tanyao is not a yakuman, so no showcase reason should be resolved.",
        )
    }

    /** 驗證大三元中途和牌的呈現要求保留本局繼續標記與對應的役滿展示理由。 */
    @Test
    fun `test continuing win carrying a yakuman publishes its showcase reason`() = runTest {
        val fixtures = runContinuingWinTsumo(
            winnerId = Uuid.random(),
            otherId = Uuid.random(),
            winningTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red),
            settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
        )

        val published = fixtures.presentationPublisher.getPublishedWinPresentations(gameId).single()
        assertTrue(published.roundContinues, "The round continues, so most of this presentation must not block.")
        val celebration = assertNotNull(published.celebration)
        assertEquals(
            expected = listOf("mahjongcraft:riichi/yakuman/daisangen"),
            actual = celebration.winners.single().cueIds,
            message = "Daisangen is a yakuman, so the celebration must carry its showcase reason.",
        )
    }

    /** 本局繼續而且不倒牌的和牌不帶役滿展示理由，因為贏家還要用同一副手牌；結束本局的和牌不受影響。 */
    @Test
    fun `test a hidden continuing win publishes no showcase reason`() = runTest {
        val secondWinnerId = Uuid.random()
        val fixtures = runContinuingWinTsumo(
            winnerId = Uuid.random(),
            otherId = secondWinnerId,
            winningTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red),
            settlementDetail = ContinuingWinSettlementDetail.DETAILS_AT_ROUND_END,
            revealsWinnerHands = false,
            endsAfterFirstWin = true,
        )
        assertEquals(emptyList(), fixtures.presentationPublisher.getPublishedWinPresentations(gameId).single().celebration.winners.single().cueIds)

        fixtures.gameRepo.updateGame(gameId) { game ->
            val state = game!!.tableState
            val hand = Hand(tiles = daisangenTiles.map { FakeIdentifiedTileFactory.create(it) }, lastDrawn = FakeIdentifiedTileFactory.create(Tile.Honor.Red))
            val players = state.players.map { if (it.id == secondWinnerId) it.copy(hand = hand) else it }
            game.copy(tableState = state.copy(players = players, turnPhase = TurnPhase.AwaitingAction)) to Unit
        }
        fixtures.coordinator.dispatchThenDrive(gameId, secondWinnerId, GameCommand.Tsumo)

        val last = fixtures.presentationPublisher.getPublishedWinPresentations(gameId).last()
        assertFalse(last.roundContinues)
        assertTrue("mahjongcraft:riichi/yakuman/daisangen" in last.celebration.winners.single().cueIds)
    }

    /**
     * 驗證同一局內連續兩次中途胡牌各自送出一次完整呈現請求，順序與贏家都正確——排隊播放本身由平台的
     * 呈現時間軸負責（見 `ServerThreadGamePresentationPublisher`），這裡驗證的是 flow 層確實逐次送出、
     * 沒有把兩次合併或漏掉任何一次。
     */
    @Test
    fun `test consecutive continuing wins each publish their own presentation in order`() = runTest {
        val firstWinnerId = Uuid.random()
        val secondWinnerId = Uuid.random()
        val fixtures = runContinuingWinTsumo(
            winnerId = firstWinnerId,
            otherId = secondWinnerId,
            winningTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red),
            settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
        )
        // 第二位玩家接著自摸：沿用同一份 fixtures（含同一個 resolver registry）再跑一次。
        val secondWinningTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
        fixtures.gameRepo.updateGame(gameId) { game ->
            val state = game!!.tableState
            val updated = state.players.map { player ->
                if (player.id == secondWinnerId) {
                    player.copy(hand = Hand(tiles = daisangenTiles.map { FakeIdentifiedTileFactory.create(it) }, lastDrawn = secondWinningTile))
                } else {
                    player
                }
            }
            game.copy(tableState = state.copy(players = updated, turnPhase = TurnPhase.AwaitingAction)) to Unit
        }

        fixtures.coordinator.dispatchThenDrive(gameId, secondWinnerId, GameCommand.Tsumo)

        val published = fixtures.presentationPublisher.getPublishedWinPresentations(gameId)
        assertEquals(2, published.size, "Each continuing win must publish its own presentation, never merged.")
        assertEquals(setOf(firstWinnerId), published[0].winnerPlayerIds)
        assertEquals(setOf(secondWinnerId), published[1].winnerPlayerIds)
        assertEquals(
            expected = List(2) { listOf(WinPresentationSegment.CELEBRATION, WinPresentationSegment.SETTLEMENT) },
            actual = fixtures.presentationPublisher.getWinPresentationSegmentOrder(gameId),
            message = "Celebration must precede settlement within every publish.",
        )
    }

    /**
     * 每次胡牌都判定本局繼續的續局 registry：本次贏家完成，輪到第一位仍在局中的其他玩家。
     *
     * @param settlementDetail 結算要求保留的明細範圍。
     * @param revealsWinnerHands 回報的胡牌當下是否倒牌。
     * @param endsAfterFirstWin 已有玩家胡過時，下一次胡牌是否結束本局。
     * @param ruleModuleId 套用的規則模組，未提供時為內建日麻模組。
     * @param wonTileAreaId 規則指定的和牌張牌區。沒有指定時為 null。
     * @return 已凍結的續局 registry。
     */
    private fun continuingWinRegistry(
        settlementDetail: ContinuingWinSettlementDetail,
        revealsWinnerHands: Boolean = true,
        endsAfterFirstWin: Boolean = false,
        ruleModuleId: String = MahjongModuleRegistryImpl().also(::registerBundledRuleModules).getModule(RiichiRuleConfig()).id,
        wonTileAreaId: String? = null,
    ): WinRoundContinuationResolverRegistry {
        return WinRoundContinuationResolverRegistry().apply {
            val resolver = object : WinRoundContinuationResolver {
                override val id: String = "test:continue"
                override val ruleModuleId: String = ruleModuleId
                override val priority: Int = 0

                override fun resolve(
                    context: WinRoundContinuationContext,
                    ruleModule: MahjongRuleModule<*>,
                ): WinRoundDirective {
                    // 從 context 取本次贏家，讓同一份 registry 能重複用於同一局內的連續胡牌。
                    val settled = context.settledTableState
                    if (endsAfterFirstWin && settled.finishedPlayerIds.isNotEmpty()) return WinRoundDirective.EndRound
                    val nextActive = settled.players
                        .first { it.id !in context.winnerPlayerIds && settled.isPlayerActive(it.id) }
                    return WinRoundDirective.ContinueRound(
                        newlyFinishedPlayerIds = context.winnerPlayerIds,
                        nextPlayerId = nextActive.id,
                        settlementDetail = settlementDetail,
                        revealsWinnerHands = revealsWinnerHands,
                    )
                }
            }
            register(
                resolver = if (wonTileAreaId == null) {
                    resolver
                } else {
                    object : WinRoundContinuationResolver by resolver, ContinuingWinTileAreaProvider {
                        override val wonTileAreaId: String = wonTileAreaId
                    }
                },
            )
            freeze()
        }
    }

    /**
     * 以指定的 [settlementDetail] 跑一次「規則判定本局繼續」的自摸，回傳執行後的 fixtures 供斷言。
     *
     * @param winnerId 本次自摸玩家。
     * @param otherId 後續可繼續行動的玩家。
     * @param winningTile 本次摸入的和牌張。
     * @param settlementDetail 結算要求保留的明細範圍。
     * @param handTiles 不含和牌張的立牌牌種。
     * @param ruleDecisionResolvers 規則選擇的解析器。預設沒有任何規則選擇。
     * @param revealsWinnerHands 規則回報的胡牌當下是否倒牌。
     * @param endsAfterFirstWin 已有玩家胡過時，下一次胡牌是否結束本局。
     * @return 自摸及續局指令套用後的測試環境。
     */
    private suspend fun runContinuingWinTsumo(
        winnerId: Uuid,
        otherId: Uuid,
        winningTile: IdentifiedTile,
        settlementDetail: ContinuingWinSettlementDetail,
        handTiles: List<Tile> = daisangenTiles,
        ruleDecisionResolvers: RuleDecisionResolverRegistry = RuleDecisionResolverRegistry().apply { freeze() },
        revealsWinnerHands: Boolean = true,
        endsAfterFirstWin: Boolean = false,
    ): Fixtures {
        val fixtures = continuingWinFixtures(
            winnerId = winnerId,
            otherId = otherId,
            winningTile = winningTile,
            settlementDetail = settlementDetail,
            handTiles = handTiles,
            ruleDecisionResolvers = ruleDecisionResolvers,
            revealsWinnerHands = revealsWinnerHands,
            endsAfterFirstWin = endsAfterFirstWin,
        )
        val result = fixtures.coordinator.dispatchThenDrive(gameId, winnerId, GameCommand.Tsumo)
        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        return fixtures
    }

    /**
     * 建立「規則判定本局繼續」的自摸前的測試環境，見 [runContinuingWinTsumo]。
     *
     * @param winnerId 本次自摸玩家。
     * @param otherId 後續可繼續行動的玩家。
     * @param winningTile 本次摸入的和牌張。
     * @param settlementDetail 結算要求保留的明細範圍。
     * @param handTiles 不含和牌張的立牌牌種。
     * @param ruleDecisionResolvers 規則選擇的解析器。預設沒有任何規則選擇。
     * @param revealsWinnerHands 規則回報的胡牌當下是否倒牌。
     * @param endsAfterFirstWin 已有玩家胡過時，下一次胡牌是否結束本局。
     * @param wonTileAreaId 規則指定的和牌張牌區。沒有指定時為 null。
     * @return 輪到 [winnerId] 自摸的測試環境。
     */
    private fun continuingWinFixtures(
        winnerId: Uuid,
        otherId: Uuid,
        winningTile: IdentifiedTile,
        settlementDetail: ContinuingWinSettlementDetail,
        handTiles: List<Tile> = daisangenTiles,
        ruleDecisionResolvers: RuleDecisionResolverRegistry = RuleDecisionResolverRegistry().apply { freeze() },
        revealsWinnerHands: Boolean = true,
        endsAfterFirstWin: Boolean = false,
        wonTileAreaId: String? = null,
    ): Fixtures {
        val fixtures = Fixtures(
            winRoundContinuationResolverRegistry = continuingWinRegistry(
                settlementDetail = settlementDetail,
                revealsWinnerHands = revealsWinnerHands,
                endsAfterFirstWin = endsAfterFirstWin,
                wonTileAreaId = wonTileAreaId,
            ),
            ruleDecisionResolvers = ruleDecisionResolvers,
        )
        val winner = FakeMahjongPlayerFactory.create(
            id = winnerId,
            initialSeat = Wind.EAST,
            hand = Hand(tiles = handTiles.map { FakeIdentifiedTileFactory.create(it) }, lastDrawn = winningTile),
            discardPile = FakeDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        ).copy(score = 25000)
        val other = FakeMahjongPlayerFactory.create(id = otherId, initialSeat = Wind.SOUTH, components = riichiDeclarationComponents()).copy(score = 25000)
        // 連續兩次中途胡牌之後仍必須留下至少一位 active 玩家，否則 ContinueRound 不合法。
        val bystanders = listOf(Wind.WEST, Wind.NORTH).map { wind ->
            FakeMahjongPlayerFactory.create(initialSeat = wind, components = riichiDeclarationComponents()).copy(score = 25000)
        }
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(winner, other) + bystanders,
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)), matchSeed = testMatchSeed(0)))
        return fixtures
    }

    /**
     * 命令同筆寫入流局摘要時，流局呈現以那筆寫入的交易讀到的桌況作為結束前的分數，以採用的對局作為結束後的分數：
     *
     * - 命令讀到對局之後、寫入之前的變更算在內，不用命令開始時讀到的桌況。
     * - 寫入之後、接續之前的變更不算在內，不用接續時讀到的桌況。
     */
    @Test
    fun `a concluding command presents the draw from the state its write read`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.gameRepo.setTableState(kyuushuTable(playerId))
        val addScore = { amount: Int ->
            val current = checkNotNull(fixtures.gameRepo.peekGame(gameId))
            val players = current.tableState.players.map { if (it.id == playerId) it.copy(score = it.score + amount) else it }
            fixtures.gameRepo.setGame(current.copy(tableState = current.tableState.copy(players = players)))
            players.first { it.id == playerId }.score
        }
        var scoreBeforeWrite: Int? = null
        fixtures.gameRepo.beforeWrite = {
            if (currentCoroutineContext()[CommandWriteGuard] != null) {
                fixtures.gameRepo.beforeWrite = null
                scoreBeforeWrite = addScore(100)
            }
        }
        fixtures.gameRepo.afterUpdateGame = {
            if (fixtures.gameRepo.peekGame(gameId)?.pendingTransition is PendingGameTransition.BeginRoundEndDecision) {
                fixtures.gameRepo.afterUpdateGame = null
                addScore(200)
            }
        }

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.DeclareExhaustiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai))

        assertEquals(Outcome.Success(Unit), result.outcome)
        val published = assertNotNull(fixtures.presentationPublisher.getPublishedExhaustiveDrawSettlement(gameId))
        val ranking = published.players.single { it.ranking.playerId == playerId }.ranking
        val written = checkNotNull(scoreBeforeWrite)
        assertEquals(written, ranking.previousScore)
        assertEquals(written, ranking.currentScore)
        assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
    }

    /**
     * 建立 [playerId] 是莊家、手上有九種么九牌且剛摸牌的桌況。
     *
     * @param playerId 宣告九種九牌的玩家。
     * @return 桌況。
     */
    private fun kyuushuTable(playerId: Uuid): TableState {
        // 9 種以上么九牌：1m/9m/1p/9p/1s/9s/東/南/西
        val kyuushuTiles = listOf(
            Tile.Numeric(Tile.Suit.Character, 1), Tile.Numeric(Tile.Suit.Character, 9),
            Tile.Numeric(Tile.Suit.Dot, 1), Tile.Numeric(Tile.Suit.Dot, 9),
            Tile.Numeric(Tile.Suit.Bamboo, 1), Tile.Numeric(Tile.Suit.Bamboo, 9),
            Tile.Honor.East, Tile.Honor.South, Tile.Honor.West,
            Tile.Numeric(Tile.Suit.Character, 2), Tile.Numeric(Tile.Suit.Character, 3),
            Tile.Numeric(Tile.Suit.Character, 4), Tile.Numeric(Tile.Suit.Character, 5),
        )
        val player = FakeMahjongPlayerFactory.create(
            id = playerId,
            initialSeat = Wind.EAST,
            hand = Hand(tiles = kyuushuTiles.map { FakeIdentifiedTileFactory.create(it) }, lastDrawn = FakeIdentifiedTileFactory.create(Tile.Honor.North)),
        )
        return FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(player, FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            currentPlayerIndex = 0,
        )
    }

    /**
     * 驗證九種九牌宣告成功一定結束本局，`AdvanceRoundUseCase` 會被銜接。流局呈現把宣告者的手牌當作攤牌證明。
     */
    @Test
    fun `test kyuushu kyuuhai command chains advance round`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.gameRepo.setTableState(kyuushuTable(playerId))

        val result = fixtures.coordinator.dispatchThenDrive(gameId, playerId, GameCommand.DeclareExhaustiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertTrue(newState.players.first { it.id == playerId }.actionHistory.isEmpty())
        assertEquals(1, newState.comboCount, "Kyuushu kyuuhai is an abortive draw; the dealer always repeats.")
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
        val presentation = assertNotNull(fixtures.presentationPublisher.getPublishedExhaustiveDrawSettlement(gameId))
        assertEquals(
            expected = ExhaustiveDrawHandDisclosure.PROOF,
            actual = presentation.players.first { it.ranking.playerId == playerId }.handDisclosure,
        )
    }

    // ---- 連莊/過莊：視分支結果的命令 ----

    /**
     * 驗證一般捨牌、無人反應時不會結束本局，`AdvanceRoundUseCase` 不會被誤觸發。
     */
    @Test
    fun `test ordinary discard does not chain advance round`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val bystanderId = Uuid.random()
        val lastDrawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        val player = FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST, hand = Hand(lastDrawn = lastDrawn))
        val bystander = FakeMahjongPlayerFactory.create(id = bystanderId, initialSeat = Wind.SOUTH)
        val table = FakeRiichiTableStateFactory.create(id = gameId, players = listOf(player, bystander), config = RiichiRuleConfig(gameLength = RiichiGameLength.East), currentPlayerIndex = 0)
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.coordinator.dispatchThenDrive(gameId, playerId, GameCommand.Discard(lastDrawn.id))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertEquals(0, newState.comboCount)
        assertEquals(GameAction.Discard(lastDrawn.id), newState.players.first { it.id == playerId }.actionHistory.last())
    }

    /**
     * 驗證捨牌觸發內嵌的四風連打時，`AdvanceRoundUseCase` 會被銜接。
     */
    @Test
    fun `test discard triggering suufon renda chains advance round`() = runTest {
        val fixtures = Fixtures()
        val p1Id = Uuid.random()
        val p2Id = Uuid.random()
        val p1FirstDiscard = FakeIdentifiedTileFactory.create(Tile.Honor.East)
        val p2LastDrawn = FakeIdentifiedTileFactory.create(Tile.Honor.East)
        val p1 = FakeMahjongPlayerFactory.create(
            id = p1Id,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(p1FirstDiscard),
        )
        val p2 = FakeMahjongPlayerFactory.create(
            id = p2Id,
            initialSeat = Wind.SOUTH,
            hand = Hand(lastDrawn = p2LastDrawn),
            components = riichiDeclarationComponents(),
        )
        val table = FakeRiichiTableStateFactory.create(id = gameId, players = listOf(p1, p2), config = RiichiRuleConfig(gameLength = RiichiGameLength.East), currentPlayerIndex = 1)
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.coordinator.dispatchThenDrive(gameId, p2Id, GameCommand.Discard(p2LastDrawn.id))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertTrue(newState.players.first { it.id == p2Id }.actionHistory.isEmpty())
        assertEquals(1, newState.comboCount, "Suufon renda is an abortive draw; the dealer always repeats.")
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /**
     * 建立他家打出白板的捨牌反應情境。
     *
     * @param discarderId 捨牌玩家。
     * @param respondentId 尚未回應的玩家。
     * @param respondentHand 回應玩家的手牌。
     * @return 已開啟捨牌反應視窗的桌況。
     */
    private fun discardReactionTable(discarderId: Uuid, respondentId: Uuid, respondentHand: Hand): TableState {
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        // score 給一個一般起始分數（而非工廠預設的 0），避免放銃付款後分數跌破 0 誤觸「擊飛」
        // （RiichiMatchProgressionPolicy 的擊飛條件）而讓對局提早結束，干擾這裡真正要測的
        // 「Ron 後有沒有正確銜接 AdvanceRoundUseCase」。
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        ).copy(score = 25000)
        val respondent = FakeMahjongPlayerFactory.create(id = respondentId, initialSeat = Wind.SOUTH, hand = respondentHand, components = riichiDeclarationComponents())
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder, respondent),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(respondentId), ronPlayerIds = setOf(respondentId), id = Uuid.random()),
        )
        return table
    }

    // 役牌發已成立（1 翻）、單騎聽白（欲榮和的那張牌）
    private fun ronReadyHand(): Hand = Hand(
        tiles = listOf(
            Tile.Honor.Green, Tile.Honor.Green, Tile.Honor.Green,
            Tile.Numeric(Tile.Suit.Character, 2), Tile.Numeric(Tile.Suit.Character, 3), Tile.Numeric(Tile.Suit.Character, 4),
            Tile.Numeric(Tile.Suit.Dot, 5), Tile.Numeric(Tile.Suit.Dot, 6), Tile.Numeric(Tile.Suit.Dot, 7),
            Tile.Numeric(Tile.Suit.Bamboo, 6), Tile.Numeric(Tile.Suit.Bamboo, 7), Tile.Numeric(Tile.Suit.Bamboo, 8),
        ).map { FakeIdentifiedTileFactory.create(it) } + FakeIdentifiedTileFactory.create(Tile.Honor.White),
    )

    /**
     * 驗證 [RespondToDiscardUseCase] 解析為榮和時，`AdvanceRoundUseCase` 會被銜接。
     */
    @Test
    fun `test respond to discard resolving as ron chains advance round`() = runTest {
        val fixtures = Fixtures()
        val discarderId = Uuid.random()
        val respondentId = Uuid.random()
        val table = discardReactionTable(discarderId, respondentId, ronReadyHand())
        fixtures.gameRepo.setTableState(table)
        val whiteTileId = table.pendingReaction!!.tileId

        val result = fixtures.coordinator.dispatchThenDrive(
            gameId = gameId,
            playerId = respondentId,
            command = GameCommand.RespondToDiscard(GameAction.Ron(whiteTileId), checkNotNull(table.pendingReaction).id),
        )

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertTrue(newState.players.first { it.id == respondentId }.actionHistory.isEmpty())
        fixtures.assertSingleSettlement(RoundSettlementKind.WIN)
    }

    /** 一炮多響只交出一次和牌呈現，同時包含兩位贏家，結算排行列出所有玩家並反映兩位贏家的得分。 */
    @Test
    fun `test double ron publishes one win presentation with both winners`() = runTest {
        val fixtures = Fixtures()
        val discarderId = Uuid.random()
        val firstWinnerId = Uuid.random()
        val secondWinnerId = Uuid.random()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val discarder = FakeMahjongPlayerFactory.create(
            id = discarderId,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(discardedTile),
        ).copy(score = 25000)
        val winners = listOf(firstWinnerId to Wind.SOUTH, secondWinnerId to Wind.WEST).map { (id, seat) ->
            FakeMahjongPlayerFactory.create(id = id, initialSeat = seat, hand = ronReadyHand(), components = riichiDeclarationComponents()).copy(score = 25000)
        }
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(discarder) + winners,
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            currentPlayerIndex = 0,
            pendingReaction = PendingReaction(discarderId, discardedTile.id, setOf(firstWinnerId, secondWinnerId), ronPlayerIds = setOf(firstWinnerId, secondWinnerId), id = Uuid.random()),
        )
        fixtures.gameRepo.setTableState(table)

        fixtures.coordinator.dispatchThenDrive(
            gameId = gameId,
            playerId = firstWinnerId,
            command = GameCommand.RespondToDiscard(GameAction.Ron(discardedTile.id), checkNotNull(table.pendingReaction).id),
        )
        assertTrue(fixtures.presentationPublisher.getPublishedWinPresentations(gameId).isEmpty(), "The window waits for the other winner.")
        val result = fixtures.coordinator.dispatchThenDrive(
            gameId = gameId,
            playerId = secondWinnerId,
            command = GameCommand.RespondToDiscard(GameAction.Ron(discardedTile.id), checkNotNull(table.pendingReaction).id),
        )

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val published = fixtures.presentationPublisher.getPublishedWinPresentations(gameId).single()
        assertEquals(setOf(firstWinnerId, secondWinnerId), published.winnerPlayerIds.toSet())
        val ranking = published.settlement.ranking.players.associateBy { it.playerId }
        assertEquals(setOf(discarderId, firstWinnerId, secondWinnerId), ranking.keys)
        assertTrue(ranking.getValue(firstWinnerId).currentScore > ranking.getValue(firstWinnerId).previousScore)
        assertTrue(ranking.getValue(secondWinnerId).currentScore > ranking.getValue(secondWinnerId).previousScore)
        assertTrue(ranking.getValue(discarderId).currentScore < ranking.getValue(discarderId).previousScore)
        fixtures.assertSingleSettlement(RoundSettlementKind.WIN)
    }

    /** 驗證 blocking presentation 期間的真人命令會在進入權威流程前遭拒。 */
    @Test
    fun `test busy presentation rejects player command`() = runTest {
        val fixtures = Fixtures()
        val discarderId = Uuid.random()
        val respondentId = Uuid.random()
        val table = discardReactionTable(discarderId, respondentId, ronReadyHand())
        fixtures.gameRepo.setTableState(table)
        fixtures.presentationBusyGate.setBusy(gameId, true)
        val whiteTileId = table.pendingReaction!!.tileId

        val result = fixtures.coordinator.dispatchThenDrive(
            gameId = gameId,
            playerId = respondentId,
            command = GameCommand.RespondToDiscard(GameAction.Ron(whiteTileId), checkNotNull(table.pendingReaction).id),
        )

        val error = assertIs<Outcome.Error<GameError>>(result).error
        assertEquals(GameError.UnsupportedAction(gameId, respondentId, "mahjongcraft:presentation_busy"), error)
        assertEquals(table, fixtures.gameRepo.getTableState(gameId))
    }

    /** 呈現在真人命令的交易讀到對局之前開始時，命令在交易內被擋下、沒有生效，回報呈現忙碌。 */
    @Test
    fun `a presentation that starts right before a player command write rejects it`() = runTest {
        val fixtures = Fixtures()
        val discarderId = Uuid.random()
        val respondentId = Uuid.random()
        val table = discardReactionTable(discarderId, respondentId, ronReadyHand())
        fixtures.gameRepo.setTableState(table)
        fixtures.gameRepo.beforeWrite = {
            fixtures.gameRepo.beforeWrite = null
            fixtures.presentationBusyGate.setBusy(gameId, true)
        }

        val result = fixtures.coordinator.dispatch(
            gameId = gameId,
            playerId = respondentId,
            command = GameCommand.RespondToDiscard(GameAction.Ron(checkNotNull(table.pendingReaction).tileId), checkNotNull(table.pendingReaction).id),
        )

        assertFalse(result.accepted)
        assertEquals(GameError.UnsupportedAction(gameId, respondentId, "mahjongcraft:presentation_busy"), assertIs<Outcome.Error<GameError>>(result.outcome).error)
        assertEquals(table, fixtures.gameRepo.getTableState(gameId))
    }

    /** 驗證已保存榮和結算與待換局狀態時，可補完換局且重複恢復不會再次推進。本測試不執行存檔或重啟。 */
    @Test
    fun `test persisted ron settlement resumes round transition after restart`() = runTest {
        val fixtures = Fixtures()
        val discarderId = Uuid.random()
        val respondentId = Uuid.random()
        val table = discardReactionTable(discarderId, respondentId, ronReadyHand())
        fixtures.gameRepo.setTableState(table)
        val whiteTileId = table.pendingReaction!!.tileId

        val settlement = fixtures.router(
            gameId = gameId,
            playerId = respondentId,
            command = GameCommand.RespondToDiscard(GameAction.Ron(whiteTileId), checkNotNull(table.pendingReaction).id),
        )
        assertTrue(settlement is Outcome.Success)
        assertTrue(
            actual = fixtures.gameRepo.getTableState(gameId)!!.players
                .first { it.id == respondentId }
                .actionHistory
                .any { it is GameAction.Ron },
        )
        fixtures.gameRepo.updateGame(gameId) { game ->
            val state = game!!.tableState
            val directive = if (state.dealerPlayerId == respondentId) {
                RoundTransitionDirective.RepeatDealer
            } else {
                RoundTransitionDirective.PassToNextSeat
            }
            game.copy(
                pendingTransition = PendingGameTransition.AdvanceRound,
                roundCompletion = RoundCompletionSummary(
                    outcomeId = BuiltInRoundOutcomeIds.RON,
                    classification = RoundCompletionClassification.WIN,
                    beneficiaryPlayerIds = setOf(respondentId),
                    responsiblePlayerIds = setOf(discarderId),
                    transitionDirective = directive,
                    settledScoresByPlayerId = state.players.associate { it.id to it.score },
                    nextComboCountOverride = null,
                ),
            ) to Unit
        }

        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        val advancedState = fixtures.gameRepo.getTableState(gameId)!!
        assertTrue(advancedState.players.first { it.id == respondentId }.actionHistory.isEmpty())
        assertEquals(false, fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
    }

    /**
     * 驗證 [RespondToDiscardUseCase] 解析為碰（未結束本局）時，`AdvanceRoundUseCase` 不會被誤觸發。
     */
    @Test
    fun `test respond to discard resolving as pon does not chain advance round`() = runTest {
        val fixtures = Fixtures()
        val discarderId = Uuid.random()
        val respondentId = Uuid.random()
        val whiteTile1 = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val whiteTile2 = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val filler = (1..10).map { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, (it % 9) + 1)) }
        val table = discardReactionTable(discarderId, respondentId, Hand(tiles = listOf(whiteTile1, whiteTile2) + filler))
        fixtures.gameRepo.setTableState(table)
        val whiteTileId = table.pendingReaction!!.tileId

        val ponAction = GameAction.Pon(whiteTileId, listOf(whiteTile1.id, whiteTile2.id))
        val result = fixtures.coordinator.dispatchThenDrive(
            gameId = gameId,
            playerId = respondentId,
            command = GameCommand.RespondToDiscard(ponAction, checkNotNull(table.pendingReaction).id),
        )

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertEquals(0, newState.comboCount)
        assertEquals(ponAction, newState.players.first { it.id == respondentId }.actionHistory.last())
    }

    /**
     * 建立白板加槓的搶槓反應情境。
     *
     * @param declarerId 宣告加槓的玩家。
     * @param robberId 尚未回應的玩家。
     * @param reservedWallTiles 補牌使用的保留牌。
     * @param robberHand 搶槓玩家的手牌。
     * @return 已開啟搶槓反應視窗的桌況。
     */
    private fun chankanTable(declarerId: Uuid, robberId: Uuid, reservedWallTiles: List<IdentifiedTile>, robberHand: Hand): TableState {
        val whiteTile1 = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val whiteTile2 = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val whiteTile3 = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val robbedWhiteTile = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val existingPon = Meld(MeldType.Pon, listOf(whiteTile1, whiteTile2, whiteTile3), sourceTile = whiteTile3, sourceDirection = RelativeDirection.Left, publiclyRevealedTileIds = listOf(whiteTile1, whiteTile2, whiteTile3).map { it.id }.toSet(), faceDownTileIds = emptySet())
        val kanAction = GameAction.Kan(GameAction.KanType.ADDED_KAN, robbedWhiteTile.id, emptyList())
        // score 理由同 discardReactionTable：避免放槍付款後分數跌破 0 誤觸擊飛。
        val declarer = FakeMahjongPlayerFactory.create(
            id = declarerId,
            initialSeat = Wind.EAST,
            hand = Hand(melds = listOf(existingPon), lastDrawn = robbedWhiteTile),
        ).copy(score = 25000)
        val robber = FakeMahjongPlayerFactory.create(id = robberId, initialSeat = Wind.SOUTH, hand = robberHand, components = riichiDeclarationComponents())
        return FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(declarer, robber),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            reservedWallTiles = reservedWallTiles,
            currentPlayerIndex = 0,
            pendingRobbingReaction = PendingRobbingReaction(declarerId, kanAction, robbedWhiteTile, setOf(robberId), id = Uuid.random()),
            components = riichiTableComponents(potPoints = 0),
        )
    }

    /**
     * 驗證 [RespondToRobbingUseCase] 解析為榮和時，`AdvanceRoundUseCase` 會被銜接。
     */
    @Test
    fun `test respond to chankan resolving as ron chains advance round`() = runTest {
        val fixtures = Fixtures()
        val declarerId = Uuid.random()
        val robberId = Uuid.random()
        val table = chankanTable(declarerId, robberId, emptyList(), ronReadyHand())
        fixtures.gameRepo.setTableState(table)
        val pending = table.pendingRobbingReaction!!

        val result = fixtures.coordinator.dispatchThenDrive(gameId, robberId, GameCommand.RespondToRobbing(GameAction.Ron(pending.robbedTile.id), pending.id))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertTrue(newState.players.first { it.id == robberId }.actionHistory.isEmpty())
        fixtures.assertSingleSettlement(RoundSettlementKind.WIN)
    }

    /**
     * 驗證 [RespondToRobbingUseCase] 全員放過、補做套用副露（未結束本局）時，`AdvanceRoundUseCase`
     * 不會被誤觸發。
     */
    @Test
    fun `test respond to chankan resolving as all pass does not chain advance round`() = runTest {
        val fixtures = Fixtures()
        val declarerId = Uuid.random()
        val robberId = Uuid.random()
        val rinshanTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        val table = chankanTable(declarerId, robberId, listOf(rinshanTile), ronReadyHand())
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.coordinator.dispatchThenDrive(gameId, robberId, GameCommand.RespondToRobbing(GameAction.Pass, table.pendingRobbingReaction!!.id))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertEquals(0, newState.comboCount)
        val declarer = newState.players.first { it.id == declarerId }
        assertEquals(MeldType.AddedKan, declarer.hand.melds.single().type, "The all-pass resume should have applied the kan.")
        assertTrue(declarer.actionHistory.isNotEmpty(), "The kan/draw should still be recorded; the hand did not end.")
    }

    // ---- 一般路徑：不該誤觸發 ----

    /**
     * 驗證一般摸牌成功（無牌山摸盡）不會觸發任何銜接。
     */
    @Test
    fun `test ordinary draw does not chain anything`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val drawnTile = FakeIdentifiedTileFactory.create(Tile.Honor.East)
        val player = FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(player),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            tileWall = TileWall(listOf(drawnTile)),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.coordinator.dispatchThenDrive(gameId, playerId, GameCommand.Draw)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertEquals(0, newState.comboCount)
        assertEquals(drawnTile, newState.players.first { it.id == playerId }.hand.lastDrawn)
        assertEquals(
            expected = PlayerDecisionPhase.OWN_TURN,
            actual = fixtures.decisionTimerManager.getStatuses(gameId).getValue(playerId).phase,
        )
    }

    /** 驗證平台代替玩家送出的摸牌不算玩家這一局主動操作過，玩家自己送出的摸牌才算。 */
    @Test
    fun `test a draw sent on the player's behalf does not count as the player acting`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val player = FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(player),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            tileWall = TileWall(listOf(FakeIdentifiedTileFactory.create(Tile.Honor.East), FakeIdentifiedTileFactory.create(Tile.Honor.South))),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table)

        assertTrue(fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw, initiatedByPlayer = false).outcome is Outcome.Success)
        assertEquals(RoundPlayerActivity(), fixtures.gameRepo.getGame(gameId)?.roundActivity)

        fixtures.gameRepo.setTableState(table)
        assertTrue(fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome is Outcome.Success)
        assertEquals(RoundPlayerActivity(activePlayerIds = setOf(playerId)), fixtures.gameRepo.getGame(gameId)?.roundActivity)
    }

    /** 驗證玩家的命令成功後、記錄主動操作之前場地已換成另一場（局序相同）時，不把這次操作記到新的一場。 */
    @Test
    fun `an action is not recorded for a match that replaced the one it was sent in`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val player = FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(player),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            tileWall = TileWall(listOf(FakeIdentifiedTileFactory.create(Tile.Honor.East), FakeIdentifiedTileFactory.create(Tile.Honor.South))),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table)
        val sent = checkNotNull(fixtures.gameRepo.getGame(gameId))
        val replacement = sent.copy(matchId = Uuid.random())
        var drawnInSentMatch: Game? = null
        fixtures.gameRepo.afterUpdateGame = {
            val current = checkNotNull(fixtures.gameRepo.peekGame(gameId))
            // 只在原本那一場確實提交摸牌之後換場。
            if (current.matchId == sent.matchId && current.tableState.tileWall.remainingCount == 1) {
                fixtures.gameRepo.afterUpdateGame = null
                drawnInSentMatch = current
                fixtures.gameRepo.setGame(replacement)
            }
        }

        assertTrue(fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome is Outcome.Success)

        assertNotNull(checkNotNull(drawnInSentMatch).tableState.players.single().hand.lastDrawn)
        val after = checkNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(replacement.matchId, after.matchId)
        assertEquals(2, after.tableState.tileWall.remainingCount, "The draw must not have been applied to the replacement.")
        assertEquals(RoundPlayerActivity(), after.roundActivity)
    }

    /**
     * 驗證一般槓牌成功（無搶槓視窗開啟）不會觸發任何銜接。
     */
    @Test
    fun `test ordinary kan does not chain anything`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val east1 = FakeIdentifiedTileFactory.create(Tile.Honor.East)
        val east2 = FakeIdentifiedTileFactory.create(Tile.Honor.East)
        val east3 = FakeIdentifiedTileFactory.create(Tile.Honor.East)
        val east4 = FakeIdentifiedTileFactory.create(Tile.Honor.East)
        val rinshanTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        val player = FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST, hand = Hand(tiles = listOf(east1, east2, east3), lastDrawn = east4))
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(player),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            reservedWallTiles = listOf(rinshanTile) +
                List(13) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 1)) },
            currentPlayerIndex = 0,
            components = riichiTableComponents(potPoints = 0),
        )
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.coordinator.dispatchThenDrive(gameId, playerId, GameCommand.Kan(GameAction.KanType.CLOSED_KAN, east4.id))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertEquals(0, newState.comboCount)
        assertEquals(MeldType.ClosedKan, newState.players.first { it.id == playerId }.hand.melds.single().type)
    }

    /**
     * 經過正式的權威寫入，自己回合的決策身分只在局面真的改變時改變：
     *
     * - 暗槓之後補到嶺上牌，仍是自己回合，但已是另一個決策。
     * - 只重新排列立牌，或只改變計時，仍是同一個決策。
     */
    @Test
    fun `a closed kan changes the own turn decision but reordering or timing does not`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val easts = List(4) { FakeIdentifiedTileFactory.create(Tile.Honor.East) }
        val others = listOf(FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 9)), FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 9)))
        val player = FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST, hand = Hand(tiles = easts.take(3) + others, lastDrawn = easts[3]))
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(player),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            reservedWallTiles = List(14) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 1)) },
            currentPlayerIndex = 0,
            components = riichiTableComponents(potPoints = 0),
        )
        fixtures.gameRepo.setTableState(table)
        val before = assertNotNull(fixtures.decisionOf(playerId))
        assertEquals(PlayerDecisionPhase.OWN_TURN, before.phase)

        fixtures.gameRepo.updateGame(gameId) { game ->
            val reordered = game!!.tableState.players.map { it.copy(hand = it.hand.copy(tiles = it.hand.tiles.reversed())) }
            game.copy(tableState = game.tableState.copy(players = reordered)) to Unit
        }
        assertEquals(before, fixtures.decisionOf(playerId), "reordering the hand")
        fixtures.gameRepo.updateGame(gameId) { game -> game!!.copy(remainingReserveByPlayerId = game.remainingReserveByPlayerId.mapValues { it.value + 3.seconds }) to Unit }
        assertEquals(before, fixtures.decisionOf(playerId), "adding reserve time")

        assertEquals(Outcome.Success(Unit), fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Kan(GameAction.KanType.CLOSED_KAN, easts[3].id)).outcome)

        val after = assertNotNull(fixtures.decisionOf(playerId))
        assertEquals(PlayerDecisionPhase.OWN_TURN, after.phase)
        assertNotEquals(illegal = before, actual = after)
    }

    /**
     * 加槓開啟搶槓的回應機會，所有人放過之後回到加槓者的自己回合：
     *
     * - 等待搶槓時，加槓者沒有決策，可以搶槓的玩家以這一次回應機會為決策。
     * - 回到自己回合之後，加槓者的決策與加槓之前不同；放過的玩家不再有決策。
     */
    @Test
    fun `an added kan returning after everyone passes is a new own turn decision`() = runTest {
        val fixtures = Fixtures()
        val declarerId = Uuid.random()
        val robberId = Uuid.random()
        val whites = List(4) { FakeIdentifiedTileFactory.create(Tile.Honor.White) }
        val pon = Meld(MeldType.Pon, whites.take(3), sourceTile = whites[2], sourceDirection = RelativeDirection.Left, publiclyRevealedTileIds = whites.take(3).map { it.id }.toSet(), faceDownTileIds = emptySet())
        val declarer = FakeMahjongPlayerFactory.create(id = declarerId, initialSeat = Wind.EAST, hand = Hand(melds = listOf(pon), lastDrawn = whites[3])).copy(score = 25000)
        val robber = FakeMahjongPlayerFactory.create(id = robberId, initialSeat = Wind.SOUTH, hand = ronReadyHand(), components = riichiDeclarationComponents())
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(declarer, robber),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            reservedWallTiles = List(14) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 1)) },
            currentPlayerIndex = 0,
            components = riichiTableComponents(potPoints = 0),
        )
        fixtures.gameRepo.setTableState(table)
        val before = assertNotNull(fixtures.decisionOf(declarerId))
        assertEquals(PlayerDecisionPhase.OWN_TURN, before.phase)

        assertEquals(Outcome.Success(Unit), fixtures.coordinator.dispatch(gameId, declarerId, GameCommand.Kan(GameAction.KanType.ADDED_KAN, whites[3].id)).outcome)

        val robbing = assertNotNull(fixtures.gameRepo.getTableState(gameId)?.pendingRobbingReaction)
        assertNull(fixtures.decisionOf(declarerId))
        val robberDecision = assertNotNull(fixtures.decisionOf(robberId))
        assertEquals(PlayerDecisionPhase.ROBBING_REACTION, robberDecision.phase)
        assertEquals(robbing.id, robberDecision.occasionId)

        assertEquals(Outcome.Success(Unit), fixtures.coordinator.dispatch(gameId, robberId, GameCommand.RespondToRobbing(GameAction.Pass, robbing.id)).outcome)

        val after = assertNotNull(fixtures.decisionOf(declarerId))
        assertEquals(PlayerDecisionPhase.OWN_TURN, after.phase)
        assertNotEquals(illegal = before, actual = after)
        assertNull(fixtures.decisionOf(robberId))
    }

    // ---- 錯誤原樣傳遞 ----

    /**
     * 驗證非 `WallExhausted` 的錯誤原樣回傳，不觸發任何銜接呼叫，桌況完全不變。
     */
    @Test
    fun `test non wall exhausted errors pass through untouched`() = runTest {
        val fixtures = Fixtures()
        val currentPlayerId = Uuid.random()
        val otherPlayerId = Uuid.random()
        val currentPlayer = FakeMahjongPlayerFactory.create(id = currentPlayerId, initialSeat = Wind.EAST)
        val other = FakeMahjongPlayerFactory.create(id = otherPlayerId, initialSeat = Wind.SOUTH)
        val table = FakeRiichiTableStateFactory.create(id = gameId, players = listOf(currentPlayer, other), config = RiichiRuleConfig(gameLength = RiichiGameLength.East), currentPlayerIndex = 0)
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.coordinator.dispatchThenDrive(gameId, otherPlayerId, GameCommand.Draw)

        assertTrue(result is Outcome.Error)
        assertEquals(GameError.NotPlayersTurn(otherPlayerId, gameId), result.error)
        assertEquals(table, fixtures.gameRepo.getTableState(gameId))
    }

    /** 驗證失敗命令只校正決策狀態，不會重新開始目前玩家已存在的基本思考時間。 */
    @Test
    fun `test failed command does not reset active decision timer`() = runTest {
        val fixtures = Fixtures()
        val currentPlayerId = Uuid.random()
        val otherPlayerId = Uuid.random()
        val drawnTile = FakeIdentifiedTileFactory.create(Tile.Honor.East)
        val currentPlayer = FakeMahjongPlayerFactory.create(
            id = currentPlayerId,
            initialSeat = Wind.EAST,
            hand = Hand(lastDrawn = drawnTile),
        )
        val otherPlayer = FakeMahjongPlayerFactory.create(id = otherPlayerId, initialSeat = Wind.SOUTH)
        fixtures.gameRepo.setTableState(
            state = FakeRiichiTableStateFactory.create(
                id = gameId,
                players = listOf(currentPlayer, otherPlayer),
                config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            ),
        )
        fixtures.decisionTimerManager.reconcile(gameId)
        fixtures.clock.now = 2_000.milliseconds

        val result = fixtures.coordinator.dispatchThenDrive(gameId, otherPlayerId, GameCommand.Draw)

        assertTrue(result is Outcome.Error)
        assertEquals(
            expected = 3_000.milliseconds,
            actual = fixtures.decisionTimerManager.getStatuses(gameId).getValue(currentPlayerId).time.baseRemaining,
        )
    }

    // ---- AI 自動出手 ----

    /**
     * 驗證人類捨牌後、輪到的下一位是 AI 且無人可反應時：同一次 `dispatchThenDrive(...)` 呼叫內，AI
     * 已經自動摸牌並捨牌，回合正確推回人類——不需要呼叫端再送出任何命令。
     */
    @Test
    fun `test ai automatically draws and discards after human discard advances turn to it`() = runTest {
        val fixtures = Fixtures()
        val humanId = Uuid.random()
        val aiId = Uuid.random()
        val discardedTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1))
        val human = FakeMahjongPlayerFactory.create(id = humanId, initialSeat = Wind.EAST, hand = Hand(lastDrawn = discardedTile))
        // 全是條子，跟人類打出的餅牌無關，確保不會意外開啟反應視窗
        val aiHandTiles = (1..13).map { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, ((it - 1) % 9) + 1)) }
        val ai = FakeMahjongPlayerFactory.create(
            id = aiId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = aiHandTiles),
            components = riichiDeclarationComponents(),
        )
        val drawnTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5))
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(human, ai),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            tileWall = TileWall(listOf(drawnTile)),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table, mapOf(aiId to RandomAiStrategy.KEY))

        val result = fixtures.coordinator.dispatchThenDrive(gameId, humanId, GameCommand.Discard(discardedTile.id))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        val updatedAi = newState.players.first { it.id == aiId }
        assertEquals(1, updatedAi.discardPile.entries.size, "The AI should have automatically drawn and discarded.")
        assertEquals(0, newState.currentPlayerIndex, "Turn should have advanced back to the human.")
        assertEquals(
            expected = RoundPlayerActivity(activePlayerIds = setOf(humanId)),
            actual = fixtures.gameRepo.getGame(gameId)?.roundActivity,
            message = "Only the human's own command is recorded; AI decisions are not.",
        )
    }

    /**
     * 驗證人類捨牌開啟反應視窗、視窗裡唯一有資格者是 AI 時：同一次呼叫內 AI 自動回應，視窗正確
     * 關閉，不需要呼叫端再送出任何命令。
     */
    @Test
    fun `test ai automatically resolves a reaction window it is the sole eligible responder for`() = runTest {
        val fixtures = Fixtures()
        val humanId = Uuid.random()
        val aiId = Uuid.random()
        val southTile = FakeIdentifiedTileFactory.create(Tile.Honor.South)
        val human = FakeMahjongPlayerFactory.create(id = humanId, initialSeat = Wind.EAST, hand = Hand(lastDrawn = southTile))
        val southTile1 = FakeIdentifiedTileFactory.create(Tile.Honor.South)
        val southTile2 = FakeIdentifiedTileFactory.create(Tile.Honor.South)
        val filler = (1..10).map { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, (it % 9) + 1)) }
        val ai = FakeMahjongPlayerFactory.create(
            id = aiId,
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = listOf(southTile1, southTile2) + filler),
            components = riichiDeclarationComponents(),
        )
        // 若 AI 選擇過牌（而非碰），輪到的下一位就是它自己、需要先摸牌——牌山至少要有 1 張牌，
        // 否則會撞上牌山摸盡 → 一般流局 → 連莊/過莊判定，讓這個測試意外變成在測完全不同的情境。
        val nextDrawTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 9))
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(human, ai),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            tileWall = TileWall(listOf(nextDrawTile)),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table, mapOf(aiId to RandomAiStrategy.KEY))

        val result = fixtures.coordinator.dispatchThenDrive(gameId, humanId, GameCommand.Discard(southTile.id))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = fixtures.gameRepo.getTableState(gameId)!!
        assertEquals(null, newState.pendingReaction, "The AI should have automatically resolved the reaction window.")
    }

    /**
     * 驗證整場對局已經結束（下一次過莊判定就會讓 isMatchOver 成立）、且當前玩家恰好是 AI 且尚未
     * 摸牌時，`driveAutomatedPlayers` 能偵測到桌況沒有任何進展（摸牌因牌山已空觸發 WallExhausted →
     * 流局銜接 → 推進嘗試因 isMatchOver 而維持桌況不變）並提前跳出迴圈，而不是跑滿 100 次的迭代
     * 上限——改用「偵測沒有進展」取代單純固定次數上限，取代過去（僅靠 100 次上限）的做法。
     */
    @Test
    fun `test driveAutomatedPlayers stops early when table state makes no progress`() = runTest {
        val fixtures = Fixtures()
        val aiId = Uuid.random()
        val ai = FakeMahjongPlayerFactory.create(
            id = aiId,
            initialSeat = Wind.EAST,
            components = riichiDeclarationComponents(),
        )
        val other = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)
        // 一局制（OneGame，totalRounds = 1）且已經是 roundNumber = 1，下一次過莊判定就會讓
        // isMatchOver 成立；牌山已空，AI 輪到自己回合但尚未摸牌，會不斷被判斷「該幫它摸牌」。
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(ai, other),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.OneGame),
            tileWall = TileWall(emptyList()),
            currentPlayerIndex = 0,
            roundNumber = 1,
        )
        fixtures.gameRepo.setTableState(table, mapOf(aiId to RandomAiStrategy.KEY))

        fixtures.coordinator.driveAutomatedPlayers(gameId)

        assertTrue(
            actual = fixtures.gameRepo.getTableStateCallCount < 20,
            message = "Should stop after detecting no progress on the first iteration, not loop anywhere near the " +
                "100-iteration cap (actual call count: ${fixtures.gameRepo.getTableStateCallCount}).",
        )
    }

    /**
     * 驗證對局結束後（[Game.isMatchOver] 成立）再次呼叫 [GameFlowCoordinator.driveAutomatedPlayers]
     * 不會重複觸發流局結算——自動推進必須認得對局已經結束，否則會不斷嘗試對已空的牌山摸牌、不斷重新觸發
     * `DeclareExhaustiveDrawUseCase`，導致流局點數被重複套用。這支測試模擬「心跳每個 tick 都呼叫一次」的情境，驗證第二次呼叫之後分數
     * 不會再變動。
     */
    @Test
    fun `test driveAutomatedPlayers does not re-apply exhaustive draw settlement after match is over`() = runTest {
        val fixtures = Fixtures()
        val aiId = Uuid.random()
        val ai = FakeMahjongPlayerFactory.create(
            id = aiId,
            initialSeat = Wind.EAST,
            components = riichiDeclarationComponents(),
        )
        val other = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH, components = riichiDeclarationComponents())
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(ai, other),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.OneGame),
            tileWall = TileWall(emptyList()),
            currentPlayerIndex = 0,
            roundNumber = 1,
        )
        fixtures.gameRepo.setTableState(table, mapOf(aiId to RandomAiStrategy.KEY))

        // 第一次呼叫：觸發 WallExhausted → 流局結算 → isMatchOver 成立。
        fixtures.coordinator.driveAutomatedPlayers(gameId)
        val scoresAfterFirstCall = fixtures.gameRepo.getTableState(gameId)!!.players.associate { it.id to it.score }
        assertTrue(fixtures.gameRepo.getGame(gameId)!!.isMatchOver, "Match should be over after the wall is exhausted in a one-round match.")

        // 模擬心跳每個 tick 都再呼叫一次：分數不該再變動。
        repeat(5) { fixtures.coordinator.driveAutomatedPlayers(gameId) }
        val scoresAfterMoreCalls = fixtures.gameRepo.getTableState(gameId)!!.players.associate { it.id to it.score }

        assertEquals(scoresAfterFirstCall, scoresAfterMoreCalls, "Scores must not change after the match has already ended.")
    }

    /** 一輪推進用完步數上限時，以推進鏈的鏈尾（最後一步提交後的對局）中止原場次，診斷保留原說明並附最後一次進展的決策修訂。 */
    @Test
    fun `reaching the step limit aborts the game the last step committed`() = runTest {
        var gameBeforeAbort: Game? = null
        lateinit var fixtures: Fixtures
        fixtures = Fixtures(beforeAbort = { gameBeforeAbort = fixtures.gameRepo.peekGame(gameId) })
        seedSingleAiDiscard(fixtures)

        fixtures.coordinator.driveAutomatedPlayers(gameId, maxAutomatedSteps = 1)

        assertEquals(1, fixtures.abortCount)
        assertEquals(GameAbortReasonIds.AUTOMATIC_DECISION_FAILED, fixtures.abortReason)
        assertEquals(assertNotNull(gameBeforeAbort), fixtures.abortedGame)
        assertTrue(fixtures.abortedGame!!.tableState.players.first().discardPile.entries.isNotEmpty())
        val diagnostic = assertNotNull(fixtures.abortDiagnostic)
        assertTrue(diagnostic.startsWith("Automatic progression exceeded 1 steps"), diagnostic)
        assertTrue(diagnostic.endsWith("decision revision ${gameBeforeAbort!!.decisionRevision}"), diagnostic)
    }

    /** 最後一步之後同一場又有其他寫入時，上限中止不採用。 */
    @Test
    fun `a write after the last step keeps the match at the step limit`() = runTest {
        lateinit var fixtures: Fixtures
        fixtures = Fixtures(
            beforeAbort = { fixtures.gameRepo.updateGame(gameId) { current -> current!!.copy(automaticControlRevision = current.automaticControlRevision + 1) to Unit } },
        )
        seedSingleAiDiscard(fixtures)

        fixtures.coordinator.driveAutomatedPlayers(gameId, maxAutomatedSteps = 1)

        assertEquals(1, fixtures.abortCount)
        assertNull(fixtures.abortReason)
        assertNotNull(fixtures.gameRepo.peekGame(gameId))
    }

    /** 上限為 0 時這次推進沒有任何進展，不中止也不寫入。 */
    @Test
    fun `a step limit of zero neither advances nor aborts`() = runTest {
        val fixtures = Fixtures()
        seedSingleAiDiscard(fixtures)
        val seeded = fixtures.gameRepo.peekGame(gameId)

        fixtures.coordinator.driveAutomatedPlayers(gameId, maxAutomatedSteps = 0)

        assertEquals(0, fixtures.abortCount)
        assertEquals(seeded, fixtures.gameRepo.peekGame(gameId))
    }

    /**
     * AI 命令只寫入自己的純校正：單步入口回報有提交；推進時這一步結束本輪、不算進上限，所以上限 2 也只推進一步、不中止。
     * 之後命令改成決策進展時，下一步照常推進。
     */
    @Test
    fun `a step with only its own correction ends the round without counting toward the limit`() = runTest {
        var corrections = 0
        var progresses = false
        val fixtures = scriptedCommandFixtures { gameRepo, id ->
            if (progresses) {
                gameRepo.updateGame(id) { current ->
                    val players = current!!.tableState.players.mapIndexed { index, player -> if (index == 1) player.copy(score = player.score + 1) else player }
                    current.copy(tableState = current.tableState.copy(players = players)) to Unit
                }
            } else {
                corrections++
                gameRepo.updateGame(id) { current -> current!!.copy(automaticControlRevision = current.automaticControlRevision + 1) to Unit }
            }
        }
        val seeded = fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = FIXED_STRATEGY_KEY)

        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        assertEquals(1, corrections)
        assertEquals(seeded.decisionRevision, assertNotNull(fixtures.gameRepo.peekGame(gameId)).decisionRevision)

        fixtures.coordinator.driveAutomatedPlayers(gameId, maxAutomatedSteps = 2)

        assertEquals(2, corrections)
        assertEquals(0, fixtures.abortCount)

        progresses = true
        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        assertEquals(seeded.decisionRevision + 1, assertNotNull(fixtures.gameRepo.peekGame(gameId)).decisionRevision)
    }

    /**
     * 最後一次進展之後同一步還有自己的純校正（命令之後同步場地時寫入）時，上限中止以校正之後的鏈尾為依據，
     * 診斷附最後一次進展的決策修訂。
     */
    @Test
    fun `the step limit aborts the correction written after the last progress`() = runTest {
        lateinit var fixtures: Fixtures
        var gameBeforeAbort: Game? = null
        fixtures = scriptedCommandFixtures(beforeAbort = { gameBeforeAbort = fixtures.gameRepo.peekGame(gameId) }) { gameRepo, id ->
            gameRepo.updateGame(id) { current ->
                val players = current!!.tableState.players.mapIndexed { index, player -> if (index == 1) player.copy(score = player.score + 1) else player }
                current.copy(tableState = current.tableState.copy(players = players)) to Unit
            }
        }
        val seeded = fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = FIXED_STRATEGY_KEY)
        fixtures.venueSynchronizer.onSynchronize = {
            val current = fixtures.gameRepo.peekGame(gameId)
            if (currentCoroutineContext()[ExpectedGameScope] == null && current != null && current.decisionRevision > seeded.decisionRevision) {
                fixtures.venueSynchronizer.onSynchronize = null
                fixtures.gameRepo.updateGame(gameId) { game -> game!!.copy(offlinePauseElapsed = game.offlinePauseElapsed + 1.seconds) to Unit }
            }
        }

        fixtures.coordinator.driveAutomatedPlayers(gameId, maxAutomatedSteps = 1)

        assertNull(fixtures.venueSynchronizer.onSynchronize, "The correction should have been written after the command.")
        assertEquals(GameAbortReasonIds.AUTOMATIC_DECISION_FAILED, fixtures.abortReason)
        val aborted = assertNotNull(fixtures.abortedGame)
        assertEquals(assertNotNull(gameBeforeAbort), aborted)
        assertEquals(seeded.offlinePauseElapsed + 1.seconds, aborted.offlinePauseElapsed)
        assertEquals(seeded.decisionRevision + 1, aborted.decisionRevision)
        assertTrue(assertNotNull(fixtures.abortDiagnostic).endsWith("decision revision ${aborted.decisionRevision}"))
    }

    /**
     * 建立 AI 以固定策略送出 [ScriptedCommand] 的測試依賴，命令以 [write] 寫入後成功。
     *
     * @param beforeAbort 中止替身比對前執行的動作。
     * @param write 命令在這一步的協程內做的寫入。
     * @return 測試依賴。
     */
    private fun scriptedCommandFixtures(beforeAbort: suspend () -> Unit = {}, write: suspend (FakeGameRepository, Uuid) -> Unit): Fixtures {
        lateinit var fixtures: Fixtures
        fixtures = Fixtures(
            extraStrategies = mapOf(FIXED_STRATEGY_KEY to FixedCommandStrategy(GameCommand.Extension(ScriptedCommand))),
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = scriptedHandler { _, id, _ ->
                        write(fixtures.gameRepo, id)
                        Outcome.Success(Unit)
                    },
                )
            },
            beforeAbort = beforeAbort,
        )
        return fixtures
    }

    /**
     * 寫入一局輪到 AI 捨牌、捨牌後只剩真人可能回應的對局。
     *
     * @param fixtures 測試依賴。
     */
    private suspend fun seedSingleAiDiscard(fixtures: Fixtures) {
        val aiId = Uuid.random()
        val ai = FakeMahjongPlayerFactory.create(
            id = aiId,
            initialSeat = Wind.EAST,
            hand = Hand(lastDrawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5))),
            components = riichiDeclarationComponents(),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(ai, FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)),
            config = RiichiRuleConfig(),
            tileWall = TileWall(listOf(FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 9)))),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table, mapOf(aiId to RandomAiStrategy.KEY))
    }

    /** 主要命令被拒後，解析後備命令時規則丟出一般例外：以送出前讀到的對局中止，這一步停止。 */
    @Test
    fun `a rule failure while resolving the fallback aborts the game it read`() = runTest {
        var failDiscardable = false
        val fixtures = Fixtures(
            extraStrategies = mapOf(FIXED_STRATEGY_KEY to FixedCommandStrategy(GameCommand.Extension(EarlyRejectCommand))),
            extraCommandHandlers = { registry -> registry.register(definition = earlyRejectHandler { failDiscardable = true }) },
            ruleModuleDecorator = { delegate -> DiscardableFailingRuleModule(delegate) { failDiscardable } },
        )
        val seeded = fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = FIXED_STRATEGY_KEY)

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertEquals(1, fixtures.abortCount)
        assertEquals(GameAbortReasonIds.RULE_EXECUTION_FAILED, fixtures.abortReason)
        assertEquals(seeded, fixtures.abortedGame)
    }

    /** AI 擷取時可見性投影失敗不是規則失敗：不中止，失敗原樣往外丟。 */
    @Test
    fun `a projection failure while capturing does not abort`() = runTest {
        val projectionFailure = IllegalStateException("projection")
        val fixtures = Fixtures(aiSnapshotFailure = projectionFailure)
        seedSingleAiDiscard(fixtures)

        val thrown = assertFailsWith<IllegalStateException> { fixtures.coordinator.driveAutomatedPlayers(gameId) }

        assertEquals(projectionFailure.message, thrown.message)
        assertEquals(0, fixtures.abortCount)
        assertNotNull(fixtures.gameRepo.peekGame(gameId))
    }

    /** 這一輪開始之後同一場地換上新的一場時，不論換場發生在步驟開始前後，都不替新的一場決策或提交。 */
    @Test
    fun `a step never advances a match that replaced the one it started for`() = runTest {
        for (readsBeforeChange in 1..3) {
            val strategy = FixedCommandStrategy(GameCommand.Extension(EarlyRejectCommand))
            val fixtures = Fixtures(extraStrategies = mapOf(FIXED_STRATEGY_KEY to strategy))
            val seeded = fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = FIXED_STRATEGY_KEY)
            val replacement = seeded.copy(matchId = Uuid.random())
            fixtures.changeAfterReads(readsBeforeChange = readsBeforeChange, changed = replacement)

            assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId), "reads before change: $readsBeforeChange")

            assertEquals(0, strategy.calls, "reads before change: $readsBeforeChange")
            assertEquals(replacement.matchId, fixtures.gameRepo.peekGame(gameId)?.matchId, "reads before change: $readsBeforeChange")
            assertEquals(0, fixtures.abortCount, "reads before change: $readsBeforeChange")
        }
    }

    /**
     * 代打這一步的任何一筆權威寫入之前，同一場地換上新的一場（同一位玩家也在代打名單、留有中斷的思考時間）時，新的一場完全不被寫入：
     * 不替它摸打、開窗、解除代打、消耗中斷的思考時間或記活動，這一步停止，也不中止任何一場。
     */
    @Test
    fun `a match replaced before any write of a forced step is never written`() = runTest {
        val playerId = Uuid.random()
        val seeded = forcedTurn(playerId)
        val clean = Fixtures()
        clean.gameRepo.setGame(seeded)
        assertTrue(clean.coordinator.advanceAutomatedPlayerStep(gameId))
        val writes = clean.gameRepo.writeCount
        assertTrue(writes >= 4, "writes: $writes")

        for (writeIndex in 1..writes) {
            val fixtures = Fixtures()
            fixtures.gameRepo.setGame(seeded)
            val replacement = seeded.copy(matchId = Uuid.random()).withInterruptedBase(playerId, 3.seconds)
            fixtures.replaceBeforeWrite(writeIndex, replacement)

            assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId), "write: $writeIndex")

            assertEquals(replacement, fixtures.gameRepo.peekGame(gameId), "write: $writeIndex")
            assertEquals(0, fixtures.abortCount, "write: $writeIndex")
        }
    }

    /**
     * 真人命令的任何一筆權威寫入之前，同一場地換上新的一場時，新的一場完全不被寫入。換場在命令寫入之前時回報局面已被取代；
     * 命令已套用之後才換場時，命令照常成功，之後的銜接、計時校正與活動記錄不寫入新的一場。
     */
    @Test
    fun `a match replaced during a player command is never written`() = runTest {
        val playerId = Uuid.random()
        val seeded = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        val discard = GameCommand.Discard(seeded.tableState.players.first { it.id == playerId }.hand.lastDrawn!!.id)
        val clean = Fixtures()
        clean.gameRepo.setGame(seeded)
        assertEquals(Outcome.Success(Unit), clean.coordinator.dispatch(gameId, playerId, discard).outcome)
        val writes = clean.gameRepo.writeCount

        val results = (1..writes).map { writeIndex ->
            val fixtures = Fixtures()
            fixtures.gameRepo.setGame(seeded)
            val replacement = seeded.copy(matchId = Uuid.random()).withInterruptedBase(playerId, 3.seconds)
            fixtures.replaceBeforeWrite(writeIndex, replacement)

            val result = fixtures.coordinator.dispatch(gameId, playerId, discard).outcome

            assertEquals(replacement, fixtures.gameRepo.peekGame(gameId), "write: $writeIndex")
            assertEquals(0, fixtures.abortCount, "write: $writeIndex")
            result
        }
        assertTrue(Outcome.Error(GameError.Superseded(gameId)) in results, "results: $results")
        assertTrue(Outcome.Success(Unit) in results, "results: $results")
        assertEquals(setOf(Outcome.Error(GameError.Superseded(gameId)), Outcome.Success(Unit)), results.toSet())
    }

    /**
     * 公開的恢復入口讀到待完成流程之後、任何一筆權威寫入之前，同一場地換上同樣排定這個流程的新一場時，新的一場完全不被寫入，
     * 回報偵測到待完成流程，也不中止任何一場。
     */
    @Test
    fun `a match replaced during a public resume is never written`() = runTest {
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST), FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
        )
        val seeded = Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), pendingTransition = PendingGameTransition.SettleExhaustiveDraw)
        val clean = Fixtures()
        clean.gameRepo.setGame(seeded)
        val seedWrites = clean.gameRepo.writeCount
        // 每一筆寫入都在讀到的那一場的預期範圍內，包括本身不帶條件的用例（例如回房）。
        val scopes = mutableListOf<Uuid?>()
        clean.gameRepo.beforeWrite = { scopes += expectedMatchScopeFor(gameId)?.matchId }
        assertTrue(clean.coordinator.resumePendingGameTransition(gameId))
        assertEquals(PendingGameTransition.AdvanceRound, clean.gameRepo.peekGame(gameId)?.pendingTransition)
        assertTrue(scopes.isNotEmpty() && scopes.all { it == seeded.matchId }, "scopes: $scopes")
        val writes = clean.gameRepo.writeCount - seedWrites
        assertTrue(writes >= 1, "writes: $writes")

        for (writeIndex in 1..writes) {
            val fixtures = Fixtures()
            fixtures.gameRepo.setGame(seeded)
            val replacement = seeded.copy(matchId = Uuid.random())
            fixtures.replaceBeforeWrite(writeIndex, replacement)

            assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId), "write: $writeIndex")

            assertEquals(replacement, fixtures.gameRepo.peekGame(gameId), "write: $writeIndex")
            assertEquals(0, fixtures.abortCount, "write: $writeIndex")
        }
    }

    /**
     * 真人命令的任何一次讀取之後，同一場地換上不接受命令（已排定換局）的新一場時，新的一場完全不被寫入，命令也不依新的一場拒絕：
     * 換場在命令寫入之前時回報局面已被取代，之後才換場時命令照常成功。
     */
    @Test
    fun `a match replaced after any read of a player command is never written`() = runTest {
        val playerId = Uuid.random()
        val seeded = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        val discard = GameCommand.Discard(seeded.tableState.players.first { it.id == playerId }.hand.lastDrawn!!.id)
        val clean = Fixtures()
        clean.gameRepo.setGame(seeded)
        val readsBefore = clean.gameRepo.getGameCallCount
        assertEquals(Outcome.Success(Unit), clean.coordinator.dispatch(gameId, playerId, discard).outcome)
        val reads = clean.gameRepo.getGameCallCount - readsBefore
        assertTrue(reads >= 3, "reads: $reads")

        val results = (1..reads).map { readIndex ->
            val fixtures = Fixtures()
            fixtures.gameRepo.setGame(seeded)
            val replacement = seeded.copy(matchId = Uuid.random(), pendingTransition = PendingGameTransition.AdvanceRound)
            var seen = 0
            fixtures.gameRepo.afterGetGame = {
                if (++seen == readIndex) {
                    fixtures.gameRepo.afterGetGame = null
                    fixtures.gameRepo.setGame(replacement)
                }
            }

            val result = fixtures.coordinator.dispatch(gameId, playerId, discard).outcome

            assertEquals(replacement, fixtures.gameRepo.peekGame(gameId), "read: $readIndex")
            assertEquals(0, fixtures.abortCount, "read: $readIndex")
            result
        }
        assertEquals(setOf(Outcome.Error(GameError.Superseded(gameId)), Outcome.Success(Unit)), results.toSet())
    }

    /**
     * 命令先有一筆寫入生效、之後才被拒絕時，對局已接受這個命令，但沒有完成玩家的決策：
     *
     * - 結果保留拒絕，記為已生效、已接受、未完成；接受紀錄同樣看得到已生效。
     * - 生效的寫入讓對局進入下一局，不把主動操作記到新的一局。
     */
    @Test
    fun `a partially applied player command is accepted without completing the decision`() = runTest {
        val fixtures = Fixtures(
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = scriptedHandler { context, gameId, playerId ->
                        context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction), NEXT_ROUND_SERIAL)
                        Outcome.Error(GameError.UnsupportedAction(gameId, playerId))
                    },
                )
            },
        )
        val playerId = Uuid.random()
        val seeded = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        fixtures.gameRepo.setGame(seeded)
        val adoption = CommandAdoption()

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand), adoption = adoption)

        assertEquals(Outcome.Error(GameError.UnsupportedAction(gameId, playerId)), result.outcome)
        assertTrue(result.applied && result.accepted && !result.completed, "result: $result")
        assertTrue(adoption.applied && adoption.accepted && !adoption.succeeded)
        val updated = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(seeded.tableState.roundSerial + 1, updated.tableState.roundSerial)
        assertEquals(RoundPlayerActivity(), updated.roundActivity)
    }

    /**
     * 擴充命令第一筆寫入採用之後，命令外掛上續打等待：第二筆寫入落在等待上被拒。之後命令外又移除等待，第三筆寫入讀到的對局本身
     * 可以接受，仍因同一個拒絕被擋下，拒絕不會因第二筆被攔下而解除。第一筆寫入的結果保留，命令之後的接續不改變對局。
     */
    @Test
    fun `an extension command refused on a continuation wait stays refused for its later writes`() = runTest {
        val outcome = runThreeWriteCommand { index, game ->
            when (index) {
                0 -> PendingGameTransition.AwaitContinuationPresentation(game.nextDecisionRevision()).let { wait -> game.copy(pendingTransition = wait, decisionRevision = wait.instance) }
                else -> game.copy(pendingTransition = null)
            }
        }

        assertEquals(listOf(true, false, false), outcome.writesSucceeded)
        assertEquals(CommandWriteRejection.NOT_ACCEPTED, outcome.rejection)
        val written = assertNotNull(outcome.fixtures.gameRepo.getGame(gameId))
        assertEquals(outcome.interjected.last(), written)
        assertNull(written.pendingTransition)
        assertEquals(outcome.seeded.tableState.comboCount + 1, written.tableState.comboCount)
        assertTrue(outcome.result.applied, "result: ${outcome.result}")
        assertEquals(0, outcome.fixtures.abortCount)
    }

    /** 對照：第一筆寫入採用之後，命令外改變的不是等待也不是規則選擇（只改點數），命令之後的寫入照常採用。 */
    @Test
    fun `an extension command keeps writing after another change between its writes`() = runTest {
        val outcome = runThreeWriteCommand { _, game ->
            game.copy(tableState = game.tableState.copy(players = game.tableState.players.map { it.copy(score = it.score + 100) }))
        }

        assertEquals(listOf(true, true, true), outcome.writesSucceeded)
        assertNull(outcome.rejection)
        val written = assertNotNull(outcome.fixtures.gameRepo.getGame(gameId))
        assertEquals(outcome.seeded.tableState.comboCount + 3, written.tableState.comboCount)
        assertEquals(outcome.seeded.tableState.players.map { it.score + 200 }, written.tableState.players.map { it.score })
        assertEquals(0, outcome.fixtures.abortCount)
    }

    /**
     * [runThreeWriteCommand] 的結果。
     *
     * @property fixtures 受測環境。
     * @property seeded 命令開始前的對局。
     * @property interjected 第一、二筆寫入之後由命令外寫入的對局，依序排列。
     * @property writesSucceeded 三筆寫入各自是否成功。
     * @property rejection 命令結束時記下的拒絕原因。
     * @property result 命令的結果。
     */
    private class ThreeWriteOutcome(
        val fixtures: Fixtures,
        val seeded: Game,
        val interjected: List<Game>,
        val writesSucceeded: List<Boolean>,
        val rejection: CommandWriteRejection?,
        val result: GameCommandResult,
    )

    /**
     * 讓一個擴充命令連續寫三筆加連莊數的寫入；第一、二筆寫入之後各由命令外寫入一次 [interject] 的結果。
     *
     * @param interject 由寫入次序（從 0 起算）與那筆寫入之後的對局，算出命令外寫入的對局。
     * @return 結果。
     */
    private suspend fun runThreeWriteCommand(interject: (index: Int, game: Game) -> Game): ThreeWriteOutcome {
        lateinit var repository: FakeGameRepository
        val interjected = mutableListOf<Game>()
        val writesSucceeded = mutableListOf<Boolean>()
        var rejection: CommandWriteRejection? = null
        val fixtures = Fixtures(
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = scriptedHandler { context, gameId, playerId ->
                        repeat(3) { index ->
                            val written = runCatching { context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction), NEXT_COMBO) }
                            writesSucceeded += written.getOrNull() == Outcome.Success(Unit)
                            if (index < 2) {
                                val other = interject(index, checkNotNull(repository.peekGame(gameId)))
                                repository.setGame(other)
                                interjected += other
                            }
                        }
                        rejection = currentCoroutineContext()[CommandWriteGuard]?.rejection
                        Outcome.Success(Unit)
                    },
                )
            },
        )
        repository = fixtures.gameRepo
        val playerId = Uuid.random()
        val seeded = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        fixtures.gameRepo.setGame(seeded)

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand))

        return ThreeWriteOutcome(fixtures, seeded, interjected, writesSucceeded, rejection, result)
    }

    /** 命令在同一局接受了玩家的決策、之後才被拒絕時，結果保留拒絕，接受決策的那一筆寫入仍記下玩家主動操作過。 */
    @Test
    fun `a decision adopted before a later rejection still counts as the player acting`() = runTest {
        val fixtures = Fixtures(
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = scriptedHandler { context, gameId, playerId ->
                        context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction), NEXT_COMBO)
                        Outcome.Error(GameError.UnsupportedAction(gameId, playerId))
                    },
                )
            },
        )
        val playerId = Uuid.random()
        val seeded = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        fixtures.gameRepo.setGame(seeded)
        val writes = fixtures.recordWrites()

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand))

        assertEquals(Outcome.Error(GameError.UnsupportedAction(gameId, playerId)), result.outcome)
        val adopted = writes.first { it.tableState.comboCount != seeded.tableState.comboCount }
        assertEquals(RoundPlayerActivity(activePlayerIds = setOf(playerId)), adopted.roundActivity)
    }

    /** 擴充動作只改變立牌排列、決策修訂不變時，動作本身表明接受了玩家的決策，仍記下主動操作。 */
    @Test
    fun `an extension action that keeps the decision still counts as the player acting`() = runTest {
        val fixtures = Fixtures(
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = scriptedHandler { context, gameId, playerId ->
                        context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction)) { game ->
                            Outcome.Success(game.tableState.copy(players = game.tableState.players.map { it.copy(hand = it.hand.copy(tiles = it.hand.tiles.reversed())) }))
                        }
                    },
                )
            },
        )
        val playerId = Uuid.random()
        val turn = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        val hand = Hand(tiles = listOf(FakeIdentifiedTileFactory.create(Tile.Honor.East), FakeIdentifiedTileFactory.create(Tile.Honor.South)), lastDrawn = FakeIdentifiedTileFactory.create(Tile.Honor.West))
        val seeded = turn.copy(tableState = turn.tableState.copy(players = turn.tableState.players.map { if (it.id == playerId) it.copy(hand = hand) else it }))
        fixtures.gameRepo.setGame(seeded)

        assertEquals(Outcome.Success(Unit), fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand)).outcome)

        val updated = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(seeded.decisionRevision, updated.decisionRevision)
        assertEquals(RoundPlayerActivity(activePlayerIds = setOf(playerId)), updated.roundActivity)
    }

    /** 命令的寫入沒有換掉玩家的決策時（擴充動作只改變立牌排列），命令之後的校正沿用原本的計時器，繼續倒數。 */
    @Test
    fun `a command that keeps the decision keeps the running timer`() = runTest {
        val fixtures = Fixtures(
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = scriptedHandler { context, gameId, playerId ->
                        context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction)) { game ->
                            Outcome.Success(game.tableState.copy(players = game.tableState.players.map { it.copy(hand = it.hand.copy(tiles = it.hand.tiles.reversed())) }))
                        }
                    },
                )
            },
        )
        val playerId = Uuid.random()
        val turn = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        val hand = Hand(tiles = listOf(FakeIdentifiedTileFactory.create(Tile.Honor.East), FakeIdentifiedTileFactory.create(Tile.Honor.South)), lastDrawn = FakeIdentifiedTileFactory.create(Tile.Honor.West))
        fixtures.gameRepo.setGame(turn.copy(tableState = turn.tableState.copy(players = turn.tableState.players.map { if (it.id == playerId) it.copy(hand = hand) else it })))
        val full = fixtures.decisionTimerManager.reconcile(gameId).getValue(playerId).time.baseRemaining
        fixtures.clock.now += 1.seconds

        assertEquals(Outcome.Success(Unit), fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand)).outcome)

        assertEquals(full - 1.seconds, fixtures.decisionTimerManager.getStatuses(gameId).getValue(playerId).time.baseRemaining)
    }

    /** 命令的寫入換掉了玩家的決策時，即使命令最後被拒絕，命令之後的校正也結算舊計時器，給新的決策完整基本思考時間。 */
    @Test
    fun `a command that replaces the decision restarts the timer even when rejected`() = runTest {
        val fixtures = Fixtures(
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = scriptedHandler { context, gameId, playerId ->
                        context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction), NEXT_COMBO)
                        Outcome.Error(GameError.UnsupportedAction(gameId, playerId))
                    },
                )
            },
        )
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet()))
        val before = assertNotNull(fixtures.decisionOf(playerId))
        val full = fixtures.decisionTimerManager.reconcile(gameId).getValue(playerId).time.baseRemaining
        fixtures.clock.now += 1.seconds

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand))

        assertEquals(Outcome.Error(GameError.UnsupportedAction(gameId, playerId)), result.outcome)
        assertTrue(result.applied, "result: $result")
        assertNotEquals(before, fixtures.decisionOf(playerId))
        assertEquals(full, fixtures.decisionTimerManager.getStatuses(gameId).getValue(playerId).time.baseRemaining)
    }

    /** 擴充動作回報成功、但牌桌沒有改變時，沒有接受決策的寫入，不記玩家主動操作過。 */
    @Test
    fun `an extension action that changes nothing does not count as the player acting`() = runTest {
        val fixtures = Fixtures(
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = scriptedHandler { context, gameId, playerId ->
                        context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction)) { game -> Outcome.Success(game.tableState) }
                    },
                )
            },
        )
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet()))

        assertEquals(Outcome.Success(Unit), fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand)).outcome)
        assertEquals(RoundPlayerActivity(), fixtures.gameRepo.getGame(gameId)?.roundActivity)
    }

    /** 代打的捨牌、逾時紀錄與解除強制自動操作在同一筆寫入出現；之前的寫入都沒有。 */
    @Test
    fun `the forced discard writes the timeout and the release with it`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(forcedTurn(playerId))
        val writes = fixtures.recordWrites()

        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        val discarded = writes.indexOfFirst { game -> game.tableState.players.first { it.id == playerId }.discardPile.entries.isNotEmpty() }
        assertEquals(RoundPlayerActivity(timedOutPlayerIds = setOf(playerId)), writes[discarded].roundActivity)
        assertTrue(playerId !in writes[discarded].forcedAutoPlayPlayerIds)
        assertTrue(writes.take(discarded).all { it.roundActivity == RoundPlayerActivity() && playerId in it.forcedAutoPlayPlayerIds })
    }

    /** 代打的捨牌提交之後、命令的銜接結束之前，同一位玩家再次被列入強制自動操作名單：這個新標記保留。 */
    @Test
    fun `a forced auto play claimed again after the forced discard stays`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(forcedTurn(playerId))
        fixtures.gameRepo.afterUpdateGame = {
            val current = checkNotNull(fixtures.gameRepo.peekGame(gameId))
            if (current.tableState.players.first { it.id == playerId }.discardPile.entries.isNotEmpty()) {
                fixtures.gameRepo.afterUpdateGame = null
                fixtures.gameRepo.setGame(current.copy(forcedAutoPlayPlayerIds = setOf(playerId)))
            }
        }

        fixtures.coordinator.advanceAutomatedPlayerStep(gameId)

        assertEquals(setOf(playerId), fixtures.gameRepo.getGame(gameId)?.forcedAutoPlayPlayerIds)
    }

    /**
     * 輪到逾時的玩家摸牌時，伺服器代摸的那一筆寫入同時記下逾時並解除強制自動操作，之後的捨牌交還玩家自己決定。
     * 代摸後的計時只建立一次：命令校正計時後第一次讀到的自己回合計時一路接續，之後經過的時間照常從基本思考時間扣除。
     */
    @Test
    fun `the forced draw releases the player before the discard`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(forcedDraw(playerId))
        val writes = fixtures.recordWrites()
        var firstOwnTurn: Pair<Duration, Duration>? = null
        fixtures.gameRepo.afterGetGame = {
            if (fixtures.gameRepo.peekGame(gameId)?.tableState?.players?.first { it.id == playerId }?.hand?.lastDrawn != null) {
                val status = fixtures.decisionTimerManager.getStatuses(gameId)[playerId]
                if (firstOwnTurn == null && status?.phase == PlayerDecisionPhase.OWN_TURN) firstOwnTurn = status.time.baseRemaining to fixtures.clock.now
                fixtures.clock.now += 1.seconds
            }
        }

        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        fixtures.gameRepo.afterGetGame = null

        val drawn = writes.first { game -> game.tableState.players.first { it.id == playerId }.hand.lastDrawn != null }
        assertEquals(RoundPlayerActivity(timedOutPlayerIds = setOf(playerId)), drawn.roundActivity)
        assertTrue(playerId !in drawn.forcedAutoPlayPlayerIds)
        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        assertTrue(assertNotNull(fixtures.gameRepo.getGame(gameId)).tableState.players.first { it.id == playerId }.discardPile.entries.isEmpty())
        val status = fixtures.decisionTimerManager.getStatuses(gameId).getValue(playerId)
        assertEquals(PlayerDecisionPhase.OWN_TURN, status.phase)
        val (baseAtFirstRead, firstReadAt) = assertNotNull(firstOwnTurn)
        assertEquals(baseAtFirstRead - (fixtures.clock.now - firstReadAt), status.time.baseRemaining)
    }

    /** 玩家自己摸牌時，摸牌的那一筆寫入同時記下主動操作。 */
    @Test
    fun `the player's own draw records the activity with the draw`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(forcedDraw(playerId).copy(forcedAutoPlayPlayerIds = emptySet()))
        val writes = fixtures.recordWrites()

        assertTrue(fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).completed)

        val drawn = writes.first { game -> game.tableState.players.first { it.id == playerId }.hand.lastDrawn != null }
        assertEquals(RoundPlayerActivity(activePlayerIds = setOf(playerId)), drawn.roundActivity)
    }

    /** 逾時真人的規則選擇提交、逾時紀錄與解除強制自動操作在同一筆寫入出現。 */
    @Test
    fun `the forced rule decision writes the timeout and the release with it`() = runTest {
        val fixtures = Fixtures(ruleDecisionResolvers = confirmationResolvers())
        val humanId = Uuid.random()
        fixtures.seedRuleDecision(players = listOf(humanId, Uuid.random()), participants = listOf(humanId), strategyKeys = emptyMap(), forced = setOf(humanId))
        val writes = fixtures.recordWrites()

        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        val submitted = writes.first { game -> game.pendingRuleDecision?.completedPlayerIds?.contains(humanId) != false }
        assertEquals(RoundPlayerActivity(timedOutPlayerIds = setOf(humanId)), submitted.roundActivity)
        assertTrue(humanId !in submitted.forcedAutoPlayPlayerIds)
    }

    /** 命令合法成功、沒有任何寫入（例如重送相同的選擇）時，對局已接受這個命令，但沒有完成決策，也不記玩家主動操作過。 */
    @Test
    fun `a successful command without writes is accepted without completing the decision`() = runTest {
        val fixtures = Fixtures(
            extraCommandHandlers = { registry -> registry.register(definition = scriptedHandler { _, _, _ -> Outcome.Success(Unit) }) },
        )
        val playerId = Uuid.random()
        val seeded = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        fixtures.gameRepo.setGame(seeded)
        val adoption = CommandAdoption()

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand), adoption = adoption)

        assertEquals(Outcome.Success(Unit), result.outcome)
        assertTrue(!result.applied && result.accepted && !result.completed, "result: $result")
        assertTrue(!adoption.applied && adoption.succeeded && adoption.accepted)
        assertEquals(RoundPlayerActivity(), fixtures.gameRepo.getGame(gameId)?.roundActivity)
    }

    /**
     * 命令的第一筆寫入生效之後才丟出無法隔離的錯誤或被取消時，呼叫端仍能從接受紀錄看到已生效，包括包在另一個工作裡被取消時。
     * 沒有寫入就失敗時看不到。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `an adoption stays visible when the command fails after its first write`() = runTest {
        var afterWrite: suspend () -> Unit = { throw FatalTestError() }
        val fixtures = Fixtures(
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = scriptedHandler { context, gameId, playerId ->
                        context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction), NEXT_ROUND_SERIAL)
                        afterWrite()
                        Outcome.Success(Unit)
                    },
                )
            },
        )
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet()))

        val failed = CommandAdoption()
        assertFailsWith<FatalTestError> { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand), adoption = failed) }
        assertTrue(failed.applied && failed.accepted && !failed.succeeded)

        afterWrite = { awaitCancellation() }
        val cancelled = CommandAdoption()
        val job = launch { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand), adoption = cancelled) }
        runCurrent()
        job.cancelAndJoin()
        assertTrue(cancelled.applied && cancelled.accepted)
        assertEquals(listOf(HumanCommandSource.PLAYER, HumanCommandSource.PLAYER), fixtures.adoptedHumanCommands.map { it.source })

        val rejectedFirst = Fixtures(
            extraCommandHandlers = { registry -> registry.register(definition = scriptedHandler { _, _, _ -> throw FatalTestError() }) },
        )
        rejectedFirst.gameRepo.setGame(forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet()))
        val untouched = CommandAdoption()
        assertFailsWith<FatalTestError> { rejectedFirst.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand), adoption = untouched) }
        assertFalse(untouched.accepted)
        assertEquals(emptyList(), rejectedFirst.adoptedHumanCommands)
    }

    /**
     * 被採用的真人命令依決定者回報來源，每次分派一次：
     *
     * - 玩家自己送出為 [HumanCommandSource.PLAYER]；平台代送的機械動作為 [HumanCommandSource.SERVER_ACTION]。
     * - 玩家啟用的自動操作為 [HumanCommandSource.AUTOMATIC_CONTROL]；逾時代打為 [HumanCommandSource.FORCED]。
     * - 被拒絕的命令不回報。
     */
    @Test
    fun `adopted human commands report who decided them`() = runTest {
        val playerId = Uuid.random()
        val turn = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        val discard = GameCommand.Discard(turn.tableState.players.first { it.id == playerId }.hand.lastDrawn!!.id)
        fun adopted(source: HumanCommandSource) = listOf(AdoptedHumanCommand(gameId, turn.matchId, playerId, discard, source))

        val played = Fixtures().apply { gameRepo.setGame(turn) }
        played.coordinator.dispatch(gameId, playerId, discard)
        assertEquals(adopted(HumanCommandSource.PLAYER), played.adoptedHumanCommands)

        val mechanical = Fixtures().apply { gameRepo.setGame(turn) }
        mechanical.coordinator.dispatch(gameId, playerId, discard, initiatedByPlayer = false)
        assertEquals(adopted(HumanCommandSource.SERVER_ACTION), mechanical.adoptedHumanCommands)

        val onBehalf = Fixtures().apply { gameRepo.setGame(turn) }
        onBehalf.coordinator.dispatchOnBehalf(gameId, playerId, discard, expected = assertNotNull(onBehalf.coordinator.readGame(gameId)))
        assertEquals(adopted(HumanCommandSource.SERVER_ACTION), onBehalf.adoptedHumanCommands)

        val automatic = Fixtures().apply {
            gameRepo.setGame(turn.copy(enabledAutomaticControlIdsByPlayerId = mapOf(playerId to setOf(BuiltInAutomaticControlIds.AUTO_TSUMOGIRI))))
        }
        assertTrue(automatic.coordinator.advanceAutomatedPlayerStep(gameId))
        assertEquals(adopted(HumanCommandSource.AUTOMATIC_CONTROL), automatic.adoptedHumanCommands)

        val forced = Fixtures().apply { gameRepo.setGame(turn.copy(forcedAutoPlayPlayerIds = setOf(playerId))) }
        assertTrue(forced.coordinator.advanceAutomatedPlayerStep(gameId))
        assertEquals(adopted(HumanCommandSource.FORCED), forced.adoptedHumanCommands)

        val rejected = Fixtures().apply { gameRepo.setGame(turn.copy(forcedAutoPlayPlayerIds = setOf(playerId))) }
        rejected.coordinator.dispatch(gameId, playerId, discard)
        assertEquals(emptyList(), rejected.adoptedHumanCommands)
    }

    /**
     * 命令本身回報契約矛盾時，結果換成以命令開始前讀到的對局為依據的中止，銜接沒有進行：
     *
     * - 沒有寫入生效時中止這一場。
     * - 已有寫入生效時依據已過期，不中止，結果是中止未被採用（找不到對局）；對局已接受這個命令。
     */
    @Test
    fun `a progression contradiction reported by the command becomes its result`() = runTest {
        suspend fun contradiction(writeFirst: Boolean): Pair<Fixtures, GameCommandResult> {
            val fixtures = Fixtures(
                extraCommandHandlers = { registry ->
                    registry.register(
                        definition = scriptedHandler { context, gameId, playerId ->
                            if (writeFirst) context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction), NEXT_ROUND_SERIAL)
                            Outcome.Error(GameError.InvalidMatchProgression(gameId, "test contradiction"))
                        },
                    )
                },
            )
            val playerId = Uuid.random()
            fixtures.gameRepo.setGame(forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet()))
            return fixtures to fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand))
        }

        val (untouched, rejected) = contradiction(writeFirst = false)
        assertEquals(
            expected = GameCommandResult(Outcome.Error(GameError.MatchAborted(gameId, GameAbortReasonIds.INVALID_PROGRESSION)), applied = false, followUp = CommandFollowUp.Stopped),
            actual = rejected,
        )
        assertEquals(GameAbortReasonIds.INVALID_PROGRESSION, untouched.abortReason)

        val (written, partial) = contradiction(writeFirst = true)
        assertEquals(GameCommandResult(Outcome.Error(GameError.GameNotFound(gameId)), applied = true, followUp = CommandFollowUp.Stopped), partial)
        assertTrue(partial.accepted)
        assertNull(written.abortReason)
        assertNotNull(written.gameRepo.getGame(gameId))
    }

    /** 同一份接受紀錄只能用於一次呼叫：第二次呼叫在任何寫入之前就丟出。 */
    @Test
    fun `an adoption record is used for one call only`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val seeded = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        fixtures.gameRepo.setGame(seeded)
        val reading = assertNotNull(fixtures.coordinator.readGame(gameId))
        val adoption = CommandAdoption()
        val discard = GameCommand.Discard(seeded.tableState.players.first { it.id == playerId }.hand.lastDrawn!!.id)
        fixtures.coordinator.dispatch(gameId, playerId, discard, adoption = adoption)
        val writes = fixtures.gameRepo.writeCount

        assertFailsWith<IllegalStateException> { fixtures.coordinator.dispatch(gameId, playerId, discard, adoption = adoption) }
        assertFailsWith<IllegalStateException> {
            fixtures.coordinator.dispatchOnBehalf(gameId, playerId, discard, expected = reading, adoption = adoption)
        }
        assertEquals(writes, fixtures.gameRepo.writeCount)
    }

    /**
     * 真人命令讀到對局之後、第一筆寫入之前，同一場把送出者列入強制自動操作時，命令在交易內被拒絕，不寫入，回報強制自動操作中，
     * 不回報局面已被取代。
     */
    @Test
    fun `forced auto play claimed after the entry read rejects the first write`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val seeded = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        fixtures.gameRepo.setGame(seeded)
        fixtures.gameRepo.afterGetGame = {
            fixtures.gameRepo.afterGetGame = null
            fixtures.gameRepo.updateGame(gameId) { game -> game!!.copy(forcedAutoPlayPlayerIds = setOf(playerId)) to Unit }
        }
        val discard = GameCommand.Discard(seeded.tableState.players.first { it.id == playerId }.hand.lastDrawn!!.id)

        val result = fixtures.coordinator.dispatch(gameId, playerId, discard)

        assertEquals(Outcome.Error(GameError.ForcedAutoPlayActive(playerId, gameId)), result.outcome)
        assertFalse(result.accepted)
        val current = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(seeded.tableState, current.tableState)
        assertEquals(setOf(playerId), current.forcedAutoPlayPlayerIds)
    }

    /**
     * 玩家看到的決策在命令寫入之前已改變（例如同一場的局面已往下走、改為排定換局）時，命令不執行：
     *
     * - 送出前、命令之前的每一次讀取之後、第一筆寫入的交易內改變，都回報沒有生效的局面已被取代，不回報新局面不接受命令，銜接停止。
     * - 對局維持改變後的樣子，命令沒有寫入。
     * - 送出時場地已沒有對局，同樣回報局面已被取代。
     */
    @Test
    fun `a player command for a decision that has changed is never applied`() = runTest {
        val playerId = Uuid.random()
        val seeded = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        val discard = GameCommand.Discard(seeded.tableState.players.first { it.id == playerId }.hand.lastDrawn!!.id)
        val expected = assertNotNull(seeded.playerDecisionIdentity(playerId, PlayerActionContextResolver()))
        val changed = seeded.copy(decisionRevision = seeded.decisionRevision + 1, pendingTransition = PendingGameTransition.AdvanceRound)
        val clean = Fixtures()
        clean.gameRepo.setGame(seeded)
        val (commandWrite, readsBeforeWrite) = clean.locateCommandWrite { clean.coordinator.dispatch(gameId, playerId, discard, expectedDecision = expected) }
        assertTrue(readsBeforeWrite >= 2, "reads before write: $readsBeforeWrite")
        val stale = GameCommandResult(outcome = Outcome.Error(GameError.Superseded(gameId)), applied = false, followUp = CommandFollowUp.Stopped)

        for (readIndex in 0..readsBeforeWrite) {
            val fixtures = Fixtures()
            fixtures.gameRepo.setGame(if (readIndex == 0) changed else seeded)
            var seen = 0
            fixtures.gameRepo.afterGetGame = {
                if (++seen == readIndex) {
                    fixtures.gameRepo.afterGetGame = null
                    fixtures.gameRepo.setGame(changed)
                }
            }

            assertEquals(stale, fixtures.coordinator.dispatch(gameId, playerId, discard, expectedDecision = expected), "read: $readIndex")

            assertEquals(changed, fixtures.gameRepo.peekGame(gameId), "read: $readIndex")
        }
        val inTransaction = Fixtures()
        inTransaction.gameRepo.setGame(seeded)
        inTransaction.replaceBeforeWrite(commandWrite, changed)

        assertEquals(stale, inTransaction.coordinator.dispatch(gameId, playerId, discard, expectedDecision = expected))

        assertEquals(changed, inTransaction.gameRepo.peekGame(gameId))
        assertEquals(stale, Fixtures().coordinator.dispatch(gameId, playerId, discard, expectedDecision = expected))
    }

    /**
     * 送出依據的那一場（例如玩家點下的牌所屬的場次）：
     *
     * - 讀到的是那一場時照常執行。
     * - 送出時場地已換成別場或沒有對局：回報沒有生效的局面已被取代，別場不受影響。
     * - 讀取之後、第一筆寫入之前換成別場：同樣不寫入新的一場。
     */
    @Test
    fun `a player command for an expected match runs only in that match`() = runTest {
        val playerId = Uuid.random()
        val seeded = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        val discard = GameCommand.Discard(seeded.tableState.players.first { it.id == playerId }.hand.lastDrawn!!.id)
        val replacement = seeded.copy(matchId = Uuid.random())
        val stale = GameCommandResult(outcome = Outcome.Error(GameError.Superseded(gameId)), applied = false, followUp = CommandFollowUp.Stopped)

        val same = Fixtures()
        same.gameRepo.setGame(seeded)
        assertTrue(same.coordinator.dispatch(gameId, playerId, discard, expectedMatchId = seeded.matchId).accepted)

        val replaced = Fixtures()
        replaced.gameRepo.setGame(replacement)
        assertEquals(stale, replaced.coordinator.dispatch(gameId, playerId, discard, expectedMatchId = seeded.matchId))
        assertEquals(replacement, replaced.gameRepo.peekGame(gameId))
        assertEquals(stale, Fixtures().coordinator.dispatch(gameId, playerId, discard, expectedMatchId = seeded.matchId))

        val clean = Fixtures()
        clean.gameRepo.setGame(seeded)
        val (commandWrite, _) = clean.locateCommandWrite { clean.coordinator.dispatch(gameId, playerId, discard, expectedMatchId = seeded.matchId) }
        val inTransaction = Fixtures()
        inTransaction.gameRepo.setGame(seeded)
        inTransaction.replaceBeforeWrite(commandWrite, replacement)

        assertEquals(stale, inTransaction.coordinator.dispatch(gameId, playerId, discard, expectedMatchId = seeded.matchId))
        assertEquals(replacement, inTransaction.gameRepo.peekGame(gameId))
    }

    /** 命令寫入之前只有計時改變時，玩家看到的決策沒變，命令照常執行。 */
    @Test
    fun `a timer change before the write keeps the player's decision`() = runTest {
        val playerId = Uuid.random()
        val seeded = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        val expected = assertNotNull(seeded.playerDecisionIdentity(playerId, PlayerActionContextResolver()))
        val discard = GameCommand.Discard(seeded.tableState.players.first { it.id == playerId }.hand.lastDrawn!!.id)
        val clean = Fixtures()
        clean.gameRepo.setGame(seeded)
        val (commandWrite, _) = clean.locateCommandWrite { clean.coordinator.dispatch(gameId, playerId, discard, expectedDecision = expected) }
        val fixtures = Fixtures()
        fixtures.gameRepo.setGame(seeded)
        fixtures.replaceBeforeWrite(commandWrite, seeded.copy(remainingReserveByPlayerId = seeded.remainingReserveByPlayerId.mapValues { it.value + 3.seconds }))

        val result = fixtures.coordinator.dispatch(gameId, playerId, discard, expectedDecision = expected)

        assertEquals(Outcome.Success(Unit), result.outcome)
        assertTrue(result.completed)
    }

    /**
     * 命令之前的拒絕（呈現忙碌、送出者在強制自動操作名單內）確定時，玩家看到的決策已改變，就回報局面已被取代，不回報原本的拒絕；
     * 決策沒變時照常回報原本的拒絕。
     */
    @Test
    fun `a rejection before the command reports a changed decision as stale`() = runTest {
        val playerId = Uuid.random()
        val ready = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        val discard = GameCommand.Discard(ready.tableState.players.first { it.id == playerId }.hand.lastDrawn!!.id)
        val cases = listOf(
            Triple(ready, true, GameError.UnsupportedAction(gameId, playerId, "mahjongcraft:presentation_busy")),
            Triple(forcedTurn(playerId), false, GameError.ForcedAutoPlayActive(playerId, gameId)),
        )

        cases.forEach { (seeded, busy, rejection) ->
            val expected = assertNotNull(seeded.playerDecisionIdentity(playerId, PlayerActionContextResolver()))
            listOf(false, true).forEach { changes ->
                val fixtures = Fixtures()
                fixtures.gameRepo.setGame(seeded)
                fixtures.presentationBusyGate.setBusy(gameId, busy)
                val changed = seeded.copy(decisionRevision = seeded.decisionRevision + 1)
                if (changes) {
                    fixtures.gameRepo.afterGetGame = {
                        fixtures.gameRepo.afterGetGame = null
                        fixtures.gameRepo.setGame(changed)
                    }
                }

                val result = fixtures.coordinator.dispatch(gameId, playerId, discard, expectedDecision = expected)

                val reported = if (changes) GameError.Superseded(gameId) else rejection
                assertEquals(Outcome.Error(reported), result.outcome, "rejection: $rejection, changes: $changes")
                assertFalse(result.accepted)
                assertEquals(if (changes) changed.tableState else seeded.tableState, fixtures.gameRepo.peekGame(gameId)?.tableState)
            }
        }
    }

    /**
     * 命令沒有改變對局就回傳、這期間玩家看到的決策已改變時：
     *
     * - 合法成功或一般拒絕都改為沒有生效的局面已被取代。
     * - 中止對局的回報照原樣回傳；契約矛盾與牌山摸完的回報照原本的方式處理，不改為局面已被取代。
     * - 不帶決策時照原樣回傳。
     */
    @Test
    fun `a command returning without a write rechecks the player's decision`() = runTest {
        var changeGame: () -> Unit = {}
        var outcome: Outcome<Unit, GameError> = Outcome.Success(Unit)
        val fixtures = Fixtures(
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = scriptedHandler { _, _, _ ->
                        changeGame()
                        outcome
                    },
                )
            },
        )
        val playerId = Uuid.random()
        val seeded = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        val expected = assertNotNull(seeded.playerDecisionIdentity(playerId, PlayerActionContextResolver()))
        val changed = seeded.copy(decisionRevision = seeded.decisionRevision + 1)
        changeGame = { fixtures.gameRepo.setGame(changed) }
        val command = GameCommand.Extension(ScriptedCommand)
        val aborted = GameError.MatchAborted(gameId, "test")
        val cases = listOf(
            Outcome.Success(Unit) to Outcome.Error(GameError.Superseded(gameId)),
            Outcome.Error(GameError.UnsupportedAction(gameId, playerId)) to Outcome.Error(GameError.Superseded(gameId)),
            Outcome.Error(aborted) to Outcome.Error(aborted),
        )

        cases.forEach { (returned, reported) ->
            outcome = returned
            fixtures.gameRepo.setGame(seeded)
            val checked = fixtures.coordinator.dispatch(gameId, playerId, command, expectedDecision = expected)
            fixtures.gameRepo.setGame(seeded)
            val unchecked = fixtures.coordinator.dispatch(gameId, playerId, command)

            assertEquals(reported, checked.outcome, "returned: $returned")
            assertFalse(checked.accepted, "returned: $returned")
            assertEquals(returned, unchecked.outcome, "returned: $returned")
        }
        val progress = listOf(
            GameError.InvalidMatchProgression(gameId, "test contradiction"),
            GameError.WallExhausted(gameId, RoundDecisionBasis.of(changed)),
        )
        progress.forEach { error ->
            outcome = Outcome.Error(error)
            fixtures.gameRepo.setGame(seeded)

            val checked = fixtures.coordinator.dispatch(gameId, playerId, command, expectedDecision = expected)

            assertNotEquals(illegal = Outcome.Error(GameError.Superseded(gameId)), actual = checked.outcome, message = "error: $error")
        }
    }

    /** AI 命令先有一筆寫入生效、之後被規則拒絕時，不改送後備命令，也不當成契約矛盾中止，這一步以生效的寫入算作進展。 */
    @Test
    fun `a partially applied ai command does not fall back`() = runTest {
        val strategy = FixedCommandStrategy(GameCommand.Extension(ScriptedCommand))
        val fixtures = Fixtures(
            extraStrategies = mapOf(FIXED_STRATEGY_KEY to strategy),
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = scriptedHandler { context, gameId, playerId ->
                        context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction), NEXT_ROUND_SERIAL)
                        Outcome.Error(GameError.NotPlayersTurn(playerId, gameId))
                    },
                )
            },
        )
        val aiId = Uuid.random()
        val seeded = fixtures.seedAiTurn(aiId = aiId, strategyKey = FIXED_STRATEGY_KEY)

        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId), "the applied write is progress")

        assertEquals(1, strategy.calls)
        assertEquals(0, fixtures.abortCount)
        val updated = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(seeded.tableState.roundSerial + 1, updated.tableState.roundSerial)
        assertTrue(updated.tableState.players.first { it.id == aiId }.discardPile.entries.isEmpty(), "a fallback discard was sent")
    }

    /**
     * 入口讀到對局之後、命令第一筆寫入之前，場地的對局被移除時，命令沒有生效，結果是局面已被取代，不是找不到對局。
     * 對每一次寫入前的讀取各驗一次。
     */
    @Test
    fun `a match removed before the command writes is superseded`() = runTest {
        val playerId = Uuid.random()
        val seeded = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        val discard = GameCommand.Discard(seeded.tableState.players.first { it.id == playerId }.hand.lastDrawn!!.id)
        val clean = Fixtures()
        clean.gameRepo.setGame(seeded)
        // 命令的寫入生效之前的讀取次數：讀到時手上還有剛摸的牌。
        var readsBeforeWrite = 0
        clean.gameRepo.afterGetGame = {
            val hand = clean.gameRepo.peekGame(gameId)?.tableState?.players?.first { it.id == playerId }?.hand
            if (hand?.lastDrawn != null) readsBeforeWrite = clean.gameRepo.getGameCallCount
        }
        assertTrue(clean.coordinator.dispatch(gameId, playerId, discard).completed)
        assertTrue(readsBeforeWrite >= 2, "reads before the write: $readsBeforeWrite")

        for (removeAfterRead in 1..readsBeforeWrite) {
            val fixtures = Fixtures()
            fixtures.gameRepo.setGame(seeded)
            fixtures.gameRepo.afterGetGame = {
                if (fixtures.gameRepo.getGameCallCount == removeAfterRead) fixtures.gameRepo.removeGame(gameId)
            }

            val result = fixtures.coordinator.dispatch(gameId, playerId, discard)

            assertEquals(
                expected = GameCommandResult(Outcome.Error(GameError.Superseded(gameId)), applied = false, followUp = CommandFollowUp.Stopped),
                actual = result,
                message = "removed after read $removeAfterRead",
            )
            assertNull(fixtures.gameRepo.peekGame(gameId), "removed after read $removeAfterRead")
        }
    }

    /**
     * 命令之前就被拒絕（決策暫停、送出者在強制自動操作名單內）時，入口讀取之後的任何一次讀取、或命令前的計時校正寫入之後，
     * 場地的對局被移除，結果都是局面已被取代，不是一般的拒絕。
     */
    @Test
    fun `a match removed before an early rejection is superseded`() = runTest {
        val playerId = Uuid.random()
        val turn = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        val discard = GameCommand.Discard(turn.tableState.players.first { it.id == playerId }.hand.lastDrawn!!.id)
        val entries = listOf(
            Triple("busy", turn, GameError.UnsupportedAction::class),
            Triple("forced", turn.copy(forcedAutoPlayPlayerIds = setOf(playerId)), GameError.ForcedAutoPlayActive::class),
        )

        for ((name, seeded, rejection) in entries) {
            fun fixturesFor(): Fixtures = Fixtures().also { fixtures ->
                fixtures.gameRepo.setGame(seeded)
                if (name == "busy") fixtures.presentationBusyGate.setBusy(gameId, true)
            }
            val clean = fixturesFor()
            assertEquals(rejection, assertIs<Outcome.Error<GameError>>(clean.coordinator.dispatch(gameId, playerId, discard).outcome).error::class, name)
            val reads = clean.gameRepo.getGameCallCount
            assertTrue(reads >= 2, "$name reads: $reads")

            for (removeAfterRead in 1 until reads) {
                val fixtures = fixturesFor()
                fixtures.gameRepo.afterGetGame = {
                    if (fixtures.gameRepo.getGameCallCount == removeAfterRead) fixtures.gameRepo.removeGame(gameId)
                }

                val result = fixtures.coordinator.dispatch(gameId, playerId, discard)

                assertEquals(
                    expected = GameCommandResult(Outcome.Error(GameError.Superseded(gameId)), applied = false, followUp = CommandFollowUp.Stopped),
                    actual = result,
                    message = "$name removed after read $removeAfterRead",
                )
            }

            // 命令前的計時校正寫入之後才移除。
            val afterTimerWrite = fixturesFor()
            var removed = false
            afterTimerWrite.gameRepo.afterUpdateGame = {
                afterTimerWrite.gameRepo.afterUpdateGame = null
                afterTimerWrite.gameRepo.removeGame(gameId)
                removed = true
            }
            val result = afterTimerWrite.coordinator.dispatch(gameId, playerId, discard)
            // 決策暫停而沒有計時中的決策時，校正只讀不寫。
            if (name == "forced") assertTrue(removed, "the timer reconcile should write")
            if (removed) {
                assertEquals(Outcome.Error(GameError.Superseded(gameId)), result.outcome, "$name removed after the timer write")
            }
        }
    }

    /**
     * 沒有寫入的命令執行期間場地換上新的一場時，命令讀到的是原來那一場，回傳之後結果照常回報（已接受、沒有生效），
     * 新的一場不被寫入。
     */
    @Test
    fun `a match replaced while a command without writes runs keeps its result`() = runTest {
        lateinit var fixtures: Fixtures
        val playerId = Uuid.random()
        val seeded = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        val replacement = seeded.copy(matchId = Uuid.random())
        var writesAtReplacement = -1
        fixtures = Fixtures(
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = scriptedHandler { _, _, _ ->
                        fixtures.gameRepo.setGame(replacement)
                        writesAtReplacement = fixtures.gameRepo.writeCount
                        Outcome.Success(Unit)
                    },
                )
            },
        )
        fixtures.gameRepo.setGame(seeded)

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand))

        assertEquals(Outcome.Success(Unit), result.outcome)
        assertTrue(result.accepted && !result.applied, "result: $result")
        assertEquals(replacement, fixtures.gameRepo.peekGame(gameId))
        assertEquals(writesAtReplacement, fixtures.gameRepo.writeCount)
    }

    /**
     * 建立先寫入一筆結束本局的桌況、再回報 [error] 的處理器。[error] 收到寫入前的局面。
     *
     * @param error 由寫入前的局面算出要回報的錯誤。
     * @return 處理器定義。
     */
    private fun concludingHandler(error: (ExtensionActionState) -> GameError) = scriptedHandler { context, gameId, playerId ->
        var before: ExtensionActionState? = null
        context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction)) { game ->
            before = game
            Outcome.Success(game.tableState.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi))))
        }
        Outcome.Error(error(checkNotNull(before)))
    }

    /**
     * 命令先寫入結束本局、再以寫入前的局面回報牌山摸完時，牌山摸完的依據已過期，但這次寫入登記的本局收尾照常接續，排定換局。
     * 結果保留牌山摸完，已生效，銜接停止；平台代真人送出時同樣保留這個結果，不當成過期。
     */
    @Test
    fun `a wall exhaustion after a concluding write still follows the conclusion`() = runTest {
        val playerId = Uuid.random()
        val seeded = Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0))
        val wallExhausted = GameError.WallExhausted(gameId, RoundDecisionBasis.of(seeded))

        for (onBehalf in listOf(false, true)) {
            val fixtures = Fixtures(extraCommandHandlers = { registry -> registry.register(definition = concludingHandler(ExtensionActionState::wallExhausted)) })
            fixtures.gameRepo.setGame(seeded)
            val command = GameCommand.Extension(ScriptedCommand)

            val result = if (onBehalf) {
                fixtures.coordinator.dispatchOnBehalf(gameId, playerId, command, expected = assertNotNull(fixtures.coordinator.readGame(gameId)))
            } else {
                fixtures.coordinator.dispatch(gameId, playerId, command)
            }

            assertEquals(
                expected = GameCommandResult(Outcome.Error(wallExhausted), applied = true, followUp = CommandFollowUp.Stopped),
                actual = result,
                message = "on behalf: $onBehalf",
            )
            assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.peekGame(gameId)?.pendingTransition, "on behalf: $onBehalf")
            assertEquals(0, fixtures.abortCount)
        }
    }

    /** 命令先寫入結束本局、再回報契約矛盾時，不接續這次寫入登記的本局收尾；中止依據已過期，對局保留待完成的收尾。 */
    @Test
    fun `a progression contradiction after a concluding write is not followed`() = runTest {
        val playerId = Uuid.random()
        val fixtures = Fixtures(
            extraCommandHandlers = { registry ->
                registry.register(definition = concludingHandler { game -> GameError.InvalidMatchProgression(game.tableState.id, "test contradiction") })
            },
        )
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand))

        assertEquals(GameCommandResult(Outcome.Error(GameError.GameNotFound(gameId)), applied = true, followUp = CommandFollowUp.Stopped), result)
        assertIs<PendingGameTransition.ConcludeRound>(fixtures.gameRepo.peekGame(gameId)?.pendingTransition)
        assertNull(fixtures.abortReason)
    }

    /**
     * AI 命令合法成功、沒有任何寫入時，這一步停止、不算進展，即使命令之後的計時校正寫入了對局（例如暫停計時時保存剩餘時間）。
     */
    @Test
    fun `an ai command without writes stops the step`() = runTest {
        lateinit var fixtures: Fixtures
        var returned = false
        val strategy = FixedCommandStrategy(GameCommand.Extension(ScriptedCommand))
        fixtures = Fixtures(
            extraStrategies = mapOf(FIXED_STRATEGY_KEY to strategy),
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = scriptedHandler { _, _, _ ->
                        returned = true
                        Outcome.Success(Unit)
                    },
                )
            },
        )
        val aiId = Uuid.random()
        fixtures.seedAiTurn(aiId = aiId, strategyKey = FIXED_STRATEGY_KEY)
        // 命令回傳之後的第二次讀取在命令後的計時校正內。
        var readsAfterReturn = 0
        var timerWritten = false
        fixtures.gameRepo.afterGetGame = {
            if (returned && ++readsAfterReturn == 2) {
                fixtures.gameRepo.afterGetGame = null
                fixtures.gameRepo.updateGame(gameId) { game ->
                    game!!.copy(remainingReserveByPlayerId = game.remainingReserveByPlayerId + (aiId to 1.seconds)) to Unit
                }
                timerWritten = true
            }
        }

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertTrue(timerWritten)
        assertEquals(1, strategy.calls)
        assertEquals(0, fixtures.abortCount)
    }

    /** 沒有寫入的合法成功回傳之後、命令後的收尾期間被取消時，呼叫端仍能從接受紀錄看到命令已成功。 */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a command without writes cancelled after it returns stays accepted`() = runTest {
        var returned = false
        val fixtures = Fixtures(
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = scriptedHandler { _, _, _ ->
                        returned = true
                        Outcome.Success(Unit)
                    },
                )
            },
        )
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet()))
        var suspended = false
        fixtures.gameRepo.afterGetGame = {
            if (returned) {
                suspended = true
                awaitCancellation()
            }
        }
        val adoption = CommandAdoption()

        val job = launch { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand), adoption = adoption) }
        runCurrent()
        assertTrue(suspended, "the command never reached a read after returning")
        job.cancelAndJoin()

        assertTrue(adoption.succeeded && adoption.accepted && !adoption.applied)
    }

    /**
     * AI 這一步的任何一次呈現忙碌查詢時，同一場地換上新的一場：新的一場完全不被寫入，也不中止任何一場。
     * 換場之後這一步只要再讀過對局，就停止、不回報進展，包括 AI 已出牌之後、命令後的計時校正與接續之前才換場。
     */
    @Test
    fun `a match replaced at any presentation check of an ai step stops it`() = runTest {
        // 交易內的查詢不能插入其他寫入，只在交易之外的查詢換場。
        val outsideWrites = mutableListOf<Int>()
        lateinit var clean: Fixtures
        clean = Fixtures(busyGate = CountingBusyGate(onCheck = { check -> if (!clean.gameRepo.isWriting) outsideWrites += check }))
        seedSingleAiDiscard(clean)
        val seeded = clean.gameRepo.peekGame(gameId)!!
        assertTrue(clean.coordinator.advanceAutomatedPlayerStep(gameId))
        assertTrue(outsideWrites.size >= 3, "checks: $outsideWrites")

        for (checkIndex in outsideWrites) {
            lateinit var fixtures: Fixtures
            val replacement = seeded.copy(matchId = Uuid.random())
            var readsAtReplacement = -1
            val gate = CountingBusyGate(
                onCheck = { check ->
                    if (check == checkIndex) {
                        fixtures.gameRepo.setGame(replacement)
                        readsAtReplacement = fixtures.gameRepo.getGameCallCount
                    }
                },
            )
            fixtures = Fixtures(busyGate = gate)
            fixtures.gameRepo.setGame(seeded)

            val progressed = fixtures.coordinator.advanceAutomatedPlayerStep(gameId)

            if (fixtures.gameRepo.getGameCallCount > readsAtReplacement) assertFalse(progressed, "check: $checkIndex of $outsideWrites")

            assertEquals(replacement, fixtures.gameRepo.peekGame(gameId), "check: $checkIndex")
            assertEquals(0, fixtures.abortCount, "check: $checkIndex")
        }
    }

    /**
     * AI 的規則選擇或摸打已提交之後，命令後的任何一次呈現查詢時同一場地換上新的一場、呈現也開始忙碌：新的一場不被寫入，也不中止。
     * 換場之後這一步只要再讀過對局（例如計時校正只暫停而不寫入之後），就要求停止，不回報進展。摸打之後接續待完成流程前的忙碌查詢
     * （命令後第二次查詢）回報忙碌時，也確認場地仍是這一場。
     */
    @Test
    fun `a match replaced while a presentation starts after an ai command stops the step`() = runTest {
        val seeds = mapOf<String, suspend (Fixtures) -> Unit>(
            "rule decision" to { fixtures ->
                val aiId = Uuid.random()
                fixtures.seedRuleDecision(players = listOf(Uuid.random(), aiId), participants = listOf(aiId), strategyKeys = mapOf(aiId to FIXED_RULE_DECISION_STRATEGY_KEY))
            },
            "turn" to { fixtures -> seedSingleAiDiscard(fixtures) },
        )
        for ((label, seed) in seeds) {
            val outsideWrites = mutableListOf<Int>()
            var checksAtCommit = -1
            lateinit var clean: Fixtures
            val cleanGate = CountingBusyGate(onCheck = { check -> if (!clean.gameRepo.isWriting) outsideWrites += check })
            clean = Fixtures(extraStrategies = mapOf(FIXED_RULE_DECISION_STRATEGY_KEY to FixedRuleDecisionStrategy), ruleDecisionResolvers = confirmationResolvers(), busyGate = cleanGate)
            seed(clean)
            val seeded = clean.gameRepo.peekGame(gameId)!!
            clean.gameRepo.afterUpdateGame = {
                val current = clean.gameRepo.peekGame(gameId)
                val committed = current?.tableState != seeded.tableState || current.pendingRuleDecision != seeded.pendingRuleDecision
                if (checksAtCommit < 0 && committed) checksAtCommit = cleanGate.busyChecks
            }
            assertTrue(clean.coordinator.advanceAutomatedPlayerStep(gameId), label)
            val afterCommit = outsideWrites.filter { it > checksAtCommit }
            assertTrue(checksAtCommit > 0 && afterCommit.isNotEmpty(), "$label: $checksAtCommit / $outsideWrites")

            var readAfterReplacement = false
            for (checkIndex in afterCommit) {
                lateinit var fixtures: Fixtures
                val replacement = seeded.copy(matchId = Uuid.random())
                var readsAtReplacement = -1
                val gate = ReplacingBusyGate(at = checkIndex) {
                    fixtures.gameRepo.setGame(replacement)
                    readsAtReplacement = fixtures.gameRepo.getGameCallCount
                }
                fixtures = Fixtures(extraStrategies = mapOf(FIXED_RULE_DECISION_STRATEGY_KEY to FixedRuleDecisionStrategy), ruleDecisionResolvers = confirmationResolvers(), busyGate = gate)
                fixtures.gameRepo.setGame(seeded)

                val progressed = fixtures.coordinator.advanceAutomatedPlayerStep(gameId)

                val confirmsAfterBusy = label == "turn" && checkIndex == afterCommit[1]
                if (confirmsAfterBusy || fixtures.gameRepo.getGameCallCount > readsAtReplacement) {
                    readAfterReplacement = true
                    assertFalse(progressed, "$label check: $checkIndex of $afterCommit")
                }

                assertEquals(replacement, fixtures.gameRepo.peekGame(gameId), "$label check: $checkIndex")
                assertEquals(0, fixtures.abortCount, "$label check: $checkIndex")
            }
            assertTrue(readAfterReplacement, label)
        }
    }

    /** AI 的命令在最後一次呈現查詢之後、寫入交易之前遇到開始忙碌的呈現：不寫入，這一步停止，不改送後備也不中止。 */
    @Test
    fun `an ai command is not written once a presentation starts before its transaction`() = runTest {
        val cleanGate = CountingBusyGate()
        val clean = Fixtures(busyGate = cleanGate)
        seedSingleAiDiscard(clean)
        val seeded = clean.gameRepo.peekGame(gameId)!!
        // 命令那筆寫入開始時已查詢的次數；下一次查詢就是交易內的那一次。
        var atWriteStart = 0
        var checksAtCommandWrite = -1
        clean.gameRepo.beforeWrite = { atWriteStart = cleanGate.busyChecks }
        clean.gameRepo.afterUpdateGame = {
            if (checksAtCommandWrite < 0 && clean.gameRepo.peekGame(gameId)?.tableState != seeded.tableState) checksAtCommandWrite = atWriteStart
        }
        assertTrue(clean.coordinator.advanceAutomatedPlayerStep(gameId))
        assertTrue(checksAtCommandWrite > 0, "checks: $checksAtCommandWrite")

        val gate = BusyFromCheckGate(firstBusyCheck = checksAtCommandWrite + 1)
        val fixtures = Fixtures(busyGate = gate)
        fixtures.gameRepo.setGame(seeded)

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertEquals(seeded, fixtures.gameRepo.peekGame(gameId))
        assertEquals(0, fixtures.abortCount)
    }

    /** 以呼叫端讀到的場次恢復時，第一次讀取就發現場地已換成另一場或已沒有對局：即使呈現忙碌，也回報停止，呼叫端這一輪不再推進。 */
    @Test
    fun `a resume for a match that is gone reports a stop even while busy`() = runTest {
        val fixtures = Fixtures(busyGate = BusyFromCheckGate(firstBusyCheck = 1))
        fixtures.gameRepo.setGame(forcedTurn(Uuid.random()))
        val current = fixtures.gameRepo.peekGame(gameId)!!

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId, Uuid.random()))
        assertFalse(fixtures.coordinator.resumePendingGameTransition(gameId, current.matchId))
        fixtures.gameRepo.removeGame(gameId)
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId, current.matchId))
    }

    /** 管理器的一輪恢復、推進與後續檢查只屬於這一輪先讀到的那一場：讀到之後才換成新的一場時，不替新的一場推進或做後續檢查。 */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `an advance round never drives a match that replaced the one it read`() = runTest {
        val fixtures = Fixtures()
        seedSingleAiDiscard(fixtures)
        val replacement = fixtures.gameRepo.peekGame(gameId)!!.copy(matchId = Uuid.random())
        fixtures.gameRepo.afterGetGame = {
            fixtures.gameRepo.afterGetGame = null
            fixtures.gameRepo.setGame(replacement)
        }
        var followUps = 0
        val failures = mutableListOf<Exception>()
        val manager = AutomatedAdvanceManager.forCoordinator(
            scope = this,
            dispatcher = StandardTestDispatcher(testScheduler),
            coordinator = fixtures.coordinator,
            followUp = { _, _ -> followUps++ > 0 },
            failureReporter = { _, error -> failures += error },
        )

        manager.request(gameId)
        runCurrent()

        assertEquals(replacement, fixtures.gameRepo.peekGame(gameId))
        assertEquals(0, followUps)
        assertEquals(emptyList(), failures)
        assertEquals(0, fixtures.abortCount)
        assertFalse(manager.isAdvancing(gameId))
    }

    /**
     * AI 計算期間有推進鏈之外的寫入（純校正、改回原值、排定換局或換場）時，不論策略成功或失敗，這一輪過期：
     * 不提交、不試後備、不中止、不做後續檢查，也不自行再推進。
     */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `an outside write during the ai computation supersedes the managed round`() = runTest {
        val changes: List<Pair<String, (Game) -> List<Game>>> = listOf(
            "correction" to { game -> listOf(game.copy(automaticControlRevision = game.automaticControlRevision + 1)) },
            "content restored" to { game -> listOf(game.copy(automaticControlRevision = game.automaticControlRevision + 1), game) },
            "other write" to { game -> listOf(ExternalChange.OTHER_WRITE.apply(game)) },
            "new match" to { game -> listOf(ExternalChange.NEW_MATCH.apply(game)) },
        )
        for (ending in listOf(StrategyEnding.SUCCEEDS, StrategyEnding.FAILS)) {
            for ((name, change) in changes) {
                // 替身的中止以值比對，改回原值後會被誤採用；正式中止以版本比對，見 AbortGameUseCaseTest。
                if (ending == StrategyEnding.FAILS && name == "content restored") continue
                val label = "$ending / $name"
                val strategy = GatedStrategy(ending)
                val fixtures = Fixtures(extraStrategies = mapOf(GATED_STRATEGY_KEY to strategy))
                fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = GATED_STRATEGY_KEY)
                var followUps = 0
                val failures = mutableListOf<Exception>()
                val manager = AutomatedAdvanceManager.forCoordinator(
                    scope = this,
                    dispatcher = StandardTestDispatcher(testScheduler),
                    coordinator = fixtures.coordinator,
                    followUp = { _, _ ->
                        followUps++
                        false
                    },
                    failureReporter = { _, error -> failures += error },
                )

                manager.request(gameId)
                runCurrent()
                assertTrue(strategy.entered.isCompleted, label)
                val changed = change(assertNotNull(fixtures.gameRepo.peekGame(gameId))).onEach(fixtures.gameRepo::setGame).last()
                strategy.release.complete(Unit)
                runCurrent()

                assertEquals(changed, fixtures.gameRepo.peekGame(gameId), label)
                assertEquals(1, strategy.calls, label)
                assertEquals(0, fixtures.abortCount + followUps, label)
                assertEquals(emptyList(), failures, label)
                assertFalse(manager.isAdvancing(gameId), label)
            }
        }
    }

    /** 推進鏈之外的寫入連續打斷好幾輪、寫入者都不請求推進時，每一輪都只問一次策略、不提交，並釋放登記；下一輪由外部重新請求。 */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `repeated outside writes without requests release every round`() = runTest {
        val fixtures = Fixtures()
        seedSingleAiDiscard(fixtures)
        var followUps = 0
        val failures = mutableListOf<Exception>()
        val manager = AutomatedAdvanceManager.forCoordinator(
            scope = this,
            dispatcher = StandardTestDispatcher(testScheduler),
            coordinator = fixtures.coordinator,
            followUp = { _, _ ->
                followUps++
                false
            },
            failureReporter = { _, error -> failures += error },
        )

        repeat(3) { round ->
            fixtures.correctAfterReads(1)
            manager.request(gameId)
            runCurrent()

            val label = "round $round"
            assertNull(fixtures.gameRepo.afterGetGame, label)
            assertTrue(assertNotNull(fixtures.gameRepo.peekGame(gameId)).tableState.players.first().discardPile.entries.isEmpty(), label)
            assertFalse(manager.isAdvancing(gameId), label)
        }
        assertEquals(0, followUps + fixtures.abortCount)
        assertEquals(emptyList(), failures)

        manager.request(gameId)
        runCurrent()
        assertTrue(assertNotNull(fixtures.gameRepo.peekGame(gameId)).tableState.players.first().discardPile.entries.isNotEmpty())
        assertEquals(1, followUps)
    }

    /** 推進鏈之外的寫入持續打斷時，每次寫入都請求推進：每一輪以新的推進鏈重來，干擾停止後完成推進，只有完成的那一輪做後續檢查。 */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `repeated outside writes with requests finish once the interference stops`() = runTest {
        val fixtures = Fixtures()
        seedSingleAiDiscard(fixtures)
        var followUps = 0
        val failures = mutableListOf<Exception>()
        val manager = AutomatedAdvanceManager.forCoordinator(
            scope = this,
            dispatcher = StandardTestDispatcher(testScheduler),
            coordinator = fixtures.coordinator,
            followUp = { _, _ ->
                followUps++
                false
            },
            failureReporter = { _, error -> failures += error },
        )
        var interferences = 3
        fixtures.gameRepo.afterGetGame = {
            if (interferences > 0) {
                interferences--
                val current = assertNotNull(fixtures.gameRepo.peekGame(gameId))
                fixtures.gameRepo.setGame(current.copy(automaticControlRevision = current.automaticControlRevision + 1))
                manager.request(gameId)
            }
        }

        manager.request(gameId)
        runCurrent()

        assertEquals(0, interferences)
        assertEquals(1, followUps)
        assertTrue(assertNotNull(fixtures.gameRepo.peekGame(gameId)).tableState.players.first().discardPile.entries.isNotEmpty())
        assertEquals(0, fixtures.abortCount)
        assertEquals(emptyList(), failures)
        assertFalse(manager.isAdvancing(gameId))
    }

    /** 只接受其他場次的一輪不推進場地目前的那一場，也不寫入；接受目前那一場時照常推進。 */
    @Test
    fun `a round bound to another match leaves the current match alone`() = runTest {
        val fixtures = Fixtures()
        seedSingleAiDiscard(fixtures)
        val before = assertNotNull(fixtures.gameRepo.peekGame(gameId))

        assertEquals(AutomatedRoundOutcome.Superseded, fixtures.coordinator.advanceRound(gameId, accepted = setOf(Uuid.random())))
        assertEquals(before, fixtures.gameRepo.peekGame(gameId))

        assertIs<AutomatedRoundOutcome.Completed>(fixtures.coordinator.advanceRound(gameId, accepted = setOf(before.matchId)))
        assertTrue(assertNotNull(fixtures.gameRepo.peekGame(gameId)).tableState.players.first().discardPile.entries.isNotEmpty())
    }

    /**
     * 一輪在最後一次呈現查詢轉為忙碌而提早結束、之後沒有其他讀取或寫入核對時，同一刻的外部寫入仍由最後一次核對發現而使這一輪過期；最後一次讀取之後的寫入留給後續檢查
     * 自行讀取，這一輪仍算完成。
     */
    @Test
    fun `only a write before the final check supersedes the round`() = runTest {
        lateinit var counted: Fixtures
        val counting = WriteWhenBusyGate(writeAtCheck = null) { counted }
        counted = Fixtures(busyGate = counting)
        seedSingleAiDiscard(counted)
        assertIs<AutomatedRoundOutcome.Completed>(counted.coordinator.advanceRound(gameId))
        lateinit var busyFixtures: Fixtures
        val gate = WriteWhenBusyGate(writeAtCheck = counting.checks) { busyFixtures }
        busyFixtures = Fixtures(busyGate = gate)
        seedSingleAiDiscard(busyFixtures)

        assertEquals(AutomatedRoundOutcome.Superseded, busyFixtures.coordinator.advanceRound(gameId))
        assertTrue(gate.wrote)
        assertTrue(assertNotNull(busyFixtures.gameRepo.peekGame(gameId)).tableState.players.first().discardPile.entries.isNotEmpty())

        val clean = Fixtures()
        seedSingleAiDiscard(clean)
        val readsBefore = clean.gameRepo.getGameCallCount
        assertIs<AutomatedRoundOutcome.Completed>(clean.coordinator.advanceRound(gameId))
        val fixtures = Fixtures()
        seedSingleAiDiscard(fixtures)
        fixtures.correctAfterReads(clean.gameRepo.getGameCallCount - readsBefore)

        assertIs<AutomatedRoundOutcome.Completed>(fixtures.coordinator.advanceRound(gameId))
    }

    /**
     * 任何一次呈現確認（包括接續待完成流程時取得鎖之後的確認）同時轉為忙碌、並有推進鏈之外的寫入時，這一輪被取代，不中止。
     */
    @Test
    fun `an outside write at any presentation check supersedes the round`() = runTest {
        lateinit var counted: Fixtures
        val counting = WriteWhenBusyGate(writeAtCheck = null) { counted }
        counted = Fixtures(busyGate = counting)
        seedSingleAiDiscard(counted)
        assertIs<AutomatedRoundOutcome.Completed>(counted.coordinator.advanceRound(gameId))
        assertTrue(counting.checks > 1)

        for (writeAt in 1..counting.checks) {
            lateinit var fixtures: Fixtures
            val gate = WriteWhenBusyGate(writeAtCheck = writeAt) { fixtures }
            fixtures = Fixtures(busyGate = gate)
            seedSingleAiDiscard(fixtures)

            assertEquals(AutomatedRoundOutcome.Superseded, fixtures.coordinator.advanceRound(gameId), "write at check $writeAt")
            assertTrue(gate.wrote, "write at check $writeAt")
            assertEquals(0, fixtures.abortCount, "write at check $writeAt")
        }
    }

    /**
     * 規則選擇或 AI 摸打的擷取時規則失敗之前，任何一次讀取之後有推進鏈之外的寫入時，這一輪過期，不以寫入之後讀到的對局中止：
     * 失敗依據只用核對過是鏈尾的讀取。
     */
    @Test
    fun `an outside write before a capture failure never becomes the abort basis`() = runTest {
        val setups: List<Pair<String, (suspend () -> Unit) -> Pair<Fixtures, suspend (Fixtures) -> Unit>>> = listOf(
            "rule decision" to { beforeAbort -> failingRuleCaptureFixtures(beforeAbort) to { fixtures -> fixtures.seedFailingRuleCapture() } },
            "ai turn" to { beforeAbort ->
                Fixtures(ruleModuleDecorator = { delegate -> DiscardableFailingRuleModule(delegate) { true } }, beforeAbort = beforeAbort) to
                    { fixtures -> seedSingleAiDiscard(fixtures) }
            },
        )
        for ((name, setup) in setups) {
            var readsUntilAbort = 0
            lateinit var clean: Fixtures
            val (cleanFixtures, seedClean) = setup { readsUntilAbort = clean.gameRepo.getGameCallCount }
            clean = cleanFixtures
            seedClean(clean)
            val readsBefore = clean.gameRepo.getGameCallCount
            assertEquals(AutomatedRoundOutcome.Superseded, clean.coordinator.advanceRound(gameId), name)
            assertEquals(GameAbortReasonIds.RULE_EXECUTION_FAILED, clean.abortReason, name)
            val reads = readsUntilAbort - readsBefore
            assertTrue(reads > 0, name)

            for (changeAfter in 1..reads) {
                val label = "$name / change after read $changeAfter"
                val (fixtures, seed) = setup {}
                seed(fixtures)
                fixtures.correctAfterReads(changeAfter)

                assertEquals(AutomatedRoundOutcome.Superseded, fixtures.coordinator.advanceRound(gameId), label)
                assertNull(fixtures.abortReason, label)
                assertNotNull(fixtures.gameRepo.peekGame(gameId), label)
            }
        }
    }

    /**
     * 同一局已有策略呼叫正在計算時，這一輪的 AI 沒有決策、不寫入：最後一次核對之前任何一次讀取後有推進鏈之外的寫入時這一輪被取代，
     * 之後的寫入不影響已完成的這一輪。
     */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `an outside write while the ai has no decision supersedes the round`() = runTest {
        suspend fun outcomeWithBlockedStrategy(change: (Fixtures) -> Unit): Pair<AutomatedRoundOutcome, Int> {
            val strategy = GatedStrategy()
            val fixtures = Fixtures(extraStrategies = mapOf(GATED_STRATEGY_KEY to strategy))
            fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = GATED_STRATEGY_KEY)
            val blocking = async { fixtures.coordinator.advanceAutomatedPlayerStep(gameId) }
            runCurrent()
            assertTrue(strategy.entered.isCompleted)
            val readsBefore = fixtures.gameRepo.getGameCallCount
            change(fixtures)
            val outcome = fixtures.coordinator.advanceRound(gameId)
            val reads = fixtures.gameRepo.getGameCallCount - readsBefore
            assertEquals(1, strategy.calls)
            assertEquals(0, fixtures.abortCount)
            strategy.release.complete(Unit)
            blocking.await()
            return outcome to reads
        }

        val (clean, reads) = outcomeWithBlockedStrategy {}
        assertIs<AutomatedRoundOutcome.Completed>(clean)
        for (changeAfter in 1 until reads) {
            assertEquals(AutomatedRoundOutcome.Superseded, outcomeWithBlockedStrategy { it.correctAfterReads(changeAfter) }.first, "change after read $changeAfter")
        }
        assertIs<AutomatedRoundOutcome.Completed>(outcomeWithBlockedStrategy { it.correctAfterReads(reads) }.first)
    }

    /** AI 策略在自己的計算工作中寫入場地時，那筆寫入不屬於推進鏈：決策不提交、不中止，這一輪被取代。 */
    @Test
    fun `a write by the strategy itself is outside the chain`() = runTest {
        val strategy = ChangingGameStrategy(changesGameOnFirstCall = true)
        val fixtures = Fixtures(extraStrategies = mapOf(CHANGING_STRATEGY_KEY to strategy))
        strategy.gameRepo = fixtures.gameRepo
        val seeded = fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = CHANGING_STRATEGY_KEY)

        assertEquals(AutomatedRoundOutcome.Superseded, fixtures.coordinator.advanceRound(gameId))

        val current = assertNotNull(fixtures.gameRepo.peekGame(gameId))
        assertEquals(seeded.automaticControlRevision + 1, current.automaticControlRevision)
        assertTrue(current.tableState.players.first().discardPile.entries.isEmpty())
        assertEquals(1, strategy.gameCommandCalls)
        assertEquals(0, fixtures.abortCount)
    }

    /**
     * 在同場地另一場的推進鏈內呼叫推進入口時，入口回傳停止結果而不丟出例外，外層的鏈記下過期，場地不變。
     */
    @Test
    fun `entries nested in another match's chain stop without writing`() = runTest {
        val fixtures = Fixtures()
        seedSingleAiDiscard(fixtures)
        val seeded = assertNotNull(fixtures.gameRepo.peekGame(gameId))

        withProgressionChain(fixtures.gameRepo.getGameVersioned(gameId), seeded.matchId) { chain ->
            assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId, Uuid.random()))
            fixtures.coordinator.driveAutomatedPlayers(gameId, Uuid.random())
            assertTrue(chain.stale)
            assertEquals(seeded, fixtures.gameRepo.peekGame(gameId))
            assertEquals(fixtures.gameRepo.getGameVersioned(gameId).version, chain.tip.version)
            assertFailsWith<VenueWorkSupersededException> {
                fixtures.gameRepo.updateGame(gameId) { current -> current!!.copy(automaticControlRevision = current.automaticControlRevision + 1) to Unit }
            }
            assertEquals(seeded, fixtures.gameRepo.peekGame(gameId))

            val replaced = seeded.copy(matchId = Uuid.random())
            fixtures.gameRepo.setGame(replaced)
            assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
            assertEquals(AutomatedRoundOutcome.Superseded, fixtures.coordinator.advanceRound(gameId))
            assertEquals(replaced, fixtures.gameRepo.peekGame(gameId))
        }
        assertEquals(0, fixtures.abortCount)
    }

    /** 這一輪自己採用的中止移除了開始時的那一場：推進鏈完好、最後讀取仍是鏈尾，這一輪仍算被取代，不做後續檢查。 */
    @Test
    fun `an abort adopted by the round itself supersedes the round`() = runTest {
        val fixtures = failingRuleCaptureFixtures()
        fixtures.seedFailingRuleCapture()

        assertEquals(AutomatedRoundOutcome.Superseded, fixtures.coordinator.advanceRound(gameId))

        assertEquals(GameAbortReasonIds.RULE_EXECUTION_FAILED, fixtures.abortReason)
        assertNull(fixtures.gameRepo.peekGame(gameId))
    }

    /**
     * 中止沒有被採用時這一輪已知過期：即使中止依據之後只有這一輪自己的寫入、最後讀取仍是鏈尾，這一輪仍算被取代。
     */
    @Test
    fun `a rejected abort supersedes the round even when the tip still matches`() = runTest {
        lateinit var fixtures: Fixtures
        fixtures = failingRuleCaptureFixtures(
            beforeAbort = { fixtures.gameRepo.updateGame(gameId) { current -> current!!.copy(automaticControlRevision = current.automaticControlRevision + 1) to Unit } },
        )
        fixtures.seedFailingRuleCapture()

        assertEquals(AutomatedRoundOutcome.Superseded, fixtures.coordinator.advanceRound(gameId))

        assertEquals(1, fixtures.abortCount)
        assertNull(fixtures.abortReason)
        assertNotNull(fixtures.gameRepo.peekGame(gameId))
    }

    /** AI 這一步的任何一筆權威寫入之前場地的對局被移除（例如回房）時，這一步停止，不重建任何對局，也不回報進展。 */
    @Test
    fun `a game removed during an ai step stops it`() = runTest {
        val clean = Fixtures()
        seedSingleAiDiscard(clean)
        val seeded = clean.gameRepo.peekGame(gameId)!!
        val seedWrites = clean.gameRepo.writeCount
        assertTrue(clean.coordinator.advanceAutomatedPlayerStep(gameId))
        val writes = clean.gameRepo.writeCount - seedWrites
        assertTrue(writes >= 2, "writes: $writes")

        for (writeIndex in 1..writes) {
            val fixtures = Fixtures()
            fixtures.gameRepo.setGame(seeded)
            fixtures.replaceBeforeWrite(writeIndex, replacement = null)

            assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId), "write: $writeIndex")

            assertNull(fixtures.gameRepo.peekGame(gameId), "write: $writeIndex")
            assertEquals(0, fixtures.abortCount, "write: $writeIndex")
        }
    }

    /**
     * AI 自摸提交之後、接續本局收尾之前場地換成另一場時，接續過期，這一步立即停止：不替新的一場收尾，也不再接續待完成流程或查詢呈現。
     */
    @Test
    fun `a follow-up for a replaced match stops the ai step`() = runTest {
        val gate = CountingBusyGate()
        val fixtures = Fixtures(extraStrategies = mapOf(FIXED_STRATEGY_KEY to FixedCommandStrategy(GameCommand.Tsumo)), busyGate = gate)
        val winnerId = Uuid.random()
        val winner = FakeMahjongPlayerFactory.create(
            id = winnerId,
            initialSeat = Wind.EAST,
            hand = Hand(tiles = daisangenTiles.map { FakeIdentifiedTileFactory.create(it) }, lastDrawn = FakeIdentifiedTileFactory.create(Tile.Honor.Red)),
            discardPile = FakeDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        ).copy(score = 25000)
        val others = listOf(Wind.SOUTH, Wind.WEST, Wind.NORTH).map { wind ->
            FakeMahjongPlayerFactory.create(initialSeat = wind, components = riichiDeclarationComponents()).copy(score = 25000)
        }
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(winner) + others,
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table, mapOf(winnerId to FIXED_STRATEGY_KEY))
        var replacement: Game? = null
        var checksAtReplacement = -1
        var concluded = false
        // 自摸寫入掛上收尾之後，下一筆寫入（命令後的開窗檢查）完成、接續讀取對局之前換場。
        fixtures.gameRepo.afterUpdateGame = {
            val current = fixtures.gameRepo.peekGame(gameId)
            if (concluded) {
                fixtures.gameRepo.afterUpdateGame = null
                replacement = current!!.copy(matchId = Uuid.random()).also(fixtures.gameRepo::setGame)
                checksAtReplacement = gate.busyChecks
            }
            if (current?.pendingTransition is PendingGameTransition.ConcludeRound) concluded = true
        }

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertEquals(replacement, fixtures.gameRepo.peekGame(gameId))
        assertEquals(0, fixtures.abortCount)
        assertTrue(fixtures.presentationPublisher.getPublishedWinPresentations(gameId).isEmpty())
        // 只剩命令之後的計時校正查詢一次呈現；不再接續待完成流程。
        assertEquals(checksAtReplacement + 1, gate.busyChecks)
    }

    /**
     * 建立輪到 [playerId] 摸牌、在代打名單內的對局，另一位玩家是真人。
     *
     * @param playerId 代打的玩家。
     * @return 對局。
     */
    private fun forcedDraw(playerId: Uuid): Game = Game(
        tableState = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(
                FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST),
                FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH),
            ),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            tileWall = TileWall(listOf(FakeIdentifiedTileFactory.create(Tile.Honor.East), FakeIdentifiedTileFactory.create(Tile.Honor.South))),
            currentPlayerIndex = 0,
        ),
        flowConfig = GameFlowConfig(),
        forcedAutoPlayPlayerIds = setOf(playerId),
        matchSeed = testMatchSeed(0),
    )

    /**
     * 記下之後每一筆經 [FakeGameRepository.updateGameConcluding] 的寫入完成後的對局。
     *
     * @return 依序記下的對局。
     */
    private fun Fixtures.recordWrites(): List<Game> {
        val writes = mutableListOf<Game>()
        gameRepo.afterUpdateGame = { gameRepo.peekGame(gameId)?.let(writes::add) }
        return writes
    }

    /**
     * 放入只有 [playerId] 一名真人、輪到他摸牌的一局，權威寫入照常指定身分。
     *
     * @param playerId 摸牌的玩家。
     * @param staleSave 是否另外留下一筆已不是目前決策的保存，下一次計時校正會把它移除，用來觀察校正是否執行過。
     */
    private suspend fun Fixtures.seedDrawTurn(playerId: Uuid, staleSave: Boolean = false) {
        gameRepo.setTableState(
            state = FakeRiichiTableStateFactory.create(
                id = gameId,
                players = listOf(FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST)),
                config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
                tileWall = TileWall(listOf(FakeIdentifiedTileFactory.create(Tile.Honor.East), FakeIdentifiedTileFactory.create(Tile.Honor.South))),
                currentPlayerIndex = 0,
            ),
        )
        if (!staleSave) return
        val current = checkNotNull(gameRepo.peekGame(gameId))
        val deciding = current.copy(
            tableState = current.tableState.copy(
                players = current.tableState.players.map { it.copy(hand = it.hand.copy(lastDrawn = FakeIdentifiedTileFactory.create(Tile.Honor.West))) },
                turnPhase = TurnPhase.AwaitingAction,
            ),
        )
        gameRepo.setGame(current.copy(interruptedBaseByPlayerId = deciding.withInterruptedBase(playerId, 3.seconds).interruptedBaseByPlayerId))
    }

    /**
     * 建立輪到 [playerId] 打牌、在代打名單內的對局，另一位玩家是真人。
     *
     * @param playerId 代打的玩家。
     * @return 對局。
     */
    private fun forcedTurn(playerId: Uuid): Game = Game(
        tableState = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(
                FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST, hand = Hand(lastDrawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1)))),
                FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH),
            ),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            currentPlayerIndex = 0,
        ),
        flowConfig = GameFlowConfig(),
        forcedAutoPlayPlayerIds = setOf(playerId),
        matchSeed = testMatchSeed(0),
    )

    /** 恢復流程讀到等待之後、移除之前，同一場的等待已被另一筆寫入移除：恢復過期，這一步停止，不接著問 AI。 */
    @Test
    fun `a stale resume stops the step`() = runTest {
        val strategy = FixedCommandStrategy(GameCommand.Extension(EarlyRejectCommand))
        val fixtures = Fixtures(extraStrategies = mapOf(FIXED_STRATEGY_KEY to strategy))
        fixtures.awaitContinuation(fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = FIXED_STRATEGY_KEY), claimed = false)
        var reads = 0
        fixtures.gameRepo.afterGetGame = {
            if (++reads == READS_BEFORE_RESUME) {
                fixtures.gameRepo.afterGetGame = null
                fixtures.gameRepo.updateGame(gameId) { current -> current!!.copy(pendingTransition = null) to Unit }
            }
        }

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertEquals(READS_BEFORE_RESUME, reads)
        assertEquals(0, strategy.calls)
        assertEquals(0, fixtures.abortCount)
    }

    // ---- AI 決策的條件式提交 ----

    /**
     * 驗證 AI 決策期間權威遊戲被改變時：
     *
     * - 這次決策完全不套用，這一輪推進就此停止。
     * - 改變遊戲的一方再請求推進後，重新判斷並決策才捨牌。
     */
    @Test
    fun `test an ai decision made on a changed game is discarded and decided again`() = runTest {
        val strategy = ChangingGameStrategy(changesGameOnFirstCall = true)
        val fixtures = Fixtures(extraStrategies = mapOf(CHANGING_STRATEGY_KEY to strategy))
        strategy.gameRepo = fixtures.gameRepo
        val aiId = Uuid.random()
        val drawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5))
        val ai = FakeMahjongPlayerFactory.create(
            id = aiId,
            initialSeat = Wind.EAST,
            hand = Hand(lastDrawn = drawn),
            components = riichiDeclarationComponents(),
        )
        val human = FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(ai, human),
            config = RiichiRuleConfig(),
            tileWall = TileWall(listOf(FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 9)))),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table, mapOf(aiId to CHANGING_STRATEGY_KEY))

        fixtures.coordinator.driveAutomatedPlayers(gameId)

        assertEquals(1, strategy.gameCommandCalls, "A stale decision should stop the advance.")
        val staleAi = fixtures.gameRepo.getTableState(gameId)!!.players.first { it.id == aiId }
        assertTrue(staleAi.discardPile.entries.isEmpty(), "The stale decision must not be applied.")

        fixtures.coordinator.driveAutomatedPlayers(gameId)

        assertEquals(2, strategy.gameCommandCalls, "The next advance should decide again on the changed game.")
        val updatedAi = fixtures.gameRepo.getTableState(gameId)!!.players.first { it.id == aiId }
        assertEquals(listOf(drawn.id), updatedAi.discardPile.entries.map { it.tile.id }, "Only the second decision should be applied.")
    }

    /**
     * 驗證 AI 的規則選擇提交期間權威遊戲被改變時：
     *
     * - 這次提交完全不套用，這一輪推進就此停止。
     * - 改變遊戲的一方再請求推進後，重新決定才完成選擇步驟。
     */
    @Test
    fun `test an ai rule decision submission on a changed game is discarded and decided again`() = runTest {
        val strategy = ChangingGameStrategy(changesGameOnFirstCall = true)
        val resolvers = RuleDecisionResolverRegistry().apply { register(ConfirmationResolver) }
        val fixtures = Fixtures(extraStrategies = mapOf(CHANGING_STRATEGY_KEY to strategy), ruleDecisionResolvers = resolvers)
        strategy.gameRepo = fixtures.gameRepo
        val humanId = Uuid.random()
        val aiId = Uuid.random()
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(
                FakeMahjongPlayerFactory.create(id = humanId, initialSeat = Wind.EAST),
                FakeMahjongPlayerFactory.create(id = aiId, initialSeat = Wind.SOUTH),
            ),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setGame(
            game = Game(
                tableState = table,
                aiPlayerStrategyKeys = mapOf(aiId to CHANGING_STRATEGY_KEY),
                flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
                pendingRuleDecision = PendingRuleDecision.open(
                    step = RuleDecisionStep(
                        stepId = "test:confirm",
                        stepIndex = 0,
                        inputSpecsByPlayerId = mapOf(aiId to RuleDecisionInputSpec.Confirmation),
                    ),
                    timing = RuleDecisionTiming.ROUND_START,
                ),
                matchSeed = testMatchSeed(0),
            ),
        )

        fixtures.coordinator.driveAutomatedPlayers(gameId)

        assertEquals(1, strategy.ruleDecisionCalls, "A stale submission should stop the advance.")
        assertNotNull(assertNotNull(fixtures.gameRepo.getGame(gameId)).pendingRuleDecision, "The stale submission must not be applied.")

        fixtures.coordinator.driveAutomatedPlayers(gameId)

        assertEquals(2, strategy.ruleDecisionCalls, "The next advance should decide again on the changed game.")
        assertNull(assertNotNull(fixtures.gameRepo.getGame(gameId)).pendingRuleDecision)
        assertNull(fixtures.abortedGame)
    }

    /** 重啟後尚未開窗的摸牌後規則流程，會在自動推進時重新開啟。 */
    @Test
    fun `test draw follow-up rule decision is recovered before normal automation`() = runTest {
        val resolvers = RuleDecisionResolverRegistry().apply {
            register(TimedConfirmationResolver(setOf(RuleDecisionTiming.DRAW_FOLLOW_UP)))
        }
        val fixtures = Fixtures(ruleDecisionResolvers = resolvers)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(
                FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST),
                FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH),
            ),
            config = RiichiRuleConfig(),
        ).copy(turnPhase = TurnPhase.AwaitingAction)
        fixtures.gameRepo.setGame(
            game = Game(
                tableState = table,
                flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
                matchSeed = testMatchSeed(0),
            ),
        )

        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        val decision = assertNotNull(fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision)
        assertEquals(RuleDecisionTiming.DRAW_FOLLOW_UP, decision.timing)
        assertEquals("test:confirm_draw_follow_up", decision.stepId)
    }

    /**
     * 玩家摸牌之後依命令最後一筆寫入的局面開摸牌後的規則選擇視窗：
     *
     * - 摸牌與開窗之間沒有其他寫入，或其他寫入沒有推進決策修訂時照常開窗。
     * - 其他寫入已推進決策修訂時不開窗，命令的銜接停止；之後的自動推進依當下局面開窗。
     */
    @Test
    fun `the draw follow-up window opens only on the drawn game`() = runTest {
        listOf<((Game) -> Game)?>(null, { it.copy(automaticControlRevision = it.automaticControlRevision + 1) }, { it.copy(decisionRevision = it.decisionRevision + 1) })
            .forEachIndexed { index, change ->
                val resolvers = RuleDecisionResolverRegistry().apply { register(TimedConfirmationResolver(setOf(RuleDecisionTiming.DRAW_FOLLOW_UP))) }
                val fixtures = Fixtures(ruleDecisionResolvers = resolvers)
                val playerId = Uuid.random()
                fixtures.gameRepo.setGame(
                    game = forcedDraw(playerId).copy(forcedAutoPlayPlayerIds = emptySet(), flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds))),
                )
                if (change != null) {
                    fixtures.gameRepo.beforeWrite = {
                        val current = checkNotNull(fixtures.gameRepo.peekGame(gameId))
                        if (current.tableState.players.first { it.id == playerId }.hand.lastDrawn != null) {
                            fixtures.gameRepo.beforeWrite = null
                            fixtures.gameRepo.setGame(change(current))
                        }
                    }
                }
                val stale = index == 2

                val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw)

                assertTrue(result.completed, "case: $index")
                assertEquals(if (stale) CommandFollowUp.Stopped else CommandFollowUp.Completed, result.followUp, "case: $index")
                val window = fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision
                assertEquals(if (stale) null else RuleDecisionTiming.DRAW_FOLLOW_UP, window?.timing, "case: $index")
                if (stale) {
                    assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
                    assertEquals(RuleDecisionTiming.DRAW_FOLLOW_UP, fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision?.timing)
                }
            }
    }

    /**
     * 只有真人、沒有逾時的桌子：摸牌命令在開摸牌後的規則選擇視窗之前被中斷時，平台定期推進的準備步驟為目前的局面開窗。
     *
     * @return 摸過牌、還沒開窗的環境與摸牌的玩家。
     */
    private suspend fun drawnWithoutWindow(): Pair<Fixtures, Uuid> {
        val resolvers = RuleDecisionResolverRegistry().apply { register(TimedConfirmationResolver(setOf(RuleDecisionTiming.DRAW_FOLLOW_UP))) }
        val fixtures = Fixtures(ruleDecisionResolvers = resolvers)
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(forcedDraw(playerId).copy(forcedAutoPlayPlayerIds = emptySet(), flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds))))
        fixtures.interruptOnceAfterWriting { game -> game?.tableState?.players?.first { it.id == playerId }?.hand?.lastDrawn != null }
        assertFailsWith<CancellationException> { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw) }
        val drawn = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertNotNull(drawn.tableState.players.first { it.id == playerId }.hand.lastDrawn)
        assertNull(drawn.pendingRuleDecision)
        assertTrue(drawn.aiPlayerIds.isEmpty())
        return fixtures to playerId
    }

    /**
     * 打牌命令在開下一次摸牌前的規則選擇視窗之前被中斷的環境，輪到下一位玩家摸牌。
     *
     * @return 打過牌、還沒開窗的環境與打牌的玩家。
     */
    private suspend fun discardedWithoutWindow(): Pair<Fixtures, Uuid> {
        val resolvers = RuleDecisionResolverRegistry().apply { register(TimedConfirmationResolver(setOf(RuleDecisionTiming.BEFORE_DRAW))) }
        val fixtures = Fixtures(ruleDecisionResolvers = resolvers)
        val playerId = Uuid.random()
        val turn = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet(), flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)))
        fixtures.gameRepo.setGame(turn)
        val tileId = checkNotNull(turn.tableState.currentPlayer.hand.lastDrawn).id
        fixtures.interruptOnceAfterWriting { game -> game?.tableState?.turnPhase == TurnPhase.AwaitingDraw && game.tableState.currentPlayer.id != playerId }
        assertFailsWith<CancellationException> { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Discard(tileId)) }
        val discarded = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(TurnPhase.AwaitingDraw, discarded.tableState.turnPhase)
        assertNull(discarded.pendingRuleDecision)
        return fixtures to playerId
    }

    /** 上一個動作已套用、還沒開窗的環境，依接下來要開窗的時間點索引。 */
    private val interruptedBeforeWindow: Map<RuleDecisionTiming, suspend () -> Pair<Fixtures, Uuid>> = mapOf(
        RuleDecisionTiming.DRAW_FOLLOW_UP to ::drawnWithoutWindow,
        RuleDecisionTiming.BEFORE_DRAW to ::discardedWithoutWindow,
    )

    /** 打牌後輪到下一位玩家摸牌時，開摸牌前的規則選擇視窗；選完之前不能摸牌。 */
    @Test
    fun `a discard opens the window before the next draw`() = runTest {
        val resolvers = RuleDecisionResolverRegistry().apply { register(TimedConfirmationResolver(setOf(RuleDecisionTiming.BEFORE_DRAW))) }
        val fixtures = Fixtures(ruleDecisionResolvers = resolvers)
        val playerId = Uuid.random()
        val turn = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet(), flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)))
        fixtures.gameRepo.setGame(turn)

        assertTrue(fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Discard(checkNotNull(turn.tableState.currentPlayer.hand.lastDrawn).id)).completed)

        val asked = checkNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(RuleDecisionTiming.BEFORE_DRAW, asked.pendingRuleDecision?.timing)
        assertEquals(TurnPhase.AwaitingDraw, asked.tableState.turnPhase)
        assertFalse(fixtures.coordinator.dispatch(gameId, asked.tableState.currentPlayer.id, GameCommand.Draw).completed)
        assertEquals(asked.tableState, fixtures.gameRepo.getGame(gameId)?.tableState)
    }

    /** 命令在開窗之前被中斷：平台定期推進的準備步驟依目前的局面開摸牌後或摸牌前的規則選擇視窗。 */
    @Test
    fun `a heartbeat opens the window a cancelled command left unopened`() = runTest {
        interruptedBeforeWindow.forEach { (timing, interrupted) ->
            val (fixtures, _) = interrupted()

            fixtures.coordinator.driveAutomatedPlayers(gameId)

            assertEquals(timing, fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision?.timing)
        }
    }

    /**
     * 平台定期推進的準備步驟讀到局面之後、開窗的寫入之前，有新的命令寫入、換成新的一場或重新載入：這次不開窗、不寫入新的一場。
     * 局面仍可開窗時，下一次推進照常開窗。
     */
    @Test
    fun `a heartbeat does not open a window after a later write, match change or reload`() = runTest {
        for ((timing, interrupted) in interruptedBeforeWindow) {
            for (interposed in listOf("command", "match", "reload")) {
                val case = "$timing, interposed: $interposed"
                val (fixtures, playerId) = interrupted()
                var interposedGame: Game? = null
                var writes = 0
                fixtures.gameRepo.beforeWrite = {
                    // 第一筆是決策計時的校正，第二筆才是開窗的寫入。
                    if (++writes == 2) {
                        val current = checkNotNull(fixtures.gameRepo.peekGame(gameId))
                        when (interposed) {
                            "command" -> fixtures.gameRepo.setGame(current.copy(decisionRevision = current.decisionRevision + 1))
                            "match" -> fixtures.gameRepo.replaceWithNewMatch(aiPlayerId = playerId)
                            else -> fixtures.gameRepo.reload()
                        }
                        interposedGame = fixtures.gameRepo.peekGame(gameId)
                    }
                }

                fixtures.coordinator.advanceAutomatedPlayerStep(gameId)

                assertTrue(writes >= 2, case)
                assertEquals(assertNotNull(interposedGame), fixtures.gameRepo.getGame(gameId), case)
                if (interposed != "match") {
                    fixtures.gameRepo.beforeWrite = null
                    fixtures.coordinator.advanceAutomatedPlayerStep(gameId)
                    assertEquals(timing, fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision?.timing, case)
                }
            }
        }
    }

    /** 還沒開窗，但有排定的局末流程：平台定期推進的準備步驟接續那個流程，不開規則選擇視窗。 */
    @Test
    fun `a heartbeat resumes pending round-end work instead of opening a window`() = runTest {
        interruptedBeforeWindow.forEach { (timing, interrupted) ->
            val (fixtures, _) = interrupted()
            val waiting = checkNotNull(fixtures.gameRepo.getGame(gameId))
            fixtures.gameRepo.setGame(waiting.copy(pendingTransition = PendingGameTransition.SettleExhaustiveDraw))

            fixtures.coordinator.advanceAutomatedPlayerStep(gameId)

            val advanced = checkNotNull(fixtures.gameRepo.getGame(gameId))
            assertNotEquals<PendingGameTransition?>(PendingGameTransition.SettleExhaustiveDraw, advanced.pendingTransition, "$timing")
            assertNotEquals(timing, advanced.pendingRuleDecision?.timing)
            fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
        }
    }

    /** 持有場地寫入的協程不能取得待完成流程的恢復鎖，立即失敗而不是等待。 */
    @Test
    fun `the recovery lock is refused while a venue write is held`() = runTest {
        val fixtures = Fixtures()
        fixtures.gameRepo.setGame(forcedTurn(Uuid.random()).copy(pendingTransition = PendingGameTransition.AdvanceRound))

        AuthoritativeStateStore().venueWrites.write(gameId) {
            assertFailsWith<IllegalStateException> { fixtures.coordinator.resumePendingGameTransition(gameId) }
        }
    }

    /** 自摸寫入已採用、暫存胡牌呈現之前被取消：沒有暫存，本局收尾由恢復接續，不發布胡牌呈現。 */
    @Test
    fun `a win cancelled before its presentation is staged is concluded by recovery without the presentation`() = runTest {
        val fixtures = Fixtures()
        val winnerId = Uuid.random()
        val table = daisangenTsumoTable(winnerId)
        fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
        var stagedWhenCancelled: Boolean? = null
        fixtures.gameRepo.afterUpdateGame = {
            if (fixtures.gameRepo.peekGame(gameId)?.pendingTransition is PendingGameTransition.ConcludeRound) {
                fixtures.gameRepo.afterUpdateGame = null
                stagedWhenCancelled = fixtures.winPresentationHandoff.hasStaged(gameId)
                throw CancellationException("cancelled before staging")
            }
        }

        assertFailsWith<CancellationException> { fixtures.coordinator.dispatch(gameId, winnerId, GameCommand.Tsumo) }

        assertIs<PendingGameTransition.ConcludeRound>(fixtures.gameRepo.getGame(gameId)?.pendingTransition)
        assertEquals(false, stagedWhenCancelled)
        assertFalse(fixtures.winPresentationHandoff.hasStaged(gameId))
        repeat(3) { fixtures.coordinator.resumePendingGameTransition(gameId) }
        assertEquals(table.roundSerial + 1, fixtures.gameRepo.getGame(gameId)?.tableState?.roundSerial)
        assertTrue(fixtures.resultIdentities("publishWinPresentation").isEmpty())
        fixtures.assertSingleSettlement(RoundSettlementKind.WIN)
    }

    /** 命令有兩筆寫入時，摸牌後的規則選擇視窗依最後一筆寫入之後的局面開啟。 */
    @Test
    fun `the draw follow-up window follows the command's last write`() = runTest {
        val resolvers = RuleDecisionResolverRegistry().apply { register(TimedConfirmationResolver(setOf(RuleDecisionTiming.DRAW_FOLLOW_UP))) }
        val fixtures = Fixtures(
            ruleDecisionResolvers = resolvers,
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = scriptedHandler { context, gameId, playerId ->
                        context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction), NEXT_COMBO)
                        context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction), NEXT_COMBO)
                    },
                )
            },
        )
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet(), flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds))))

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand))

        assertTrue(result.completed && result.followUp == CommandFollowUp.Completed, "result: $result")
        assertEquals(RuleDecisionTiming.DRAW_FOLLOW_UP, fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision?.timing)
    }

    /** 命令成功、最後一筆寫入移除了對局時，沒有可開摸牌後規則選擇視窗的局面：命令照常成功、已生效，銜接停止。 */
    @Test
    fun `a command whose last write removes the game stops its follow-up`() = runTest {
        lateinit var repository: FakeGameRepository
        val resolvers = RuleDecisionResolverRegistry().apply { register(TimedConfirmationResolver(setOf(RuleDecisionTiming.DRAW_FOLLOW_UP))) }
        val fixtures = Fixtures(
            ruleDecisionResolvers = resolvers,
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = scriptedHandler { context, gameId, playerId ->
                        assertEquals(Outcome.Success(Unit), context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction), NEXT_COMBO))
                        assertNotNull(repository.peekGame(gameId))
                        repository.removeTableState(gameId)
                        Outcome.Success(Unit)
                    },
                )
            },
        )
        repository = fixtures.gameRepo
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet(), flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds))))

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand))

        assertEquals(GameCommandResult(Outcome.Success(Unit), applied = true, followUp = CommandFollowUp.Stopped), result)
        assertNull(fixtures.gameRepo.peekGame(gameId))
    }

    /**
     * 命令結束本局、開摸牌後規則選擇視窗之前決策修訂已被推進時，不開窗，但這次命令登記的本局收尾仍依自己的實例接續並排定換局。
     * 命令照常成功、已生效，銜接停止。
     */
    @Test
    fun `a stale draw follow-up basis still follows the command's round conclusion`() = runTest {
        val resolvers = RuleDecisionResolverRegistry().apply { register(TimedConfirmationResolver(setOf(RuleDecisionTiming.DRAW_FOLLOW_UP))) }
        val fixtures = Fixtures(
            ruleDecisionResolvers = resolvers,
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = scriptedHandler { context, gameId, playerId ->
                        context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction)) { game ->
                            Outcome.Success(game.tableState.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi))))
                        }
                    },
                )
            },
        )
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)), matchSeed = testMatchSeed(0)))
        fixtures.gameRepo.beforeWrite = {
            val current = checkNotNull(fixtures.gameRepo.peekGame(gameId))
            if (current.pendingTransition is PendingGameTransition.ConcludeRound) {
                fixtures.gameRepo.beforeWrite = null
                fixtures.gameRepo.setGame(current.copy(decisionRevision = current.decisionRevision + 1))
            }
        }

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand))

        assertEquals(GameCommandResult(Outcome.Success(Unit), applied = true, followUp = CommandFollowUp.Stopped), result)
        val after = assertNotNull(fixtures.gameRepo.peekGame(gameId))
        assertEquals(PendingGameTransition.AdvanceRound, after.pendingTransition)
        assertNull(after.pendingRuleDecision)
    }

    /** 驗證 AI 先完成規則選擇、真人尚未提交時，協調器會等待而不會誤送摸牌並中止對局。 */
    @Test
    fun `test an ai rule decision waits for a human submission`() = runTest {
        val resolvers = RuleDecisionResolverRegistry().apply { register(ConfirmationResolver) }
        val aiId = Uuid.random()
        val humanId = Uuid.random()
        val fixtures = Fixtures(
            extraStrategies = mapOf(FIXED_RULE_DECISION_STRATEGY_KEY to FixedRuleDecisionStrategy),
            ruleDecisionResolvers = resolvers,
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(
                FakeMahjongPlayerFactory.create(id = humanId, initialSeat = Wind.EAST),
                FakeMahjongPlayerFactory.create(id = aiId, initialSeat = Wind.SOUTH),
            ),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 1,
        )
        fixtures.gameRepo.setGame(
            game = Game(
                tableState = table,
                aiPlayerStrategyKeys = mapOf(aiId to FIXED_RULE_DECISION_STRATEGY_KEY),
                flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
                pendingRuleDecision = PendingRuleDecision.open(
                    step = RuleDecisionStep(
                        stepId = "test:confirm",
                        stepIndex = 0,
                        inputSpecsByPlayerId = mapOf(
                            humanId to RuleDecisionInputSpec.Confirmation,
                            aiId to RuleDecisionInputSpec.Confirmation,
                        ),
                    ),
                    timing = RuleDecisionTiming.ROUND_START,
                ),
                matchSeed = testMatchSeed(0),
            ),
        )

        fixtures.coordinator.driveAutomatedPlayers(gameId)

        assertNull(fixtures.abortedGame)
        val waitingGame = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertTrue(waitingGame.pendingRuleDecision?.completedPlayerIds?.contains(aiId) == true)
        assertNull(waitingGame.tableState.players.first { it.id == aiId }.hand.lastDrawn)
        val humanResult = fixtures.coordinator.dispatch(
            gameId = gameId,
            playerId = humanId,
            command = GameCommand.SubmitRuleDecision(assertNotNull(waitingGame.pendingRuleDecision).id, RuleDecisionSubmission.Confirmed),
        ).outcome
        assertTrue(humanResult is Outcome.Success)
        fixtures.coordinator.driveAutomatedPlayers(gameId)

        assertNull(fixtures.abortedGame)
        assertNull(fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision)
        assertTrue(
            actual = fixtures.gameRepo.getTableState(gameId)!!.players.first { it.id == aiId }.discardPile.entries.isNotEmpty(),
        )
    }

    /** 驗證 AI 擴充命令寫入同一局兩次時，中止對局並保留第一次寫入，但不偽造成功結果。 */
    @Test
    fun `test an ai command writing the game twice stops the advance`() = runTest {
        val strategy = FixedCommandStrategy(GameCommand.Extension(DoubleWriteCommand))
        val fixtures = Fixtures(
            extraStrategies = mapOf(FIXED_STRATEGY_KEY to strategy),
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = ExtensionGameCommandHandlerDefinition(DoubleWriteCommand::class) { context ->
                        object : ExtensionGameCommandHandler<DoubleWriteCommand> {
                            override suspend fun execute(
                                gameId: Uuid,
                                playerId: Uuid,
                                command: DoubleWriteCommand,
                            ): Outcome<Unit, GameError> {
                                val action = GameAction.Extension(DoubleWriteAction)
                                val nextSerial: (ExtensionActionState) -> Outcome<TableState, GameError> = { Outcome.Success(it.tableState.copy(roundSerial = it.tableState.roundSerial + 1)) }
                                context.applyAction(gameId, playerId, action, nextSerial)
                                runCatching { context.applyAction(gameId, playerId, action, nextSerial) }
                                return Outcome.Success(Unit)
                            }
                        }
                    },
                )
            },
        )
        val aiId = Uuid.random()
        val ai = FakeMahjongPlayerFactory.create(
            id = aiId,
            initialSeat = Wind.EAST,
            hand = Hand(lastDrawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5))),
            components = riichiDeclarationComponents(),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(ai, FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table, mapOf(aiId to FIXED_STRATEGY_KEY))

        fixtures.coordinator.driveAutomatedPlayers(gameId)

        assertEquals(1, strategy.calls, "A contract violation must not be decided again.")
        assertEquals(GameAbortReasonIds.AUTOMATIC_DECISION_FAILED, fixtures.abortReason)
        val abortedGame = assertNotNull(fixtures.abortedGame)
        assertEquals(table.roundSerial + 1, abortedGame.tableState.roundSerial, "Only the first write stays committed.")
        assertNull(fixtures.gameRepo.getGame(gameId))
        val diagnostic = assertNotNull(fixtures.abortDiagnostic)
        assertTrue("Caused by: " in diagnostic && "ExpectedGameWrittenTwiceException" in diagnostic, diagnostic)
    }

    /**
     * 驗證 AI 的規則選擇策略沒有在等待上限內給出結果時，改用解析器的可重現提交並完成選擇步驟。
     */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `test an ai rule decision past the timeout submits the fallback`() = runTest {
        val resolvers = RuleDecisionResolverRegistry().apply { register(ConfirmationResolver) }
        val fixtures = Fixtures(extraStrategies = mapOf(HANGING_STRATEGY_KEY to HangingStrategy), ruleDecisionResolvers = resolvers)
        val humanId = Uuid.random()
        val aiId = Uuid.random()
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(
                FakeMahjongPlayerFactory.create(id = humanId, initialSeat = Wind.EAST),
                FakeMahjongPlayerFactory.create(id = aiId, initialSeat = Wind.SOUTH),
            ),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setGame(
            game = Game(
                tableState = table,
                aiPlayerStrategyKeys = mapOf(aiId to HANGING_STRATEGY_KEY),
                flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
                pendingRuleDecision = PendingRuleDecision.open(
                    step = RuleDecisionStep(
                        stepId = "test:confirm",
                        stepIndex = 0,
                        inputSpecsByPlayerId = mapOf(aiId to RuleDecisionInputSpec.Confirmation),
                    ),
                    timing = RuleDecisionTiming.ROUND_START,
                ),
                matchSeed = testMatchSeed(0),
            ),
        )

        fixtures.coordinator.driveAutomatedPlayers(gameId)

        assertNull(assertNotNull(fixtures.gameRepo.getGame(gameId)).pendingRuleDecision)
        assertNull(fixtures.abortedGame)
        assertEquals(AiDecisionExecutor.DEFAULT_TIMEOUT.inWholeMilliseconds, testScheduler.currentTime)
    }

    // ---- 自動推進分段：過期、失敗與等待 ----

    /**
     * 驗證 AI 等待策略期間權威遊戲被改變時，不論策略成功、失敗或逾時，這一步都沒有進展：
     *
     * - 不套用命令或後備命令，不校正計時，也不接續別人排定的換局。
     * - 不中止場次。
     */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a stale ai turn stops the step without follow-up`() = runTest {
        for (ending in StrategyEnding.entries) {
            for (change in ExternalChange.entries) {
                val strategy = GatedStrategy(ending)
                val fixtures = Fixtures(extraStrategies = mapOf(GATED_STRATEGY_KEY to strategy))
                fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = GATED_STRATEGY_KEY)

                val step = async { fixtures.coordinator.advanceAutomatedPlayerStep(gameId) }
                runCurrent()
                val changed = fixtures.changeGame(change)
                strategy.release.complete(Unit)

                val label = "$ending / $change"
                assertFalse(step.await(), label)
                assertEquals(changed, fixtures.gameRepo.getGame(gameId), label)
                assertEquals(0, fixtures.abortCount, label)
                assertEquals(1, strategy.calls, label)
            }
        }
    }

    /** 驗證 AI 規則選擇等待策略期間權威遊戲被改變時，不論策略成功、失敗或逾時，都不提交也不中止。 */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a stale ai rule decision stops the step without follow-up`() = runTest {
        for (ending in StrategyEnding.entries) {
            for (change in ExternalChange.entries) {
                val strategy = GatedStrategy(ending)
                val fixtures = Fixtures(extraStrategies = mapOf(GATED_STRATEGY_KEY to strategy), ruleDecisionResolvers = confirmationResolvers())
                val aiId = Uuid.random()
                fixtures.seedRuleDecision(players = listOf(Uuid.random(), aiId), participants = listOf(aiId), strategyKeys = mapOf(aiId to GATED_STRATEGY_KEY))

                val step = async { fixtures.coordinator.advanceAutomatedPlayerStep(gameId) }
                runCurrent()
                val changed = fixtures.changeGame(change)
                strategy.release.complete(Unit)

                val label = "$ending / $change"
                assertFalse(step.await(), label)
                assertEquals(changed, fixtures.gameRepo.getGame(gameId), label)
                assertEquals(0, fixtures.abortCount, label)
            }
        }
    }

    /** 驗證規則 AI 的計算失敗、權威遊戲仍是擷取時的遊戲時，以擷取時的遊戲中止一次，這一步停止。 */
    @Test
    fun `a compute failure on the captured game aborts it once`() = runTest {
        val fixtures = Fixtures(
            extraStrategies = mapOf(FIXED_RULE_DECISION_STRATEGY_KEY to FixedRuleDecisionStrategy),
            ruleDecisionResolvers = singleResolverRegistry(RejectingResolver),
        )
        val aiId = Uuid.random()
        val seeded = fixtures.seedRuleDecision(players = listOf(Uuid.random(), aiId), participants = listOf(aiId), strategyKeys = mapOf(aiId to FIXED_RULE_DECISION_STRATEGY_KEY))

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertEquals(1, fixtures.abortCount)
        assertEquals(seeded.matchId, fixtures.abortedGame?.matchId)
        assertEquals(GameAbortReasonIds.AUTOMATIC_DECISION_FAILED, fixtures.abortReason)
        assertNull(fixtures.gameRepo.getGame(gameId))
    }

    /** 驗證規則 AI 計算期間權威遊戲被改變後計算失敗時，條件中止不成立，這一步沒有進展，也不再按場次中止。 */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a compute failure on a changed game does not abort it`() = runTest {
        val strategy = GatedStrategy()
        val fixtures = Fixtures(extraStrategies = mapOf(GATED_STRATEGY_KEY to strategy), ruleDecisionResolvers = singleResolverRegistry(RejectingResolver))
        val aiId = Uuid.random()
        fixtures.seedRuleDecision(players = listOf(Uuid.random(), aiId), participants = listOf(aiId), strategyKeys = mapOf(aiId to GATED_STRATEGY_KEY))

        val step = async { fixtures.coordinator.advanceAutomatedPlayerStep(gameId) }
        runCurrent()
        val changed = fixtures.changeGame(ExternalChange.OTHER_WRITE)
        strategy.release.complete(Unit)

        assertFalse(step.await())
        assertEquals(1, fixtures.abortCount, "The conditional abort should be attempted once.")
        assertNull(fixtures.abortedGame)
        assertEquals(changed, fixtures.gameRepo.getGame(gameId))
    }

    /** 驗證規則 AI 的擷取失敗時，以擷取時的遊戲中止一次，這一步停止。 */
    @Test
    fun `a capture failure aborts the captured game once`() = runTest {
        val fixtures = Fixtures(
            extraStrategies = mapOf(FIXED_RULE_DECISION_STRATEGY_KEY to FixedRuleDecisionStrategy),
            ruleDecisionResolvers = singleResolverRegistry(ThrowingFallbackResolver(IllegalStateException("fallback failed"))),
        )
        val aiId = Uuid.random()
        val seeded = fixtures.seedRuleDecision(players = listOf(Uuid.random(), aiId), participants = listOf(aiId), strategyKeys = mapOf(aiId to FIXED_RULE_DECISION_STRATEGY_KEY))

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertEquals(1, fixtures.abortCount)
        assertEquals(seeded.matchId, fixtures.abortedGame?.matchId)
        assertEquals(GameAbortReasonIds.RULE_EXECUTION_FAILED, fixtures.abortReason)
    }

    /** 驗證擷取失敗的條件中止在收尾時丟出錯誤，錯誤直接外傳，不再按場次中止一次。 */
    @Test
    fun `a failing abort after a capture failure is not aborted again`() = runTest {
        val fixtures = Fixtures(
            extraStrategies = mapOf(FIXED_RULE_DECISION_STRATEGY_KEY to FixedRuleDecisionStrategy),
            ruleDecisionResolvers = singleResolverRegistry(ThrowingFallbackResolver(IllegalStateException("fallback failed"))),
            abortFailure = IllegalStateException(ABORT_CLEANUP_MESSAGE),
        )
        val aiId = Uuid.random()
        fixtures.seedRuleDecision(players = listOf(Uuid.random(), aiId), participants = listOf(aiId), strategyKeys = mapOf(aiId to FIXED_RULE_DECISION_STRATEGY_KEY))

        val failure = assertFailsWith<IllegalStateException> { fixtures.coordinator.advanceAutomatedPlayerStep(gameId) }

        assertEquals(ABORT_CLEANUP_MESSAGE, failure.message)
        assertEquals(1, fixtures.abortCount)
    }

    /** 驗證計算失敗的條件中止在收尾時丟出錯誤，錯誤直接外傳，不再按場次中止一次。 */
    @Test
    fun `a failing abort after a compute failure is not aborted again`() = runTest {
        val fixtures = Fixtures(
            extraStrategies = mapOf(FIXED_RULE_DECISION_STRATEGY_KEY to FixedRuleDecisionStrategy),
            ruleDecisionResolvers = singleResolverRegistry(RejectingResolver),
            abortFailure = IllegalStateException(ABORT_CLEANUP_MESSAGE),
        )
        val aiId = Uuid.random()
        fixtures.seedRuleDecision(players = listOf(Uuid.random(), aiId), participants = listOf(aiId), strategyKeys = mapOf(aiId to FIXED_RULE_DECISION_STRATEGY_KEY))

        val failure = assertFailsWith<IllegalStateException> { fixtures.coordinator.advanceAutomatedPlayerStep(gameId) }

        assertEquals(ABORT_CLEANUP_MESSAGE, failure.message)
        assertEquals(1, fixtures.abortCount)
    }

    /**
     * 驗證 AI 等待策略時：
     *
     * - 同桌真人仍可提交，另一桌的 AI 仍可推進。
     * - 等待中的結果因同桌真人的提交而過期，不套用；下一次推進重新詢問後才完成。
     */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a waiting strategy does not block a human on the same table or another table`() = runTest {
        val strategy = GatedStrategy()
        val fixtures = Fixtures(
            extraStrategies = mapOf(GATED_STRATEGY_KEY to strategy, FIXED_RULE_DECISION_STRATEGY_KEY to FixedRuleDecisionStrategy),
            ruleDecisionResolvers = confirmationResolvers(),
        )
        val humanId = Uuid.random()
        val aiId = Uuid.random()
        val window = fixtures.seedRuleDecision(players = listOf(humanId, aiId), participants = listOf(humanId, aiId), strategyKeys = mapOf(aiId to GATED_STRATEGY_KEY))
            .pendingRuleDecision!!
        val otherGameId = Uuid.random()
        val otherAiId = Uuid.random()
        fixtures.seedRuleDecision(
            players = listOf(Uuid.random(), otherAiId),
            participants = listOf(otherAiId),
            strategyKeys = mapOf(otherAiId to FIXED_RULE_DECISION_STRATEGY_KEY),
            id = otherGameId,
        )

        val step = async { fixtures.coordinator.advanceAutomatedPlayerStep(gameId) }
        runCurrent()
        assertTrue(strategy.entered.isCompleted)
        val human = fixtures.coordinator.dispatch(gameId, humanId, GameCommand.SubmitRuleDecision(window.id, RuleDecisionSubmission.Confirmed)).outcome
        val otherTable = fixtures.coordinator.advanceAutomatedPlayerStep(otherGameId)
        strategy.release.complete(Unit)

        assertEquals(Outcome.Success(Unit), human)
        assertTrue(otherTable)
        assertNull(fixtures.gameRepo.getGame(otherGameId)?.pendingRuleDecision)
        assertFalse(step.await())
        assertEquals(setOf(humanId), fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision?.completedPlayerIds)
        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        assertNull(fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision)
        assertEquals(2, strategy.calls)
    }

    /**
     * 驗證 AI 決策提交時，權威遊戲在提交前比對與條件交易之間被改變，這一步沒有進展，也不嘗試後備命令。
     *
     * 兩個插入點分別在提交入口的比對之後，以及分派前的比對之後。
     */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a write between the submit checks stops the ai turn without fallback`() = runTest {
        for (readsBeforeChange in 1..2) {
            val strategy = GatedStrategy()
            val fixtures = Fixtures(extraStrategies = mapOf(GATED_STRATEGY_KEY to strategy))
            fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = GATED_STRATEGY_KEY)

            val step = async { fixtures.coordinator.advanceAutomatedPlayerStep(gameId) }
            runCurrent()
            val changed = ExternalChange.OTHER_WRITE.apply(assertNotNull(fixtures.gameRepo.getGame(gameId)))
            fixtures.changeAfterReads(readsBeforeChange, changed)
            strategy.release.complete(Unit)

            assertFalse(step.await(), "reads before change: $readsBeforeChange")
            assertEquals(changed, fixtures.gameRepo.getGame(gameId), "reads before change: $readsBeforeChange")
            assertEquals(0, fixtures.abortCount, "reads before change: $readsBeforeChange")
        }
    }

    /**
     * 驗證對局掛著待完成流程時，即使正在播放續打的和牌呈現，自動推進也不替 AI 摸打：不詢問策略、不改變對局、不中止。
     */
    @Test
    fun `an automated step does not play while a transition is pending`() = runTest {
        val strategy = GatedStrategy()
        val fixtures = Fixtures(extraStrategies = mapOf(GATED_STRATEGY_KEY to strategy), busyGate = CountingBusyGate(presentingContinuingWin = true))
        val seeded = fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = GATED_STRATEGY_KEY)
        val pending = seeded.copy(pendingTransition = PendingGameTransition.AdvanceRound)
        fixtures.gameRepo.setGame(pending)
        strategy.release.complete(Unit)

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        assertEquals(0, strategy.calls)
        assertEquals(pending, fixtures.gameRepo.getGame(gameId))
        assertEquals(0, fixtures.abortCount)
    }

    /** 驗證自動推進通過入口後才掛上續打等待時，收斂在交易內看到等待而不推進規則選擇；等待移除後照常收斂。 */
    @Test
    fun `convergence rechecks the continuation wait inside its write`() = runTest {
        val fixtures = Fixtures(ruleDecisionResolvers = RuleDecisionResolverRegistry().apply { register(ConfirmationResolver) })
        val window = PendingRuleDecision.open(
            step = RuleDecisionStep(stepId = "test:automatic", stepIndex = 0, inputSpecsByPlayerId = emptyMap()),
            timing = RuleDecisionTiming.WIN_CONTINUES,
        )
        fixtures.gameRepo.setGame(
            game = Game(tableState = exhaustedWallTable(Uuid.random()), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), pendingRuleDecision = window),
        )
        var waiting: Game? = null
        fixtures.gameRepo.afterUpdateGame = { if (waiting == null) waiting = fixtures.awaitContinuation(checkNotNull(fixtures.gameRepo.peekGame(gameId))) }

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        val waited = checkNotNull(waiting)
        assertEquals(waited, fixtures.gameRepo.getGame(gameId))

        fixtures.gameRepo.afterUpdateGame = null
        fixtures.roundConclusionClaims.remove(RoundConclusionCredential.of(waited, 0L))
        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        assertEquals(window, fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision)
        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        assertNull(fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision)
    }

    /**
     * 驗證 AI 摸打提交前的任一次呈現檢查之後才掛上續打等待時，這一步都不提交：擷取與提交都以讀到的對局為基準，讀到等待就不代為摸打。
     */
    @Test
    fun `an ai turn stops when a continuation wait starts at any presentation check`() = runTest {
        val checksBeforeCommit = run {
            val outside = mutableListOf<Int>()
            lateinit var fixtures: Fixtures
            val gate = CountingBusyGate(onCheck = { check -> if (!fixtures.gameRepo.isWriting) outside += check })
            fixtures = Fixtures(extraStrategies = mapOf(GATED_STRATEGY_KEY to GatedStrategy().also { it.release.complete(Unit) }), busyGate = gate)
            val seeded = fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = GATED_STRATEGY_KEY)
            var atWriteStart = 0
            var atCommit: Int? = null
            fixtures.gameRepo.beforeWrite = { atWriteStart = gate.busyChecks }
            fixtures.gameRepo.afterUpdateGame = { if (atCommit == null && fixtures.gameRepo.getGame(gameId) != seeded) atCommit = atWriteStart }
            assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
            // 只取提交那筆寫入開始之前、寫入之外的查詢；交易內的查詢不能插入其他寫入。
            outside.filter { it <= checkNotNull(atCommit) }
        }
        assertTrue(checksBeforeCommit.isNotEmpty())
        for (startAt in checksBeforeCommit) {
            lateinit var fixtures: Fixtures
            var waiting: Game? = null
            val gate = CountingBusyGate(
                onCheck = { check -> if (check == startAt) waiting = fixtures.awaitContinuation(checkNotNull(fixtures.gameRepo.peekGame(gameId))) },
            )
            fixtures = Fixtures(extraStrategies = mapOf(GATED_STRATEGY_KEY to GatedStrategy().also { it.release.complete(Unit) }), busyGate = gate)
            fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = GATED_STRATEGY_KEY)

            assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId), "wait at check $startAt")
            assertEquals(checkNotNull(waiting), fixtures.gameRepo.getGame(gameId), "wait at check $startAt")
            assertEquals(0, fixtures.abortCount, "wait at check $startAt")
        }
    }

    /** 驗證提交它的工作仍在接續時，自動推進不替 AI 摸打；沒有工作接續的等待先被移除，之後照常推進。 */
    @Test
    fun `an automated step waits for a claimed continuation and ends an unclaimed one first`() = runTest {
        val strategy = GatedStrategy()
        val fixtures = Fixtures(extraStrategies = mapOf(GATED_STRATEGY_KEY to strategy))
        val waiting = fixtures.awaitContinuation(fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = GATED_STRATEGY_KEY))
        strategy.release.complete(Unit)

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        assertEquals(0, strategy.calls)
        assertEquals(waiting, fixtures.gameRepo.getGame(gameId))

        fixtures.roundConclusionClaims.remove(RoundConclusionCredential.of(waiting, 0L))
        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        assertEquals(0, strategy.calls)
        val ended = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertNull(ended.pendingTransition)
        assertEquals(waiting.tableState, ended.tableState)

        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        assertEquals(1, strategy.calls)
    }

    /** 驗證提交它的工作仍在接續時，自動推進不詢問 AI 續打的規則選擇；等待移除後照常詢問並提交。 */
    @Test
    fun `a rule ai is not asked while a continuation wait is claimed`() = runTest {
        val strategy = GatedStrategy()
        val fixtures = Fixtures(extraStrategies = mapOf(GATED_STRATEGY_KEY to strategy), ruleDecisionResolvers = confirmationResolvers())
        val aiId = Uuid.random()
        val seeded = fixtures.seedRuleDecision(players = listOf(aiId, Uuid.random()), participants = listOf(aiId), strategyKeys = mapOf(aiId to GATED_STRATEGY_KEY))
        val window = checkNotNull(seeded.pendingRuleDecision).copy(timing = RuleDecisionTiming.WIN_CONTINUES)
        val waiting = fixtures.awaitContinuation(seeded.copy(pendingRuleDecision = window))
        strategy.release.complete(Unit)

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        assertEquals(0, strategy.calls)
        assertEquals(waiting, fixtures.gameRepo.getGame(gameId))

        fixtures.roundConclusionClaims.remove(RoundConclusionCredential.of(waiting, 0L))
        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        assertEquals(1, strategy.calls)
        assertNotEquals(window, fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision)
    }

    /**
     * 驗證沒有工作接續的續打等待：等待期間玩家無法提交規則選擇；恢復流程即使續打的和牌呈現仍在播放也直接移除等待，不改變開著的選擇與桌況。
     */
    @Test
    fun `an unclaimed continuation wait is ended on resume without touching its window`() = runTest {
        val fixtures = Fixtures(busyGate = CountingBusyGate(presentingContinuingWin = true), ruleDecisionResolvers = confirmationResolvers())
        val humanId = Uuid.random()
        val seeded = fixtures.seedRuleDecision(players = listOf(humanId, Uuid.random()), participants = listOf(humanId), strategyKeys = emptyMap())
        val window = checkNotNull(seeded.pendingRuleDecision).copy(timing = RuleDecisionTiming.WIN_CONTINUES)
        val waiting = fixtures.awaitContinuation(seeded.copy(pendingRuleDecision = window), claimed = false)
        val submit = GameCommand.SubmitRuleDecision(window.id, RuleDecisionSubmission.Confirmed)

        assertEquals(Outcome.Error(GameError.UnsupportedAction(gameId, humanId)), fixtures.coordinator.dispatch(gameId, humanId, submit).outcome)
        assertEquals(waiting, fixtures.gameRepo.getGame(gameId))

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        val ended = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertNull(ended.pendingTransition)
        assertEquals(window, ended.pendingRuleDecision)
        assertEquals(waiting.tableState, ended.tableState)
        assertEquals(Outcome.Success(Unit), fixtures.coordinator.dispatch(gameId, humanId, submit).outcome)
        assertEquals(0, fixtures.abortCount)
    }

    /**
     * 和牌後本局繼續的寫入採用並排入呈現之後、返回之前中斷：等待留給恢復。兩個恢復入口同時接手，先開始的停在淘汰計時的寫入時，
     * 另一個等著同一張桌的決策計時鎖；兩種先後都只由其中一個移除一次等待，不重新排入呈現，不需要任何玩家輸入就讓續打開始，桌況不變。
     */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a continuation interrupted before its wait is removed is ended once by either recovery entry`() = runTest {
        for (resumeFirst in listOf(true, false)) {
            val case = "resumeFirst: $resumeFirst"
            val winnerId = Uuid.random()
            val otherId = Uuid.random()
            val fixtures = continuingWinFixtures(
                winnerId = winnerId,
                otherId = otherId,
                winningTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red),
                settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
            )
            var interrupted: Game? = null
            fixtures.gameRepo.afterUpdateGame = {
                val current = fixtures.gameRepo.peekGame(gameId)
                if (current?.pendingTransition is PendingGameTransition.AwaitContinuationPresentation) {
                    fixtures.gameRepo.afterUpdateGame = null
                    interrupted = current
                    throw CancellationException("interrupted before the wait is removed")
                }
            }

            assertFailsWith<CancellationException> { fixtures.coordinator.dispatch(gameId, winnerId, GameCommand.Tsumo) }
            val waiting = assertNotNull(interrupted, case)
            assertEquals(waiting, fixtures.gameRepo.getGame(gameId), case)
            assertEquals(1, fixtures.presentationPublisher.getPublishedWinPresentations(gameId).size, case)

            // 先開始的恢復停在淘汰計時的寫入開始時，另一個入口在這段期間開始。
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            fixtures.gameRepo.beforeWrite = {
                if (fixtures.gameRepo.peekGame(gameId)?.pendingTransition is PendingGameTransition.AwaitContinuationPresentation) {
                    fixtures.gameRepo.beforeWrite = null
                    entered.complete(Unit)
                    release.await()
                }
            }
            val removals = mutableListOf<String>()
            val recording: suspend (String, suspend () -> Unit) -> Unit = { entry, block ->
                collectingCommitReceipts(
                    onReceipt = { receipt ->
                        if (receipt.before?.pendingTransition == waiting.pendingTransition && receipt.after?.pendingTransition == null) removals += entry
                    },
                ) { block() }
            }
            val resume: suspend () -> Unit = { recording("resume") { fixtures.coordinator.resumePendingGameTransition(gameId) } }
            val advance: suspend () -> Unit = { recording("advance") { fixtures.coordinator.advanceAutomatedPlayerStep(gameId) } }
            val (first, second) = if (resumeFirst) resume to advance else advance to resume
            val firstRun = async { first() }
            entered.await()
            val secondRun = async { second() }
            runCurrent()

            assertFalse(secondRun.isCompleted, "The second entry waits while the first ends the wait: $case")
            assertEquals(waiting, fixtures.gameRepo.getGame(gameId), case)
            release.complete(Unit)
            firstRun.await()
            secondRun.await()

            val continued = assertNotNull(fixtures.gameRepo.getGame(gameId), case)
            assertNull(continued.pendingTransition, case)
            assertEquals(1, removals.size, "Exactly one entry removes the wait: $case $removals")
            assertEquals(waiting.tableState, continued.tableState, case)
            assertEquals(waiting.pendingRuleDecision, continued.pendingRuleDecision, case)
            assertEquals(1, fixtures.presentationPublisher.getPublishedWinPresentations(gameId).size, case)
            assertEquals(0, fixtures.abortCount, case)
            assertEquals(Outcome.Success(Unit), fixtures.coordinator.dispatch(gameId, otherId, GameCommand.Draw).outcome, case)
        }
    }

    /**
     * 驗證和牌後本局繼續的寫入在返回之前已排入和牌呈現；之後到等待移除之前，其他入口都不搶先，也不中止：
     *
     * - 真人摸牌與規則選擇的提交被拒，平台代摸過期。
     * - 自動推進與恢復流程不改變對局。
     *
     * 呈現排入後等待移除，續打照常開始。續打有沒有開啟規則選擇各驗一次。
     */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `nothing acts on a continuing win before its wait ends`() = runTest {
        val withWindow = RuleDecisionResolverRegistry().apply { register(TimedConfirmationResolver(setOf(RuleDecisionTiming.WIN_CONTINUES))) }
        for (ruleDecisionResolvers in listOf(RuleDecisionResolverRegistry().apply { freeze() }, withWindow)) {
            val winnerId = Uuid.random()
            val otherId = Uuid.random()
            val fixtures = continuingWinFixtures(
                winnerId = winnerId,
                otherId = otherId,
                winningTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red),
                settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
                ruleDecisionResolvers = ruleDecisionResolvers,
            )
            val paused = CompletableDeferred<Game>()
            val resume = CompletableDeferred<Unit>()
            fixtures.gameRepo.afterUpdateGame = {
                val current = fixtures.gameRepo.peekGame(gameId)
                if (!paused.isCompleted && current?.pendingTransition is PendingGameTransition.AwaitContinuationPresentation) {
                    paused.complete(current)
                    resume.await()
                }
            }
            val tsumo = async { fixtures.coordinator.dispatch(gameId, winnerId, GameCommand.Tsumo).outcome }
            val waiting = paused.await()
            val window = waiting.pendingRuleDecision

            assertEquals(1, fixtures.presentationPublisher.getPublishedWinPresentations(gameId).size, "The continuing write must queue its presentation.")
            if (window != null) {
                val submit = GameCommand.SubmitRuleDecision(window.id, RuleDecisionSubmission.Confirmed)
                assertEquals(Outcome.Error(GameError.UnsupportedAction(gameId, winnerId)), fixtures.coordinator.dispatch(gameId, winnerId, submit).outcome)
            } else {
                assertEquals(Outcome.Error(GameError.UnsupportedAction(gameId, otherId)), fixtures.coordinator.dispatch(gameId, otherId, GameCommand.Draw).outcome)
                assertNull(fixtures.coordinator.dispatchOnBehalf(gameId, otherId, GameCommand.Draw, expected = assertNotNull(fixtures.coordinator.readGame(gameId)))?.outcome)
            }
            assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
            assertFalse(fixtures.coordinator.resumePendingGameTransition(gameId))
            assertEquals(waiting, fixtures.gameRepo.getGame(gameId))
            assertEquals(0, fixtures.abortCount)

            resume.complete(Unit)
            assertEquals(Outcome.Success(Unit), tsumo.await())
            val continued = assertNotNull(fixtures.gameRepo.getGame(gameId))
            assertNull(continued.pendingTransition)
            assertEquals(1, fixtures.presentationPublisher.getPublishedWinPresentations(gameId).size)
            if (window != null) {
                val submit = GameCommand.SubmitRuleDecision(window.id, RuleDecisionSubmission.Confirmed)
                assertEquals(Outcome.Success(Unit), fixtures.coordinator.dispatch(gameId, winnerId, submit).outcome)
            } else {
                val reading = assertNotNull(fixtures.coordinator.readGame(gameId))
                assertEquals(continued, reading.game)
                assertEquals(Outcome.Success(Unit), fixtures.coordinator.dispatchOnBehalf(gameId, otherId, GameCommand.Draw, expected = reading)?.outcome)
            }
        }
    }

    /**
     * 規則指定了和牌張的牌區時，續打等到和牌呈現結束、牌移到贏家面前之後才開始：
     *
     * - 牌桌忙碌或續打的和牌還在呈現時，牌留在原處，下一位不能摸牌，恢復不改變對局。
     * - 呈現結束後，恢復流程移牌並移除等待一次，桌況另外發布一步。
     *
     * 續打有沒有開啟規則選擇、權威狀態有沒有在等待期間重新載入，各驗一次。
     */
    @Test
    fun `a won tile with an area moves only after the win presentation`() = runTest {
        val withWindow = RuleDecisionResolverRegistry().apply { register(TimedConfirmationResolver(setOf(RuleDecisionTiming.WIN_CONTINUES))) }
        for (ruleDecisionResolvers in listOf(RuleDecisionResolverRegistry().apply { freeze() }, withWindow)) {
            for (reloads in listOf(false, true)) {
                val case = "window: ${ruleDecisionResolvers === withWindow}, reloads: $reloads"
                val winnerId = Uuid.random()
                val otherId = Uuid.random()
                val won = FakeIdentifiedTileFactory.create(Tile.Honor.Red)
                val fixtures = continuingWinFixtures(
                    winnerId = winnerId,
                    otherId = otherId,
                    winningTile = won,
                    settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
                    ruleDecisionResolvers = ruleDecisionResolvers,
                    wonTileAreaId = "test:won_tiles",
                )
                assertEquals(Outcome.Success(Unit), fixtures.coordinator.dispatch(gameId, winnerId, GameCommand.Tsumo).outcome, case)
                val waiting = assertNotNull(fixtures.gameRepo.getGame(gameId))
                assertEquals(won, waiting.tableState.players.first { it.id == winnerId }.hand.lastDrawn, case)
                if (reloads) fixtures.gameRepo.reload()
                val steps = fixtures.presentationPublisher.getPublishedTableSteps(gameId).size

                val busyStates = listOf<(Boolean) -> Unit>(
                    { fixtures.presentationBusyGate.setBusy(gameId, it) },
                    { fixtures.presentationBusyGate.setPresentingContinuingWin(gameId, it) },
                )
                busyStates.forEach { setBusy ->
                    setBusy(true)
                    assertFalse(fixtures.coordinator.resumePendingGameTransition(gameId), case)
                    assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId), case)
                    assertTrue(fixtures.coordinator.dispatch(gameId, otherId, GameCommand.Draw).outcome is Outcome.Error, case)
                    assertEquals(waiting, fixtures.gameRepo.getGame(gameId), case)
                    setBusy(false)
                }

                assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId), case)
                val continued = assertNotNull(fixtures.gameRepo.getGame(gameId))
                val winner = continued.tableState.players.first { it.id == winnerId }
                assertNull(continued.pendingTransition, case)
                assertNull(winner.hand.lastDrawn, case)
                assertEquals(listOf(won), winner.tileAreas["test:won_tiles"]?.tiles, case)
                assertEquals(waiting.pendingRuleDecision, continued.pendingRuleDecision, case)
                assertEquals(listOf(continued.tableState), fixtures.presentationPublisher.getPublishedTableSteps(gameId).drop(steps).map { it.tableState }, case)
                fixtures.coordinator.resumePendingGameTransition(gameId)
                assertEquals(continued, fixtures.gameRepo.getGame(gameId), case)
                assertEquals(0, fixtures.abortCount, case)
            }
        }
    }

    /** 驗證平台代為送出的命令只在權威對局仍在等它讀到的那一個決策時套用，決策修訂已改變時不寫入。 */
    @Test
    fun `a command sent on a player's behalf applies only to the game it was decided on`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST)),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            tileWall = TileWall(listOf(FakeIdentifiedTileFactory.create(Tile.Honor.East), FakeIdentifiedTileFactory.create(Tile.Honor.South))),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table)
        val decidedOn = assertNotNull(fixtures.coordinator.readGame(gameId))
        val changed = decidedOn.game.copy(decisionRevision = decidedOn.game.decisionRevision + 1)
        fixtures.gameRepo.setGame(changed)

        assertNull(fixtures.coordinator.dispatchOnBehalf(gameId, playerId, GameCommand.Draw, expected = decidedOn)?.outcome)
        assertEquals(changed, fixtures.gameRepo.getGame(gameId))

        assertEquals(Outcome.Success(Unit), fixtures.coordinator.dispatchOnBehalf(gameId, playerId, GameCommand.Draw, expected = assertNotNull(fixtures.coordinator.readGame(gameId)))?.outcome)
        assertNotNull(fixtures.gameRepo.getGame(gameId)?.tableState?.players?.single()?.hand?.lastDrawn)
        assertEquals(RoundPlayerActivity(), fixtures.gameRepo.getGame(gameId)?.roundActivity)
    }

    /** 驗證所有真人都離線時，平台代為送出的命令不寫入；有人重新上線後照常送出。 */
    @Test
    fun `a command sent on a player's behalf waits while every human is offline`() = runTest {
        var online = false
        val fixtures = Fixtures(playerPresence = PlayerPresence { online })
        val playerId = Uuid.random()
        fixtures.gameRepo.setTableState(
            state = FakeRiichiTableStateFactory.create(
                id = gameId,
                players = listOf(FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST)),
                config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
                tileWall = TileWall(listOf(FakeIdentifiedTileFactory.create(Tile.Honor.East))),
                currentPlayerIndex = 0,
            ),
        )
        val decidedOn = assertNotNull(fixtures.coordinator.readGame(gameId))

        assertNull(fixtures.coordinator.dispatchOnBehalf(gameId, playerId, GameCommand.Draw, expected = decidedOn)?.outcome)
        assertNull(fixtures.gameRepo.getGame(gameId)?.tableState?.players?.single()?.hand?.lastDrawn)

        online = true
        val reread = assertNotNull(fixtures.coordinator.readGame(gameId))
        assertEquals(Outcome.Success(Unit), fixtures.coordinator.dispatchOnBehalf(gameId, playerId, GameCommand.Draw, expected = reread)?.outcome)
        assertNotNull(fixtures.gameRepo.getGame(gameId)?.tableState?.players?.single()?.hand?.lastDrawn)
    }

    /** 代送的命令在校正之後、自己的交易之前進入離線暫停時，交易內被擋下，不寫入。 */
    @Test
    fun `a command sent on behalf is stopped inside its write once the offline pause begins`() = runTest {
        var online = true
        val fixtures = Fixtures(playerPresence = PlayerPresence { online })
        val playerId = Uuid.random()
        fixtures.gameRepo.setTableState(
            state = FakeRiichiTableStateFactory.create(
                id = gameId,
                players = listOf(FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST)),
                config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
                tileWall = TileWall(listOf(FakeIdentifiedTileFactory.create(Tile.Honor.East))),
                currentPlayerIndex = 0,
            ),
        )
        val decidedOn = assertNotNull(fixtures.coordinator.readGame(gameId))
        val pause = checkNotNull(fixtures.offlinePause)
        fixtures.gameRepo.beforeWrite = {
            if (currentCoroutineContext()[CommandWriteGuard] != null) {
                fixtures.gameRepo.beforeWrite = null
                // 命令的交易之前所有真人離線，另一個流程記下暫停。
                online = false
                withTimeout(5.seconds) { check(pause.update(gameId)) }
            }
        }

        val outcome = fixtures.coordinator.dispatchOnBehalf(gameId, playerId, GameCommand.Draw, expected = decidedOn)?.outcome

        assertNotEquals<Outcome<Unit, GameError>?>(Outcome.Success(Unit), outcome)
        assertTrue(pause.isPaused(gameId))
        assertNull(fixtures.gameRepo.getGame(gameId)?.tableState?.players?.single()?.hand?.lastDrawn)
    }

    /** 代送前的計時校正自己寫入（移除已不是目前決策的保存）時，決策沒有改變，命令照常送出。 */
    @Test
    fun `a command sent on behalf goes ahead after its own timer correction writes`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.seedDrawTurn(playerId, staleSave = true)
        val reading = assertNotNull(fixtures.coordinator.readGame(gameId))
        val writes = fixtures.gameRepo.writeCount

        assertEquals(Outcome.Success(Unit), fixtures.coordinator.dispatchOnBehalf(gameId, playerId, GameCommand.Draw, expected = reading)?.outcome)

        val drawn = assertNotNull(fixtures.gameRepo.peekGame(gameId))
        assertTrue(drawn.interruptedBaseByPlayerId.isEmpty())
        assertNotNull(drawn.tableState.players.single().hand.lastDrawn)
        assertTrue(fixtures.gameRepo.writeCount >= writes + 2, "writes: ${fixtures.gameRepo.writeCount - writes}")
    }

    /** 代送的命令回報契約矛盾時，以計時校正寫入之後讀到的對局為依據中止，校正的寫入保留。 */
    @Test
    fun `a contradiction sent on behalf aborts on the state after its timer correction`() = runTest {
        val fixtures = Fixtures(
            extraCommandHandlers = { registry ->
                registry.register(definition = scriptedHandler { _, gameId, _ -> Outcome.Error(GameError.InvalidMatchProgression(gameId, "test contradiction")) })
            },
        )
        val playerId = Uuid.random()
        fixtures.seedDrawTurn(playerId, staleSave = true)
        val reading = assertNotNull(fixtures.coordinator.readGame(gameId))

        val result = fixtures.coordinator.dispatchOnBehalf(gameId, playerId, GameCommand.Extension(ScriptedCommand), expected = reading)

        assertEquals(Outcome.Error(GameError.MatchAborted(gameId, GameAbortReasonIds.INVALID_PROGRESSION)), result?.outcome)
        assertEquals(GameAbortReasonIds.INVALID_PROGRESSION, fixtures.abortReason)
        assertTrue(assertNotNull(fixtures.abortedGame).interruptedBaseByPlayerId.isEmpty())
    }

    /** 讀取之後決策依據改變又改回同樣內容：決策修訂已前進，命令不送出，也不校正計時。 */
    @Test
    fun `a decision changed and changed back after the reading is stale`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.seedDrawTurn(playerId, staleSave = true)
        val reading = assertNotNull(fixtures.coordinator.readGame(gameId))
        fixtures.gameRepo.setGame(reading.game.copy(isMatchOver = true, decisionRevision = reading.game.decisionRevision + 1))
        fixtures.gameRepo.setGame(reading.game.copy(decisionRevision = reading.game.decisionRevision + 2))
        val writes = fixtures.gameRepo.writeCount

        assertNull(fixtures.coordinator.dispatchOnBehalf(gameId, playerId, GameCommand.Draw, expected = reading))

        assertEquals(writes, fixtures.gameRepo.writeCount)
        assertNull(fixtures.gameRepo.peekGame(gameId)?.tableState?.players?.single()?.hand?.lastDrawn)
        assertTrue(fixtures.gameRepo.peekGame(gameId)?.interruptedBaseByPlayerId.orEmpty().isNotEmpty())
        assertTrue(fixtures.decisionTimerManager.getStatuses(gameId).isEmpty())
    }

    /** 讀取點只屬於讀取時那一次載入：讀取之後、代送之前重新載入同樣的內容時，不校正計時，也不送出。 */
    @Test
    fun `a reading from before a reload is stale before anything runs`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.seedDrawTurn(playerId, staleSave = true)
        val reading = assertNotNull(fixtures.coordinator.readGame(gameId))
        fixtures.gameRepo.reload()
        val writes = fixtures.gameRepo.writeCount

        assertNull(fixtures.coordinator.dispatchOnBehalf(gameId, playerId, GameCommand.Draw, expected = reading))

        assertEquals(writes, fixtures.gameRepo.writeCount)
        assertNull(fixtures.gameRepo.peekGame(gameId)?.tableState?.players?.single()?.hand?.lastDrawn)
        assertTrue(fixtures.gameRepo.peekGame(gameId)?.interruptedBaseByPlayerId.orEmpty().isNotEmpty())
        assertTrue(fixtures.decisionTimerManager.getStatuses(gameId).isEmpty())
    }

    /** 第一次核對之後、計時校正之前重新載入時，校正後的核對擋下命令，不送出。 */
    @Test
    fun `a reload after the first check stops the command after the correction`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.seedDrawTurn(playerId)
        val reading = assertNotNull(fixtures.coordinator.readGame(gameId))
        var reloaded = false
        fixtures.gameRepo.afterGetGame = {
            if (!reloaded) {
                reloaded = true
                fixtures.gameRepo.reload()
            }
        }

        assertNull(fixtures.coordinator.dispatchOnBehalf(gameId, playerId, GameCommand.Draw, expected = reading))

        assertTrue(reloaded)
        assertNull(fixtures.gameRepo.peekGame(gameId)?.tableState?.players?.single()?.hand?.lastDrawn)
    }

    /** 最後一次讀取之後、命令的寫入交易之前重新載入時，交易內的核對擋下命令。 */
    @Test
    fun `a reload just before the command write is caught inside the write`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.seedDrawTurn(playerId)
        val reading = assertNotNull(fixtures.coordinator.readGame(gameId))
        var reloaded = false
        fixtures.gameRepo.beforeWrite = {
            if (!reloaded && currentCoroutineContext()[ExpectedGameScope] != null) {
                reloaded = true
                fixtures.gameRepo.reload()
            }
        }

        assertNull(fixtures.coordinator.dispatchOnBehalf(gameId, playerId, GameCommand.Draw, expected = reading))

        assertTrue(reloaded)
        assertNull(fixtures.gameRepo.peekGame(gameId)?.tableState?.players?.single()?.hand?.lastDrawn)
    }

    /** 另一個權威狀態來源讀到的相同對局不能用來代送。 */
    @Test
    fun `a reading from another repository is stale`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.seedDrawTurn(playerId, staleSave = true)
        val other = FakeGameRepository().apply { setGame(checkNotNull(fixtures.gameRepo.peekGame(gameId))) }
        val reading = assertNotNull(other.readGame(gameId))
        val writes = fixtures.gameRepo.writeCount

        assertNull(fixtures.coordinator.dispatchOnBehalf(gameId, playerId, GameCommand.Draw, expected = reading))

        assertEquals(writes, fixtures.gameRepo.writeCount)
        assertTrue(fixtures.gameRepo.peekGame(gameId)?.interruptedBaseByPlayerId.orEmpty().isNotEmpty())
        assertTrue(fixtures.decisionTimerManager.getStatuses(gameId).isEmpty())
    }

    /** 讀取點屬於已被取代的一場時不送出，新的一場不校正計時、不寫入。 */
    @Test
    fun `a reading of a replaced match leaves the new match alone`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.seedDrawTurn(playerId)
        val reading = assertNotNull(fixtures.coordinator.readGame(gameId))
        val next = reading.game.copy(matchId = Uuid.random(), decisionRevision = 0L)
        fixtures.gameRepo.setGame(next)
        val writes = fixtures.gameRepo.writeCount

        assertNull(fixtures.coordinator.dispatchOnBehalf(gameId, playerId, GameCommand.Draw, expected = reading))

        assertEquals(writes, fixtures.gameRepo.writeCount)
        assertEquals(next, fixtures.gameRepo.peekGame(gameId))
        assertTrue(fixtures.decisionTimerManager.getStatuses(gameId).isEmpty())
    }

    /** 讀到時已進入強制自動操作的玩家先回報強制自動操作中，即使呈現正忙；讀取之後才被列入時為過期。 */
    @Test
    fun `forced auto play in the reading is reported before a pause`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.seedDrawTurn(playerId)
        val free = assertNotNull(fixtures.coordinator.readGame(gameId))
        val forced = free.game.copy(forcedAutoPlayPlayerIds = setOf(playerId), decisionRevision = free.game.decisionRevision + 1)
        fixtures.gameRepo.setGame(forced)

        assertNull(fixtures.coordinator.dispatchOnBehalf(gameId, playerId, GameCommand.Draw, expected = free))

        fixtures.presentationBusyGate.setBusy(gameId, busy = true)
        val result = fixtures.coordinator.dispatchOnBehalf(gameId, playerId, GameCommand.Draw, expected = assertNotNull(fixtures.coordinator.readGame(gameId)))
        assertEquals(Outcome.Error(GameError.ForcedAutoPlayActive(playerId, gameId)), result?.outcome)
        assertEquals(false, result?.applied)
        assertEquals(forced, fixtures.gameRepo.peekGame(gameId))
    }

    /** 驗證代打找不到安全命令時，只在權威對局仍是決定時那一份才中止；決定期間對局已改變時不中止。 */
    @Test
    fun `a forced action failure aborts only the game it was decided on`() = runTest {
        val playerId = Uuid.random()

        /**
         * 建立輪到已進入強制自動操作的真人、規則不允許任何捨牌的對局。
         *
         * @param onDiscardCheck 規則每次判斷可捨的牌時執行的動作。
         * @return 測試夾具。
         */
        suspend fun seed(onDiscardCheck: (Fixtures) -> Unit): Fixtures {
            lateinit var fixtures: Fixtures
            fixtures = Fixtures(
                ruleModuleDecorator = { delegate ->
                    object : MahjongRuleModule<RiichiRuleConfig> by delegate {
                        /** 沒有可捨的牌，判斷時執行測試指定的動作。 */
                        override fun discardableTileIds(tableState: TableState, player: MahjongPlayer): Set<Uuid> = emptySet<Uuid>().also { onDiscardCheck(fixtures) }
                    }
                },
            )
            fixtures.gameRepo.setTableState(
                state = FakeRiichiTableStateFactory.create(
                    id = gameId,
                    config = RiichiRuleConfig(),
                    players = listOf(
                        FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST, hand = Hand(lastDrawn = FakeIdentifiedTileFactory.create(Tile.Honor.Red))),
                        FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH),
                    ),
                    currentPlayerIndex = 0,
                ),
            )
            val seeded = assertNotNull(fixtures.gameRepo.getGame(gameId))
            fixtures.gameRepo.setGame(seeded.copy(forcedAutoPlayPlayerIds = setOf(playerId)))
            return fixtures
        }
        var checks = 0
        val unchanged = seed { checks++ }
        unchanged.coordinator.advanceAutomatedPlayerStep(gameId)
        assertEquals(GameAbortReasonIds.AUTOMATIC_DECISION_FAILED, unchanged.abortReason)
        assertNull(unchanged.gameRepo.getGame(gameId))

        var remaining = checks
        var changed: Game? = null
        val fixtures = seed { seeded ->
            if (--remaining == 0) {
                val current = checkNotNull(seeded.gameRepo.peekGame(gameId))
                changed = current.copy(automaticControlRevision = current.automaticControlRevision + 1).also(seeded.gameRepo::setGame)
            }
        }
        fixtures.coordinator.advanceAutomatedPlayerStep(gameId)

        assertNull(fixtures.abortReason)
        assertEquals(checkNotNull(changed), fixtures.gameRepo.getGame(gameId))
    }

    /**
     * 驗證這一步讀過對局之後同一場地換上新的一場時，舊的推進不替新的一場代打，也不因新的一場找不到安全命令而中止它。
     */
    @Test
    fun `an advance started on an earlier match leaves a new match alone`() = runTest {
        listOf(true, false).forEach { hasSafeDiscard ->
            val gate = BusyAfterReconcileGate(turnsBusy = false)
            val fixtures = Fixtures(
                busyGate = gate,
                ruleModuleDecorator = { delegate ->
                    object : MahjongRuleModule<RiichiRuleConfig> by delegate {
                        /** 依案例允許照常捨牌，或沒有任何可捨的牌。 */
                        override fun discardableTileIds(tableState: TableState, player: MahjongPlayer): Set<Uuid>? = if (hasSafeDiscard) delegate.discardableTileIds(tableState, player) else emptySet()
                    }
                },
            )
            val playerId = Uuid.random()
            fixtures.gameRepo.setTableState(
                state = FakeRiichiTableStateFactory.create(
                    id = gameId,
                    config = RiichiRuleConfig(),
                    players = listOf(
                        FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST, hand = Hand(lastDrawn = FakeIdentifiedTileFactory.create(Tile.Honor.Red))),
                        FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH),
                    ),
                    currentPlayerIndex = 0,
                ),
            )
            val seeded = assertNotNull(fixtures.gameRepo.getGame(gameId))
            fixtures.gameRepo.setGame(seeded.copy(forcedAutoPlayPlayerIds = setOf(playerId)))
            var newMatch: Game? = null
            gate.onContinuingWinCheck = {
                gate.onContinuingWinCheck = null
                newMatch = ExternalChange.NEW_MATCH.apply(checkNotNull(fixtures.gameRepo.peekGame(gameId))).also(fixtures.gameRepo::setGame)
            }

            assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

            assertEquals(checkNotNull(newMatch), fixtures.gameRepo.getGame(gameId), "safe discard: $hasSafeDiscard")
            assertNull(fixtures.abortReason, "safe discard: $hasSafeDiscard")
        }
    }

    /** 驗證輪到 AI 打牌、擷取前同一場地換上新的一場時，舊的推進不詢問 AI，也不替新的一場提交。 */
    @Test
    fun `an ai turn started on an earlier match leaves a new match alone`() = runTest {
        val strategy = FixedCommandStrategy(GameCommand.Discard(Uuid.random()))
        val gate = BusyAfterReconcileGate(turnsBusy = false)
        val fixtures = Fixtures(busyGate = gate, extraStrategies = mapOf(FIXED_STRATEGY_KEY to strategy))
        fixtures.seedAiTurn(Uuid.random(), FIXED_STRATEGY_KEY)
        val changed = fixtures.changeBeforeSubmission(gate, ExternalChange.NEW_MATCH)

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertEquals(0, strategy.calls)
        assertEquals(changed(), fixtures.gameRepo.getGame(gameId))
        assertNull(fixtures.abortReason)
    }

    /** 驗證真人命令讀到對局之後、寫入之前才掛上續打等待時，命令在交易內被拒，對局不變。 */
    @Test
    fun `a human command is rejected inside its write when a continuation wait appears after its read`() = runTest {
        val playerId = Uuid.random()
        suspend fun seed(fixtures: Fixtures): Game {
            val table = FakeRiichiTableStateFactory.create(
                id = gameId,
                players = listOf(FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST)),
                config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
                tileWall = TileWall(listOf(FakeIdentifiedTileFactory.create(Tile.Honor.East))),
                currentPlayerIndex = 0,
            )
            fixtures.gameRepo.setTableState(table)
            return assertNotNull(fixtures.gameRepo.getGame(gameId))
        }
        val readsBeforeWrite = run {
            val fixtures = Fixtures()
            val seeded = seed(fixtures)
            var reads = 0
            var atWrite: Int? = null
            fixtures.gameRepo.afterGetGame = { reads++ }
            fixtures.gameRepo.afterUpdateGame = { if (atWrite == null && fixtures.gameRepo.peekGame(gameId)?.tableState != seeded.tableState) atWrite = reads }
            assertEquals(Outcome.Success(Unit), fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome)
            checkNotNull(atWrite)
        }
        for (readsBeforeChange in 1..readsBeforeWrite) {
            val fixtures = Fixtures()
            val seeded = seed(fixtures)
            val waiting = seeded.copy(
                pendingTransition = PendingGameTransition.AwaitContinuationPresentation(seeded.nextDecisionRevision()),
                decisionRevision = seeded.nextDecisionRevision(),
            )
            fixtures.changeAfterReads(readsBeforeChange, waiting)

            assertEquals(
                expected = Outcome.Error(GameError.UnsupportedAction(gameId, playerId)),
                actual = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome,
                message = "reads before change: $readsBeforeChange",
            )
            assertEquals(waiting, fixtures.gameRepo.getGame(gameId), "reads before change: $readsBeforeChange")
        }
    }

    /**
     * 驗證 AI 命令被拒絕而改試後備命令時，權威遊戲在後備命令的比對之間被改變，這一步沒有進展，也不中止。
     *
     * 兩個插入點分別在決定改試後備的比對之後，以及後備命令分派前的比對之後。
     */
    @Test
    fun `a write before the fallback command is applied stops the ai turn`() = runTest {
        for (readsBeforeChange in 2..3) {
            var onRejected: () -> Unit = {}
            val gate = CountingBusyGate()
            val fixtures = Fixtures(
                extraStrategies = mapOf(FIXED_STRATEGY_KEY to FixedCommandStrategy(GameCommand.Extension(EarlyRejectCommand))),
                extraCommandHandlers = { registry -> registry.register(definition = earlyRejectHandler { onRejected() }) },
                busyGate = gate,
            )
            val seeded = fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = FIXED_STRATEGY_KEY)
            val changed = ExternalChange.OTHER_WRITE.apply(seeded)
            var checksAtRejection = -1
            onRejected = {
                checksAtRejection = gate.busyChecks
                fixtures.changeAfterReads(readsBeforeChange = readsBeforeChange, changed = changed)
            }

            assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId), "reads before change: $readsBeforeChange")

            assertEquals(changed, fixtures.gameRepo.getGame(gameId), "reads before change: $readsBeforeChange")
            assertEquals(0, fixtures.abortCount, "reads before change: $readsBeforeChange")
            // 解析後備之前與送出後備之前各確認一次呈現閒置；之後不再校正計時或接續待完成流程。
            assertEquals(checksAtRejection + 2, gate.busyChecks, "No timer reconcile or transition resume should follow (reads before change: $readsBeforeChange).")
        }
    }

    /** 驗證帶玩家所見決策的命令沒有寫入就返回、執行期間權威狀態以同樣內容重新載入時，不回傳處理器的結果，而是決策已被取代。 */
    @Test
    fun `a player command returning without writing across a reload reports a superseded decision`() = runTest {
        var reload: () -> Unit = {}
        val fixtures = Fixtures(extraCommandHandlers = { registry -> registry.register(definition = earlyRejectHandler { reload() }) })
        val playerId = Uuid.random()
        val seeded = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        fixtures.gameRepo.setGame(seeded)
        val expected = assertNotNull(seeded.playerDecisionIdentity(playerId, PlayerActionContextResolver()))
        reload = { fixtures.gameRepo.reload() }

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(EarlyRejectCommand), expectedDecision = expected)

        assertEquals(GameCommandResult(outcome = Outcome.Error(GameError.Superseded(gameId)), applied = false, followUp = CommandFollowUp.Stopped), result)
        assertEquals(seeded, fixtures.gameRepo.peekGame(gameId))
        assertEquals(0, fixtures.abortCount)
    }

    /** 驗證擴充命令沒有寫入就拒絕、權威遊戲在這期間已被改變時，結果為過期，不改試後備命令，也不中止。 */
    @Test
    fun `an extension command rejected without writing after the game changed is stale`() = runTest {
        var changeGame: () -> Unit = {}
        val strategy = FixedCommandStrategy(GameCommand.Extension(EarlyRejectCommand))
        val fixtures = Fixtures(
            extraStrategies = mapOf(FIXED_STRATEGY_KEY to strategy),
            extraCommandHandlers = { registry -> registry.register(definition = earlyRejectHandler { changeGame() }) },
        )
        val seeded = fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = FIXED_STRATEGY_KEY)
        val changed = ExternalChange.OTHER_WRITE.apply(seeded)
        changeGame = { fixtures.gameRepo.setGame(changed) }

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertEquals(changed, fixtures.gameRepo.getGame(gameId))
        assertEquals(0, fixtures.abortCount)
        assertEquals(1, strategy.calls)
    }

    /** 驗證牌山摸完的回報指向別的場地時，不解析、不排程也不結算任何一桌，也不調整計時，原樣回傳命令結果。 */
    @Test
    fun `a wall exhaustion reported for another venue is not followed up`() = runTest {
        var report: (ExtensionActionState) -> GameError = { GameError.UnsupportedAction(it.tableState.id, Uuid.random()) }
        val gate = CountingBusyGate()
        var checksAtReport = -1
        val fixtures = Fixtures(
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = reportingHandler {
                        checksAtReport = gate.busyChecks
                        report(it)
                    },
                )
            },
            busyGate = gate,
        )
        val playerId = Uuid.random()
        val ownGame = Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0))
        val otherGame = Game(tableState = exhaustedWallTable(Uuid.random()).copy(id = Uuid.random()), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(1))
        fixtures.gameRepo.setGame(ownGame)
        fixtures.gameRepo.setGame(otherGame)
        val otherBasis = RoundDecisionBasis.of(otherGame)
        val reports = listOf(
            GameError.WallExhausted(otherGame.id, otherBasis),
            GameError.WallExhausted(gameId, otherBasis),
            GameError.WallExhausted(otherGame.id, RoundDecisionBasis.of(ownGame)),
        )
        reports.forEach { error ->
            report = { error }

            assertEquals(Outcome.Error(error), fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ReportingCommand)).outcome, "$error")

            assertEquals(ownGame, fixtures.gameRepo.getGame(gameId), "$error")
            assertEquals(otherGame, fixtures.gameRepo.getGame(otherGame.id), "$error")
            assertEquals(checksAtReport, gate.busyChecks, "No timer reconcile should follow: $error")
        }
    }

    /** 驗證 AI 命令回報別的場地的牌山摸完時，這一步視為過期：不改試後備命令、不中止，兩桌都不變。 */
    @Test
    fun `a wall exhaustion an ai reports for another venue stops the step`() = runTest {
        val strategy = FixedCommandStrategy(GameCommand.Extension(ReportingCommand))
        val otherGame = Game(tableState = exhaustedWallTable(Uuid.random()).copy(id = Uuid.random()), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(1))
        val fixtures = Fixtures(
            extraStrategies = mapOf(FIXED_STRATEGY_KEY to strategy),
            extraCommandHandlers = { registry ->
                registry.register(definition = reportingHandler { GameError.WallExhausted(otherGame.id, RoundDecisionBasis.of(otherGame)) })
            },
        )
        val seeded = fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = FIXED_STRATEGY_KEY)
        fixtures.gameRepo.setGame(otherGame)

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertEquals(seeded, fixtures.gameRepo.getGame(gameId))
        assertEquals(otherGame, fixtures.gameRepo.getGame(otherGame.id))
        assertEquals(0, fixtures.abortCount)
        assertEquals(1, strategy.calls)
    }

    /** 驗證排定一般流局結算之後、結算之前桌況又被改變時，結算呈現以結算時讀到的桌況作為結算前的分數。 */
    @Test
    fun `the draw settlement presentation starts from the state the settlement read`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
        var changedScore: Int? = null
        fixtures.gameRepo.afterUpdateGame = {
            val current = checkNotNull(fixtures.gameRepo.getGame(gameId))
            if (changedScore == null && current.pendingTransition == PendingGameTransition.SettleExhaustiveDraw) {
                val score = current.tableState.players.first { it.id == playerId }.score + 100
                changedScore = score
                val players = current.tableState.players.map { if (it.id == playerId) it.copy(score = score) else it }
                fixtures.gameRepo.setGame(current.copy(tableState = current.tableState.copy(players = players)))
            }
        }

        assertWallExhausted(fixtures, gameId) { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome }

        val published = assertNotNull(fixtures.presentationPublisher.getPublishedExhaustiveDrawSettlement(gameId))
        assertEquals(checkNotNull(changedScore), published.players.single { it.ranking.playerId == playerId }.ranking.previousScore)
    }

    /** 一般流局結算提交之後、呈現之前場地換成新的一場：結算呈現仍帶結算那一場的場次與 AI 名單。 */
    @Test
    fun `a match replaced after the draw settlement keeps the settled match on its presentation`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val settledMatch = Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0))
        fixtures.gameRepo.setGame(settledMatch)
        fixtures.gameRepo.afterUpdateGame = {
            if (fixtures.gameRepo.peekGame(gameId)?.pendingTransition is PendingGameTransition.BeginRoundEndDecision) {
                fixtures.gameRepo.afterUpdateGame = null
                fixtures.gameRepo.replaceWithNewMatch(aiPlayerId = playerId)
            }
        }

        assertWallExhausted(fixtures, gameId) { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome }

        assertDrawPresentedFor(fixtures, settledMatch.matchId)
    }

    /** 途中流局宣告取得結算呈現預備之後、寫入之前場地換成新的一場：宣告不寫入新的一場，也不排入流局呈現。 */
    @Test
    fun `a match replaced before the abortive draw declaration is written stays untouched`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.gameRepo.setTableState(kyuushuTable(playerId))
        var replacement: Game? = null
        fixtures.presentationPublisher.onReserveRoundConclusion = {
            fixtures.presentationPublisher.onReserveRoundConclusion = {}
            fixtures.gameRepo.replaceWithNewMatch(aiPlayerId = playerId)
            replacement = fixtures.gameRepo.peekGame(gameId)
        }

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.DeclareExhaustiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai))

        assertFalse(result.applied)
        assertEquals(assertNotNull(replacement), fixtures.gameRepo.peekGame(gameId))
        assertEquals(0, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
        assertEquals(listOf(FakeGamePresentationPublisher.RESERVED, FakeGamePresentationPublisher.RELEASED), fixtures.presentationPublisher.getRoundConclusionReservationEvents(gameId))
    }

    /**
     * 途中流局宣告掛上換局之前的待完成流程後，接續讀到仍有效的憑證、排定換局之前，場地換成同一局內容的新的一場：
     * 舊的接續不排定換局，也不改變新的一場；流局呈現只有宣告自己排入的那一次。
     */
    @Test
    fun `a match replaced after the round end follow up reads a valid credential is left untouched`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.gameRepo.setTableState(kyuushuTable(playerId))
        var replacement: Game? = null

        /** 命令之外、登記範圍仍持有目前對局（掛著換局之前的待完成流程）的憑證。 */
        suspend fun holdsCurrentCredential(): Boolean {
            val current = fixtures.gameRepo.peekGame(gameId)?.takeIf { it.pendingTransition is PendingGameTransition.BeginRoundEndDecision } ?: return false
            val credential = RoundConclusionCredential.of(current, fixtures.gameRepo.loadGeneration())
            return currentCoroutineContext()[CommandWriteGuard] == null && currentRoundConclusionClaimScope(gameId)?.holds(credential) == true
        }
        // 命令之後的第一筆寫入是摸牌後選擇視窗的嘗試（本局已結束，不開窗）；之後的第一次讀取就是接續讀取它登記的憑證，讀完立刻換場。
        fixtures.gameRepo.beforeWrite = {
            if (holdsCurrentCredential()) {
                fixtures.gameRepo.beforeWrite = null
                fixtures.gameRepo.afterGetGame = {
                    if (holdsCurrentCredential()) {
                        fixtures.gameRepo.afterGetGame = null
                        fixtures.gameRepo.replaceWithNewMatch(aiPlayerId = playerId)
                        replacement = fixtures.gameRepo.peekGame(gameId)
                    }
                }
            }
        }

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.DeclareExhaustiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai))

        assertTrue(result.applied)
        val replaced = assertNotNull(replacement, "The follow up should read its own credential")
        assertIs<PendingGameTransition.BeginRoundEndDecision>(replaced.pendingTransition)
        assertEquals(replaced, fixtures.gameRepo.peekGame(gameId))
        assertEquals(0, fixtures.abortCount)
        assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /**
     * 呈現排入當下的觀察。
     *
     * @property reservedAtQueueing 每次排入當下是否仍持有本局結算的呈現預備。
     * @property writingAtQueueing 每次排入當下權威交易是否仍在進行。
     * @property preemptions 每次排入當下立即開始、執行到第一次掛起的恢復流程。
     * @property busyAnswersDuringPreemption 每次搶先的恢復執行到第一次掛起期間，呈現忙碌查詢的回答。
     */
    private class QueueingObservation {
        val reservedAtQueueing = mutableListOf<Boolean>()
        val writingAtQueueing = mutableListOf<Boolean>()
        val preemptions = mutableListOf<Deferred<Boolean>>()
        val busyAnswersDuringPreemption = mutableListOf<List<Boolean>>()
    }

    /**
     * 在 [operation] 的呈現排入當下記下預備與交易狀態，並讓一次恢復流程嘗試搶先。
     *
     * @param fixtures 受測環境。
     * @param busyGate 受測環境使用的呈現忙碌查詢。
     * @param operation 要觀察的呈現方法名稱。
     * @return 排入當下的觀察。
     */
    private fun CoroutineScope.observeQueueing(fixtures: Fixtures, busyGate: RoundConclusionReservationBusyGate, operation: String): QueueingObservation {
        val observation = QueueingObservation()
        fixtures.presentationPublisher.onPresented = { presented, presentedGameId ->
            if (presented == operation && presentedGameId == gameId) {
                observation.reservedAtQueueing += fixtures.presentationPublisher.isRoundConclusionReserved(gameId)
                observation.writingAtQueueing += fixtures.gameRepo.isWriting
                val answered = busyGate.answers.size
                observation.preemptions += async(start = CoroutineStart.UNDISPATCHED) { fixtures.coordinator.resumePendingGameTransition(gameId) }
                observation.busyAnswersDuringPreemption += busyGate.answers.drop(answered)
            }
        }
        return observation
    }

    /**
     * 驗證呈現在交易鎖釋放之後、預備釋放之前恰好排入一次，搶先的恢復流程因呈現忙碌（預備）而停下。
     *
     * @param fixtures 受測環境。
     * @param observation 排入當下的觀察。
     */
    private suspend fun assertQueuedOnceUnderReservation(fixtures: Fixtures, observation: QueueingObservation) {
        assertEquals(listOf(true), observation.reservedAtQueueing, "The presentation must be queued while its reservation is still held.")
        assertEquals(listOf(false), observation.writingAtQueueing, "The presentation must be queued after the transaction lock is released.")
        val preemption = observation.preemptions.single()
        assertTrue(preemption.isCompleted, "The preempting resume must return at once instead of waiting.")
        assertFalse(preemption.await(), "The preempting resume must not continue the round before the presentation is queued.")
        assertEquals(listOf(listOf(true)), observation.busyAnswersDuringPreemption, "The preempting resume must stop at the reservation.")
        assertFalse(fixtures.presentationPublisher.isRoundConclusionReserved(gameId))
    }

    /** 一筆宣告途中流局的玩家命令：流局呈現在交易鎖釋放之後、預備釋放之前排入一次，同時搶先的恢復流程不接續；之後恢復照常換局。 */
    @Test
    fun `an abortive draw declaration queues its presentation before releasing the reservation`() = runTest {
        val busyGate = RoundConclusionReservationBusyGate()
        val fixtures = Fixtures(busyGate = busyGate)
        busyGate.publisher = fixtures.presentationPublisher
        val playerId = Uuid.random()
        val table = kyuushuTable(playerId)
        fixtures.gameRepo.setTableState(table)
        val openingGeneration = assertNotNull(fixtures.gameRepo.getGame(gameId)).openingGeneration
        val observation = observeQueueing(fixtures, busyGate, "publishExhaustiveDrawSettlement")

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.DeclareExhaustiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai))

        assertTrue(result.applied, "result: $result")
        assertQueuedOnceUnderReservation(fixtures, observation)
        assertEquals(listOf(FakeGamePresentationPublisher.RESERVED, FakeGamePresentationPublisher.RELEASED), fixtures.presentationPublisher.getRoundConclusionReservationEvents(gameId))
        assertEquals(listOf(openingGeneration to table.roundSerial), fixtures.resultIdentities("publishExhaustiveDrawSettlement"))
        assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))

        fixtures.presentationPublisher.onPresented = { _, _ -> }
        repeat(2) { fixtures.coordinator.resumePendingGameTransition(gameId) }
        assertEquals(table.roundSerial + 1, fixtures.gameRepo.getGame(gameId)?.tableState?.roundSerial)
        assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /**
     * AI 經自動推進宣告途中流局，平台的忙碌查詢把預備算成忙碌：宣告自己的預備不擋自己的寫入，宣告被採用、呈現排入一次、
     * 預備釋放；排入當下的恢復流程看到宣告的預備而不接續。
     */
    @Test
    fun `an automated abortive draw declaration is not held back by its own reservation`() = runTest {
        val busyGate = RoundConclusionReservationBusyGate()
        val strategy = FixedCommandStrategy(GameCommand.DeclareExhaustiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai))
        val fixtures = Fixtures(busyGate = busyGate, extraStrategies = mapOf(FIXED_STRATEGY_KEY to strategy))
        busyGate.publisher = fixtures.presentationPublisher
        val aiId = Uuid.random()
        val table = kyuushuTable(aiId)
        fixtures.gameRepo.setTableState(table, mapOf(aiId to FIXED_STRATEGY_KEY))
        val observation = observeQueueing(fixtures, busyGate, "publishExhaustiveDrawSettlement")

        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertEquals(1, strategy.calls)
        assertQueuedOnceUnderReservation(fixtures, observation)
        assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
        assertEquals(table.roundSerial + 1, fixtures.gameRepo.getGame(gameId)?.tableState?.roundSerial)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /** AI 經自動推進宣告途中流局時，同一場另有一個預備：寫入照常被拒，沒有寫入也沒有排入呈現，宣告的預備釋放。 */
    @Test
    fun `an automated abortive draw declaration is held back by another reservation of the match`() = runTest {
        val busyGate = RoundConclusionReservationBusyGate()
        val strategy = FixedCommandStrategy(GameCommand.DeclareExhaustiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai))
        val fixtures = Fixtures(busyGate = busyGate, extraStrategies = mapOf(FIXED_STRATEGY_KEY to strategy))
        busyGate.publisher = fixtures.presentationPublisher
        val aiId = Uuid.random()
        fixtures.gameRepo.setTableState(kyuushuTable(aiId), mapOf(aiId to FIXED_STRATEGY_KEY))
        val before = assertNotNull(fixtures.gameRepo.getGame(gameId))
        var other: PresentationReservation? = null
        fixtures.presentationPublisher.onReserveRoundConclusion = {
            fixtures.presentationPublisher.onReserveRoundConclusion = {}
            other = fixtures.presentationPublisher.reserveRoundConclusion(gameId, before.matchId)
        }

        fixtures.coordinator.advanceAutomatedPlayerStep(gameId)

        assertEquals(before, fixtures.gameRepo.getGame(gameId))
        assertEquals(0, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
        assertTrue(fixtures.presentationPublisher.isRoundConclusionReserved(gameId), "Only the other reservation may remain.")
        assertNotNull(other).release()
        assertFalse(fixtures.presentationPublisher.isRoundConclusionReserved(gameId))
        fixtures.assertNoSettlement()
    }

    /** 途中流局宣告的呈現排入丟出時：失敗照提交後通知的規則回報、不往外丟，預備仍釋放，恢復照常換局。 */
    @Test
    fun `a failing abortive draw presentation still releases the reservation`() = runTest {
        val fixtures = Fixtures()
        val failure = IllegalStateException("queueing failed")
        fixtures.presentationPublisher.onPublishExhaustiveDrawSettlement = { throw failure }
        val playerId = Uuid.random()
        val table = kyuushuTable(playerId)
        fixtures.gameRepo.setTableState(table)

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.DeclareExhaustiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai))

        assertTrue(result.applied, "result: $result")
        assertEquals(listOf<Exception>(failure), fixtures.gameRepo.afterReleasedFailures)
        assertEquals(0, fixtures.abortCount)
        assertFalse(fixtures.presentationPublisher.isRoundConclusionReserved(gameId))
        repeat(2) { fixtures.coordinator.resumePendingGameTransition(gameId) }
        assertEquals(table.roundSerial + 1, fixtures.gameRepo.getGame(gameId)?.tableState?.roundSerial)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /** 途中流局宣告採用之後、接續之前取消：呈現已排入一次、預備釋放；恢復照常排定換局，不再排入呈現。 */
    @Test
    fun `an abortive draw declaration cancelled after adoption keeps its single presentation`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val table = kyuushuTable(playerId)
        fixtures.gameRepo.setTableState(table)
        fixtures.interruptOnceAfterWritingRoundEndDecision()

        assertFailsWith<CancellationException> {
            fixtures.coordinator.dispatch(gameId, playerId, GameCommand.DeclareExhaustiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai))
        }

        val declared = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(PendingGameTransition.BeginRoundEndDecision(declared.decisionRevision), declared.pendingTransition)
        assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
        assertEquals(listOf(FakeGamePresentationPublisher.RESERVED, FakeGamePresentationPublisher.RELEASED), fixtures.presentationPublisher.getRoundConclusionReservationEvents(gameId))

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.getGame(gameId)?.pendingTransition)
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertEquals(table.roundSerial + 1, fixtures.gameRepo.getGame(gameId)?.tableState?.roundSerial)
        assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /**
     * 強制結束本局的接續：
     *
     * - 結算呈現在交易鎖釋放之後、預備釋放之前排入一次，同時搶先的恢復流程不接續。
     * - 在待開局末選擇、選擇開著與待換局時各重新載入一次，恢復照常接續；選擇確認後換局，下一局的本場數是寫出的 0。
     * - 本局結算與本局完成的事件各一次，都是特殊結果、強制結束本局的結果 ID。
     */
    @Test
    fun `a forced round end continues through the round end decision across reloads`() = runTest {
        val busyGate = RoundConclusionReservationBusyGate()
        val resolvers = RuleDecisionResolverRegistry().apply { register(TimedConfirmationResolver(setOf(RuleDecisionTiming.ROUND_END))) }
        val fixtures = Fixtures(busyGate = busyGate, ruleDecisionResolvers = resolvers)
        busyGate.publisher = fixtures.presentationPublisher
        val playerId = Uuid.random()
        val table = kyuushuTable(playerId).let { it.copy(comboCount = 2, players = it.players.map { player -> player.copy(score = 25_000) }) }
        fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)), matchSeed = testMatchSeed(0)))
        val observation = observeQueueing(fixtures, busyGate, "publishExhaustiveDrawSettlement")
        val read = assertNotNull(fixtures.gameRepo.getGame(gameId))

        assertEquals(
            expected = ForcedRoundEndResult.Ended,
            actual = fixtures.forceEndRoundUseCase(resolvers, busyGate)(read, fixtures.gameRepo.loadGeneration(), mapOf("combo" to ForcedRoundEndValue.WholeNumber(0))),
        )

        assertQueuedOnceUnderReservation(fixtures, observation)
        assertIs<PendingGameTransition.BeginRoundEndDecision>(fixtures.gameRepo.getGame(gameId)?.pendingTransition)
        fixtures.gameRepo.reload()
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        val waiting = assertNotNull(fixtures.gameRepo.getGame(gameId))
        val window = assertNotNull(waiting.pendingRuleDecision)
        assertEquals(RuleDecisionTiming.ROUND_END, window.timing)
        assertEquals(PendingGameTransition.AdvanceRound, waiting.pendingTransition)
        fixtures.gameRepo.reload()
        assertIs<Outcome.Success<Unit>>(
            value = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.SubmitRuleDecision(window.id, RuleDecisionSubmission.Confirmed)).outcome,
        )
        assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.getGame(gameId)?.pendingTransition)
        fixtures.gameRepo.reload()
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))

        val next = assertNotNull(fixtures.gameRepo.getGame(gameId)).tableState
        assertEquals(table.roundSerial + 1, next.roundSerial)
        assertEquals(table.players[1].id, next.dealerPlayerId)
        assertEquals(0, next.comboCount)
        assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
        assertEquals(listOf(RoundConclusion.ForcedEnd.OUTCOME_ID), fixtures.settledEvents().map { it.outcomeId })
        fixtures.assertSingleSettlement(RoundSettlementKind.SPECIAL)
        val completed = fixtures.gameRepo.committedFacts.flatMap(GameEventProjector(fixtures.moduleRegistry)::project).filterIsInstance<RoundCompletedEvent>().single()
        assertEquals(RoundCompletionKind.SPECIAL, completed.classification)
        assertEquals(RoundConclusion.ForcedEnd.OUTCOME_ID, completed.outcomeId)
    }

    /** 摸牌時牌山已摸完、記下待處理的牌山摸完之後才下的強制結束被拒絕；牌山摸完照常以一般流局結算一次。 */
    @Test
    fun `a recorded wall exhaustion wins over a later forced round end`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
        val forceEnd = fixtures.forceEndRoundUseCase()
        val results = mutableListOf<ForcedRoundEndResult>()
        var attempted = false
        val seen = mutableListOf<PendingGameTransition?>()
        fixtures.gameRepo.beforeWrite = {
            val current = fixtures.gameRepo.peekGame(gameId)
            seen += current?.pendingTransition
            if (!attempted && current?.pendingTransition is PendingGameTransition.ResolveExhaustedWall) {
                attempted = true
                results += forceEnd(current, fixtures.gameRepo.loadGeneration(), emptyMap())
            }
        }

        assertWallExhausted(fixtures, gameId) { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome }
        fixtures.gameRepo.beforeWrite = null

        assertIs<ForcedRoundEndResult.Rejected>(results.singleOrNull(), seen.toString())
        assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /** AI 還在決定要打哪張牌時本局被強制結束：AI 的決定不套用，本局維持強制結束，也不中止這一場。 */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `an ai decision captured before a forced round end does not apply`() = runTest {
        val strategy = GatedStrategy()
        val fixtures = Fixtures(extraStrategies = mapOf(GATED_STRATEGY_KEY to strategy))
        fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = GATED_STRATEGY_KEY)
        val step = async { fixtures.coordinator.advanceAutomatedPlayerStep(gameId) }
        runCurrent()
        val read = assertNotNull(fixtures.gameRepo.getGame(gameId))

        assertEquals(ForcedRoundEndResult.Ended, fixtures.forceEndRoundUseCase()(read, fixtures.gameRepo.loadGeneration(), emptyMap()))
        val ended = fixtures.gameRepo.getGame(gameId)
        strategy.release.complete(Unit)

        assertFalse(step.await())
        assertEquals(1, strategy.calls)
        assertEquals(ended, fixtures.gameRepo.getGame(gameId))
        assertEquals(TurnPhase.RoundOver(RoundConclusion.ForcedEnd), ended?.tableState?.turnPhase)
        assertEquals(0, fixtures.abortCount)
    }

    /** 牌山摸完的一般流局結算：流局呈現在交易鎖釋放之後、預備釋放之前排入一次，同時搶先的恢復流程不接續。 */
    @Test
    fun `an exhaustive draw settlement queues its presentation before releasing the reservation`() = runTest {
        val busyGate = RoundConclusionReservationBusyGate()
        val fixtures = Fixtures(busyGate = busyGate)
        busyGate.publisher = fixtures.presentationPublisher
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
        val observation = observeQueueing(fixtures, busyGate, "publishExhaustiveDrawSettlement")

        assertWallExhausted(fixtures, gameId) { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome }

        assertQueuedOnceUnderReservation(fixtures, observation)
        assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
        assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.getGame(gameId)?.pendingTransition)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /** 反應完成後成立的特殊結果：結算呈現在交易鎖釋放之後、預備釋放之前排入一次，同時搶先的恢復流程不接續。 */
    @Test
    fun `a special outcome queues its settlement before releasing the reservation`() = runTest {
        val playerId = Uuid.random()
        val busyGate = RoundConclusionReservationBusyGate()
        val fixtures = Fixtures(busyGate = busyGate, postReactionResolvers = winEquivalentOutcomeResolvers(playerId))
        busyGate.publisher = fixtures.presentationPublisher
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
        val observation = observeQueueing(fixtures, busyGate, "publishWinSettlement")

        fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw)

        assertQueuedOnceUnderReservation(fixtures, observation)
        assertEquals(1, fixtures.resultIdentities("publishWinSettlement").size)
        assertNotNull(fixtures.gameRepo.getGame(gameId)?.roundCompletion)
    }

    /** 結束本局的和牌：和牌呈現在交易鎖釋放之後、預備釋放之前排入一次，同時搶先的恢復流程不接續。 */
    @Test
    fun `a round ending win queues its presentation before releasing the reservation`() = runTest {
        val busyGate = RoundConclusionReservationBusyGate()
        val fixtures = Fixtures(busyGate = busyGate)
        busyGate.publisher = fixtures.presentationPublisher
        val winnerId = Uuid.random()
        val table = daisangenTsumoTable(winnerId)
        val game = Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0))
        fixtures.gameRepo.setGame(game)
        val observation = observeQueueing(fixtures, busyGate, "publishWinPresentation")

        val result = fixtures.coordinator.dispatch(gameId, winnerId, GameCommand.Tsumo)

        assertTrue(result.applied, "result: $result")
        assertQueuedOnceUnderReservation(fixtures, observation)
        assertEquals(listOf(game.openingGeneration to table.roundSerial), fixtures.resultIdentities("publishWinPresentation"))
        fixtures.assertSingleSettlement(RoundSettlementKind.WIN)
    }

    /**
     * 換局的開局呈現在換局寫入的交易鎖釋放之後、開局預備釋放之前排入，排在前一局的流局呈現之後；開局預備在發牌排入之後才釋放。
     */
    @Test
    fun `the next round opening is queued after the draw presentation and before its reservation is released`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val table = kyuushuTable(playerId)
        fixtures.gameRepo.setTableState(table)
        val openingReservationAtDeal = mutableListOf<List<String>>()
        val writingAtDeal = mutableListOf<Boolean>()
        fixtures.presentationPublisher.onPresented = { operation, presentedGameId ->
            if (operation == "publishInitialDeal" && presentedGameId == gameId) {
                openingReservationAtDeal += fixtures.presentationPublisher.getOpeningReservationEvents(gameId)
                writingAtDeal += fixtures.gameRepo.isWriting
            }
        }

        val result = fixtures.coordinator.dispatchThenDrive(gameId, playerId, GameCommand.DeclareExhaustiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertEquals(listOf(listOf(FakeGamePresentationPublisher.RESERVED)), openingReservationAtDeal)
        assertEquals(listOf(false), writingAtDeal)
        assertEquals(listOf(FakeGamePresentationPublisher.RESERVED, FakeGamePresentationPublisher.RELEASED_AFTER_DEAL), fixtures.presentationPublisher.getOpeningReservationEvents(gameId))
        val operations = fixtures.presentationPublisher.getPresentedMatches(gameId).map { it.operation }
        assertEquals(1, operations.count { it == "publishExhaustiveDrawSettlement" })
        assertEquals(1, operations.count { it == "publishInitialDeal" })
        assertTrue(operations.indexOf("publishExhaustiveDrawSettlement") < operations.indexOf("reserveOpening"), "operations: $operations")
        assertEquals(listOf(table.roundSerial + 1), fixtures.resultIdentities("publishInitialDeal").map { it.second })
    }

    /** 特殊結果的寫入採用之後、返回之前中斷：結算呈現已排入一次，恢復接續時不再排入。 */
    @Test
    fun `a special outcome interrupted before its write returns keeps its single settlement presentation`() = runTest {
        val playerId = Uuid.random()
        val fixtures = Fixtures(postReactionResolvers = winEquivalentOutcomeResolvers(playerId))
        val table = exhaustedWallTable(playerId)
        fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
        fixtures.interruptOnceAfterWriting { it?.pendingTransition is PendingGameTransition.BeginRoundEndDecision }

        assertFailsWith<CancellationException> { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw) }

        assertEquals(1, fixtures.resultIdentities("publishWinSettlement").size)
        repeat(2) { fixtures.coordinator.resumePendingGameTransition(gameId) }
        assertEquals(table.roundSerial + 1, fixtures.gameRepo.getGame(gameId)?.tableState?.roundSerial)
        assertEquals(1, fixtures.resultIdentities("publishWinSettlement").size)
    }

    /** 結束本局的和牌補摘要的寫入採用之後、返回之前中斷：和牌呈現已排入一次，恢復接續時不再排入。 */
    @Test
    fun `a concluded win interrupted before its write returns keeps its single presentation`() = runTest {
        val fixtures = Fixtures()
        val winnerId = Uuid.random()
        val table = daisangenTsumoTable(winnerId)
        fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
        fixtures.interruptOnceAfterWritingRoundEndDecision()

        assertFailsWith<CancellationException> { fixtures.coordinator.dispatch(gameId, winnerId, GameCommand.Tsumo) }

        assertEquals(1, fixtures.resultIdentities("publishWinPresentation").size)
        repeat(2) { fixtures.coordinator.resumePendingGameTransition(gameId) }
        assertEquals(table.roundSerial + 1, fixtures.gameRepo.getGame(gameId)?.tableState?.roundSerial)
        assertEquals(1, fixtures.resultIdentities("publishWinPresentation").size)
        fixtures.assertSingleSettlement(RoundSettlementKind.WIN)
    }

    /** 命令結束本局的流局由一般流程補摘要，那筆寫入採用之後、返回之前中斷：流局呈現已排入一次，恢復接續時不再排入。 */
    @Test
    fun `a concluded draw interrupted before its write returns keeps its single presentation`() = runTest {
        val handler = scriptedHandler { context, gameId, playerId ->
            context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction)) { game ->
                Outcome.Success(game.tableState.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi))))
            }
            Outcome.Success(Unit)
        }
        val fixtures = Fixtures(extraCommandHandlers = { registry -> registry.register(definition = handler) })
        val playerId = Uuid.random()
        val table = exhaustedWallTable(playerId)
        fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
        fixtures.interruptOnceAfterWritingRoundEndDecision()

        assertFailsWith<CancellationException> { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand)) }

        assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
        repeat(2) { fixtures.coordinator.resumePendingGameTransition(gameId) }
        assertEquals(table.roundSerial + 1, fixtures.gameRepo.getGame(gameId)?.tableState?.roundSerial)
        assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /** 換局的寫入採用之後、返回之前中斷：開局呈現已排入一次、開局預備在發牌之後釋放，之後的恢復不再開局。 */
    @Test
    fun `a next round opening interrupted before its write returns keeps its single opening`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val table = kyuushuTable(playerId)
        fixtures.gameRepo.setTableState(table)
        fixtures.interruptOnceAfterWriting { (it?.tableState?.roundSerial ?: 0) > table.roundSerial }

        assertFailsWith<CancellationException> {
            fixtures.coordinator.dispatchThenDrive(gameId, playerId, GameCommand.DeclareExhaustiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai))
        }

        assertEquals(listOf(table.roundSerial + 1), fixtures.resultIdentities("publishInitialDeal").map { it.second })
        assertEquals(listOf(FakeGamePresentationPublisher.RESERVED, FakeGamePresentationPublisher.RELEASED_AFTER_DEAL), fixtures.presentationPublisher.getOpeningReservationEvents(gameId))
        fixtures.coordinator.resumePendingGameTransition(gameId)
        assertEquals(table.roundSerial + 1, fixtures.gameRepo.getGame(gameId)?.tableState?.roundSerial)
        assertEquals(1, fixtures.resultIdentities("publishInitialDeal").size)
    }

    /** 一般流局結算的呈現帶結算提交的對局的開局世代與局。 */
    @Test
    fun `the draw settlement presentation carries the settled opening and round`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val table = exhaustedWallTable(playerId).copy(roundSerial = 3)
        fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), openingGeneration = 2L))

        assertWallExhausted(fixtures, gameId) { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome }

        assertEquals(listOf(2L to 3), fixtures.resultIdentities("publishExhaustiveDrawSettlement"))
        assertNotNull(fixtures.presentationPublisher.getPublishedExhaustiveDrawSettlement(gameId))
    }

    /** 命令結束本局的流局，呈現帶那筆寫入的對局的開局世代與局。 */
    @Test
    fun `a concluding draw command presents the committed opening and round`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val table = kyuushuTable(playerId).copy(roundSerial = 4)
        fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), openingGeneration = 1L))

        fixtures.coordinator.dispatch(gameId, playerId, GameCommand.DeclareExhaustiveDraw(RiichiExhaustiveDrawReason.KyuushuKyuuhai))

        assertEquals(listOf(1L to 4), fixtures.resultIdentities("publishExhaustiveDrawSettlement"))
        assertNotNull(fixtures.presentationPublisher.getPublishedExhaustiveDrawSettlement(gameId))
    }

    /** 恢復排定的一般流局結算時，呈現帶結算的那一局的開局世代與局。 */
    @Test
    fun `a resumed draw settlement presents the settled opening and round`() = runTest {
        val fixtures = Fixtures()
        val table = exhaustedWallTable(Uuid.random()).copy(roundSerial = 7)
        fixtures.gameRepo.setGame(
            game = Game(
                tableState = table,
                flowConfig = GameFlowConfig(),
                matchSeed = testMatchSeed(0),
                pendingTransition = PendingGameTransition.SettleExhaustiveDraw,
                openingGeneration = 3L,
            ),
        )

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))

        assertEquals(listOf(3L to 7), fixtures.resultIdentities("publishExhaustiveDrawSettlement"))
        assertNotNull(fixtures.presentationPublisher.getPublishedExhaustiveDrawSettlement(gameId))
    }

    /** 一般流程中途流局（例如日麻的四風連打）由本局收尾補上摘要時，呈現帶流局那一局，不是換局之後的下一局。 */
    @Test
    fun `an abortive draw concluded by the round follow-up presents the round it ended`() = runTest {
        val fixtures = Fixtures()
        val p1Id = Uuid.random()
        val p2Id = Uuid.random()
        val p2LastDrawn = FakeIdentifiedTileFactory.create(Tile.Honor.East)
        val p1 = FakeMahjongPlayerFactory.create(
            id = p1Id,
            initialSeat = Wind.EAST,
            discardPile = FakeDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.East)),
        )
        val p2 = FakeMahjongPlayerFactory.create(
            id = p2Id,
            initialSeat = Wind.SOUTH,
            hand = Hand(lastDrawn = p2LastDrawn),
            components = riichiDeclarationComponents(),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(p1, p2),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            currentPlayerIndex = 1,
        ).copy(roundSerial = 5)
        fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), openingGeneration = 4L))

        val result = fixtures.coordinator.dispatchThenDrive(gameId, p2Id, GameCommand.Discard(p2LastDrawn.id))

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertTrue(checkNotNull(fixtures.gameRepo.getTableState(gameId)).roundSerial > 5, "The next round must have started.")
        assertEquals(listOf(4L to 5), fixtures.resultIdentities("publishExhaustiveDrawSettlement"))
    }

    /** 結束本局的和牌，呈現帶和牌那一局，不是換局之後的下一局。 */
    @Test
    fun `a round ending win presents the round it ended`() = runTest {
        val fixtures = Fixtures()
        val winnerId = Uuid.random()
        val table = daisangenTsumoTable(winnerId).copy(roundSerial = 2)
        fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), openingGeneration = 5L))

        val result = fixtures.coordinator.dispatchThenDrive(gameId, winnerId, GameCommand.Tsumo)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertTrue(checkNotNull(fixtures.gameRepo.getTableState(gameId)).roundSerial > 2, "The next round must have started.")
        assertEquals(listOf(5L to 2), fixtures.resultIdentities("publishWinPresentation"))
    }

    /** 反應完成後成立的胡牌等價特殊結果，結算呈現帶判定提交的對局的開局世代與局。 */
    @Test
    fun `a special outcome settlement carries the committed opening and round`() = runTest {
        val playerId = Uuid.random()
        val fixtures = Fixtures(postReactionResolvers = winEquivalentOutcomeResolvers(playerId))
        val table = exhaustedWallTable(playerId).copy(roundSerial = 6)
        fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), openingGeneration = 3L))

        fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw)

        assertEquals(listOf(3L to 6), fixtures.resultIdentities("publishWinSettlement"))
    }

    /** 本局先有人胡牌、最後以等同胡牌的特殊結果結束時，較早的胡牌結算依序排在特殊結果之前，編號接續，排行從本局開始合計。 */
    @Test
    fun `a special outcome after an earlier win lists the earlier win first`() = runTest {
        val playerId = Uuid.random()
        val fixtures = Fixtures(postReactionResolvers = winEquivalentOutcomeResolvers(playerId))
        val table = exhaustedWallTable(playerId)
        val earlier = testWinSettlement(table, RiichiRuleModuleIds.RIICHI, outcomeId = "test:earlier_win")
        fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), deferredWinSettlements = listOf(earlier)))

        fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw)

        val published = fixtures.presentationPublisher.getPublishedWinSettlements(gameId).single()
        assertEquals(listOf("test:earlier_win"), published.earlierWinSettlements.map { it.outcomeId })
        assertEquals("test:win_equivalent", published.request.outcomeId)
        assertEquals(earlier.winners.size + 1, published.request.firstWinnerPosition)
    }

    /** 本局繼續的和牌，呈現帶這一局目前的開局世代與局。 */
    @Test
    fun `a continuing win presents the current opening and round`() = runTest {
        val fixtures = runContinuingWinTsumo(
            winnerId = Uuid.random(),
            otherId = Uuid.random(),
            winningTile = FakeIdentifiedTileFactory.create(Tile.Honor.Red),
            settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
        )

        val game = checkNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(listOf(game.openingGeneration to game.tableState.roundSerial), fixtures.resultIdentities("publishWinPresentation"))
    }

    /** 榮和時提示解析失敗（解析丟錯，或回傳的清單讀取時丟錯）仍發布和牌演出，沒有提示，身分與結算內容不變。 */
    @Test
    fun `a ron whose cue resolution fails still presents the committed win without cues`() = runTest {
        val discarderId = Uuid.random()
        val respondentId = Uuid.random()
        val table = discardReactionTable(discarderId, respondentId, ronReadyHand()).copy(roundSerial = 2)
        val reaction = checkNotNull(table.pendingReaction)
        val command = GameCommand.RespondToDiscard(GameAction.Ron(reaction.tileId), reaction.id)

        assertCueFailuresStillPresent(table, respondentId, command)
    }

    /** 搶槓時提示解析失敗（解析丟錯，或回傳的清單讀取時丟錯）仍發布和牌演出，沒有提示，身分與結算內容不變。 */
    @Test
    fun `a robbed kan whose cue resolution fails still presents the committed win without cues`() = runTest {
        val declarerId = Uuid.random()
        val robberId = Uuid.random()
        val table = chankanTable(declarerId, robberId, emptyList(), ronReadyHand()).copy(roundSerial = 2)
        val pending = checkNotNull(table.pendingRobbingReaction)
        val command = GameCommand.RespondToRobbing(GameAction.Ron(pending.robbedTile.id), pending.id)

        assertCueFailuresStillPresent(table, robberId, command)
    }

    /**
     * 分別以「解析丟錯」與「回傳的清單讀取時丟錯」的提示解析跑 [command]：故障剛好觸發一次，發布端收到一次和牌演出，
     * 提示為空、開局世代與局等於提交的那一局，贏家、結果與各家分數變化等於這次提交的本局結算。
     *
     * @param table 開始時的桌況。
     * @param playerId 送出 [command] 的玩家。
     * @param command 讓本局以和牌結束的命令。
     */
    private suspend fun assertCueFailuresStillPresent(table: TableState, playerId: Uuid, command: GameCommand) {
        val openingGeneration = 4L
        var resolverFailures = 0
        var listFailures = 0
        val failingList = object : AbstractList<String>() {
            override val size: Int
                get() {
                    listFailures++
                    error("list failed")
                }

            override fun get(index: Int): String {
                listFailures++
                error("list failed")
            }
        }
        val resolvers = listOf(
            WinCelebrationCueResolver {
                resolverFailures++
                error("resolver failed")
            },
            WinCelebrationCueResolver { failingList },
        )
        resolvers.forEachIndexed { index, resolver ->
            resolverFailures = 0
            listFailures = 0
            val registry = WinCelebrationCueResolverRegistryImpl(ExtensionFailurePolicy.Default, WinCelebrationCueFailureReporter.NONE).apply {
                register(WinCelebrationCueResolverDefinition(ruleModuleId = RiichiRuleModuleIds.RIICHI, resolver = resolver))
                freeze()
            }
            val fixtures = Fixtures(winCelebrationCueResolverRegistry = registry)
            fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), openingGeneration = openingGeneration))

            val result = fixtures.coordinator.dispatchThenDrive(gameId, playerId, command)

            assertTrue(result is Outcome.Success, "Expected Success but got $result")
            assertEquals(if (index == 0) 1 to 0 else 0 to 1, resolverFailures to listFailures, "The armed fault must run exactly once.")
            val published = fixtures.presentationPublisher.getPublishedWinPresentations(gameId).single()
            assertTrue(published.celebration.winners.all { it.cueIds.isEmpty() })
            assertEquals(listOf(openingGeneration to 2), fixtures.resultIdentities("publishWinPresentation"))
            val committed = fixtures.settledEvents().single()
            assertEquals(committed.outcomeId, published.settlement.outcomeId)
            assertEquals(committed.beneficiaryPlayerIds, published.settlement.winners.map { it.playerId }.toSet())
            assertEquals(committed.beneficiaryPlayerIds, published.winnerPlayerIds)
            assertEquals(
                expected = committed.beneficiaryPlayerIds,
                actual = published.celebration.winners.map { table.players[it.seatIndex].id }.toSet(),
                message = "The celebration must still name the committed winners.",
            )
            assertEquals(
                expected = committed.players.associate { it.playerId to (it.previousScore to it.currentScore) },
                actual = published.settlement.ranking.players.associate { it.playerId to (it.previousScore to it.currentScore) },
            )
        }
    }

    /**
     * 東家輪到自己、摸到紅中可自摸大三元的四人桌，東風戰。
     *
     * @param winnerId 東家。
     * @return 桌況。
     */
    private fun daisangenTsumoTable(winnerId: Uuid): TableState {
        val winner = FakeMahjongPlayerFactory.create(
            id = winnerId,
            initialSeat = Wind.EAST,
            hand = Hand(tiles = daisangenTiles.map { FakeIdentifiedTileFactory.create(it) }, lastDrawn = FakeIdentifiedTileFactory.create(Tile.Honor.Red)),
            discardPile = FakeDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        ).copy(score = 25000)
        val others = listOf(Wind.SOUTH, Wind.WEST, Wind.NORTH).map { wind ->
            FakeMahjongPlayerFactory.create(initialSeat = wind, components = riichiDeclarationComponents()).copy(score = 25000)
        }
        return FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(winner) + others,
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            currentPlayerIndex = 0,
        )
    }

    /**
     * 只有一個解析器的特殊結果註冊中心：反應完成後一律成立和牌等價、[playerId] 受益、不變動點數的結果。
     *
     * @param playerId 受益的玩家。
     * @return 已凍結的註冊中心。
     */
    private fun winEquivalentOutcomeResolvers(playerId: Uuid): PostReactionRoundOutcomeResolverRegistry = PostReactionRoundOutcomeResolverRegistry().apply {
        register(
            resolver = object : PostReactionRoundOutcomeResolver {
                override val id: String = "test:win_equivalent_outcome"
                override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI
                override val priority: Int = 0

                override fun resolve(tableState: TableState, ruleModule: MahjongRuleModule<*>): ResolvedRoundOutcome = ResolvedRoundOutcome(
                    id = "test:win_equivalent",
                    settledTableState = tableState,
                    beneficiaryPlayerIds = setOf(playerId),
                    scoreDeltas = tableState.players.associate { it.id to 0 },
                    transitionDirective = RoundTransitionDirective.PassToNextSeat,
                    presentationClassification = RoundOutcomePresentationClassification.WIN_EQUIVALENT,
                )
            },
        )
        freeze()
    }

    /**
     * 讀取場地收到的某一種結果呈現所帶的開局世代與局。
     *
     * @param operation 呈現方法名稱。
     * @return 依呼叫順序排列的開局世代與局。
     */
    private fun Fixtures.resultIdentities(operation: String): List<Pair<Long, Int?>> = presentationPublisher.getPresentedOpenings(gameId)
        .filter { it.operation == operation }
        .map { it.openingGeneration to it.roundSerial }

    /**
     * 把場地換成新的一場：換掉場次，並讓 [aiPlayerId] 改由 AI 操控。
     *
     * @param aiPlayerId 新的一場由 AI 操控的玩家。
     */
    private fun FakeGameRepository.replaceWithNewMatch(aiPlayerId: Uuid) {
        val current = checkNotNull(peekGame(gameId))
        setGame(current.copy(matchId = Uuid.random(), aiPlayerStrategyKeys = mapOf(aiPlayerId to "test:replacement")))
    }

    /**
     * 確認流局呈現只發布一次，帶 [matchId]，且沒有玩家被標成 AI。
     *
     * @param fixtures 測試環境。
     * @param matchId 流局所屬的場次。
     */
    private fun assertDrawPresentedFor(fixtures: Fixtures, matchId: Uuid) {
        val presented = fixtures.presentationPublisher.getPresentedMatches(gameId).filter { it.operation == "publishExhaustiveDrawSettlement" }
        assertEquals(listOf(matchId), presented.map { it.matchId })
        val published = assertNotNull(fixtures.presentationPublisher.getPublishedExhaustiveDrawSettlement(gameId))
        assertTrue(published.players.none { it.ranking.isAi })
    }

    /** 驗證判定特殊結果之後、排定一般流局結算之前局面已改變、牌山摸完的意圖已不在時，不排定也不結算，並釋放結算呈現的預備。 */
    @Test
    fun `a change between the special outcome check and scheduling stops the draw settlement`() = runTest {
        var settlementCalls = 0
        val fixtures = Fixtures(ruleModuleDecorator = countingExhaustiveDraw { settlementCalls++ })
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
        var updates = 0
        var changed: Game? = null
        fixtures.gameRepo.afterUpdateGame = {
            updates++
            // 第一筆是記錄牌山摸完的摸牌，第二筆是沒有特殊結果的判定。
            if (updates == 2) {
                val current = checkNotNull(fixtures.gameRepo.getGame(gameId))
                changed = current.copy(pendingTransition = null, decisionRevision = current.decisionRevision + 1).also(fixtures.gameRepo::setGame)
            }
        }

        assertWallExhausted(fixtures, gameId) { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome }

        assertEquals(checkNotNull(changed), fixtures.gameRepo.getGame(gameId))
        assertEquals(0, settlementCalls)
        assertFalse(fixtures.presentationPublisher.isRoundConclusionReserved(gameId))
    }

    /**
     * 判定沒有特殊結果之後、排定一般流局結算之前，由命令與接續以外的工作寫入：
     *
     * - 改變決策內容的一般寫入被登記拒絕，對局不變。
     * - 只改計時的寫入讓版本前進，意圖、實例與決策修訂不變。
     *
     * 兩種情況放開接續之後，命令照常回報牌山摸完、完成接續，只結算一次。
     */
    @Test
    fun `writes between the special outcome check and scheduling keep the wall exhaustion`() = runTest {
        for (decisionChanging in listOf(true, false)) {
            val fixtures = Fixtures()
            val playerId = Uuid.random()
            val before = Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0))
            fixtures.gameRepo.setGame(before)
            val reached = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            fixtures.gameRepo.afterFollowUpUpdate {
                reached.complete(Unit)
                release.await()
            }
            val command = async { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw) }
            reached.await()
            val recorded = assertNotNull(fixtures.coordinator.readGame(gameId))
            val intent = assertIs<PendingGameTransition.ResolveExhaustedWall>(recorded.game.pendingTransition)

            if (decisionChanging) {
                val rejected = runCatching { fixtures.gameRepo.updateGame(gameId) { game -> game!!.copy(tableState = game.tableState.copy(currentPlayerIndex = 1)) to Unit } }
                assertTrue(rejected.isFailure, "The registration should reject the decision changing write.")
                val unchanged = assertNotNull(fixtures.coordinator.readGame(gameId))
                assertEquals(recorded.version, unchanged.version, "The rejected write should commit nothing.")
                assertEquals(recorded.game, unchanged.game)
            } else {
                fixtures.gameRepo.updateGame(gameId) { game -> game!!.copy(remainingReserveByPlayerId = game.remainingReserveByPlayerId.mapValues { it.value + 3.seconds }) to Unit }
                val timed = assertNotNull(fixtures.coordinator.readGame(gameId))
                assertNotEquals(recorded.version, timed.version)
                assertEquals(intent, timed.game.pendingTransition)
                assertEquals(recorded.game.decisionRevision, timed.game.decisionRevision)
            }
            release.complete(Unit)

            val result = command.await()
            assertEquals(Outcome.Error(GameError.WallExhausted(gameId, RoundDecisionBasis.of(before))), result.outcome, "decision changing: $decisionChanging")
            assertEquals(CommandFollowUp.Completed, result.followUp, "decision changing: $decisionChanging")
            fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
        }
    }

    /** 驗證 AI 摸牌摸完牌山後、排定一般流局結算之前局面已改變、牌山摸完的意圖已不在時，這一步停止，不排定也不結算。 */
    @Test
    fun `an ai draw whose wall exhaustion is overtaken before scheduling stops the step`() = runTest {
        var settlementCalls = 0
        val fixtures = Fixtures(ruleModuleDecorator = countingExhaustiveDraw { settlementCalls++ })
        val aiId = Uuid.random()
        val ai = FakeMahjongPlayerFactory.create(id = aiId, initialSeat = Wind.EAST, components = riichiDeclarationComponents())
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(ai, FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            tileWall = TileWall(emptyList()),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table, mapOf(aiId to RandomAiStrategy.KEY))
        var drawn = false
        var changed: Game? = null
        fixtures.gameRepo.afterUpdateGame = {
            // 條件比對內的寫入是記錄牌山摸完的摸牌，緊接著的下一筆是沒有特殊結果的判定。
            when {
                currentCoroutineContext()[ExpectedGameScope] != null -> drawn = true
                drawn && changed == null -> {
                    val current = checkNotNull(fixtures.gameRepo.getGame(gameId))
                    changed = current.copy(pendingTransition = null, decisionRevision = current.decisionRevision + 1).also(fixtures.gameRepo::setGame)
                }
            }
        }

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertEquals(checkNotNull(changed), fixtures.gameRepo.getGame(gameId))
        assertEquals(0, settlementCalls)
        assertEquals(0, fixtures.abortCount)
    }

    /** 驗證反應完成後的規則專屬結果解析失敗時，以回報時的局面中止這一場，命令保留牌山摸完的回報，銜接回報中止。 */
    @Test
    fun `a failing special outcome resolver aborts the match`() = runTest {
        val resolvers = PostReactionRoundOutcomeResolverRegistry().apply {
            register(
                resolver = object : PostReactionRoundOutcomeResolver {
                    override val id: String = "test:failing_outcome"
                    override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI
                    override val priority: Int = 0

                    override fun resolve(tableState: TableState, ruleModule: MahjongRuleModule<*>): ResolvedRoundOutcome = error("test special outcome failure")
                },
            )
            freeze()
        }
        val fixtures = Fixtures(postReactionResolvers = resolvers)
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw)

        assertIs<GameError.WallExhausted>(assertIs<Outcome.Error<GameError>>(result.outcome).error)
        assertEquals(CommandFollowUp.Aborted(GameAbortReasonIds.RULE_EXECUTION_FAILED), result.followUp)
        assertEquals(GameAbortReasonIds.RULE_EXECUTION_FAILED, fixtures.abortReason)
    }

    /** 驗證牌山摸完的回報已不是目前的局面時，真人命令保留回饋，但不排定或結算流局。 */
    @Test
    fun `a stale wall exhaustion keeps the feedback for a player without settling`() = runTest {
        val fixtures = Fixtures(
            extraCommandHandlers = { registry ->
                registry.register(definition = reportingHandler { game -> GameError.WallExhausted(gameId, game.wallExhausted.basis.let { it.copy(decisionRevision = it.decisionRevision - 1) }) })
            },
        )
        val playerId = Uuid.random()
        val game = Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0), decisionRevision = 4L)
        fixtures.gameRepo.setGame(game)
        val stale = RoundDecisionBasis.of(game).copy(decisionRevision = 3L)

        assertEquals(Outcome.Error(GameError.WallExhausted(gameId, stale)), fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ReportingCommand)).outcome)

        assertEquals(game, fixtures.gameRepo.getGame(gameId))
        assertEquals(0, fixtures.abortCount)
    }

    /** 驗證 AI 命令回報的牌山摸完已不是目前的局面時，這一步視為過期：不改試後備命令、不中止，也不結算。 */
    @Test
    fun `a stale wall exhaustion from an ai command stops the step`() = runTest {
        val strategy = FixedCommandStrategy(GameCommand.Extension(ReportingCommand))
        val fixtures = Fixtures(
            extraStrategies = mapOf(FIXED_STRATEGY_KEY to strategy),
            extraCommandHandlers = { registry ->
                registry.register(definition = reportingHandler { game -> GameError.WallExhausted(gameId, game.wallExhausted.basis.let { it.copy(decisionRevision = it.decisionRevision - 1) }) })
            },
        )
        val seeded = fixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = FIXED_STRATEGY_KEY)

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertEquals(seeded, fixtures.gameRepo.getGame(gameId))
        assertEquals(0, fixtures.abortCount)
        assertEquals(1, strategy.calls)
    }

    /**
     * 驗證排定一般流局結算之後、立即結算之前局面已換成別的開局時，真人命令只保留牌山摸完的回饋：
     * 不結算、釋放結算呈現的預備；牌山摸完已記錄，計時照已採用的寫入依最新桌況校正一次。
     */
    @Test
    fun `a draw settlement overtaken right after scheduling keeps the feedback for a player`() = runTest {
        var settlementCalls = 0
        val gate = CountingBusyGate()
        val fixtures = Fixtures(ruleModuleDecorator = countingExhaustiveDraw { settlementCalls++ }, busyGate = gate)
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
        val changed = fixtures.overtakeScheduledDrawSettlement()
        var checksAtChange = -1
        fixtures.gameRepo.afterUpdateGame.let { overtake ->
            fixtures.gameRepo.afterUpdateGame = {
                overtake?.invoke()
                if (checksAtChange < 0 && changed.value != null) checksAtChange = gate.busyChecks
            }
        }

        assertWallExhausted(fixtures, gameId) { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome }

        assertEquals(checkNotNull(changed.value), fixtures.gameRepo.getGame(gameId))
        assertEquals(0, settlementCalls)
        assertEquals(0, fixtures.abortCount)
        assertFalse(fixtures.presentationPublisher.isRoundConclusionReserved(gameId))
        assertEquals(checksAtChange + RECONCILE_CHECKS, gate.busyChecks, "One timer reconcile should follow.")
    }

    /**
     * 驗證命令回報牌山摸完之後，銜接中止這一場時，命令保留牌山摸完的回報，中止記在銜接：
     *
     * - 排定一般流局結算的寫入違反規則契約。
     * - 本局結算後的規則選擇開窗時規則程式失敗。
     */
    @Test
    fun `a follow up abort keeps the command result`() = runTest {
        val thrown = Fixtures()
        val playerId = Uuid.random()
        thrown.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
        thrown.gameRepo.afterUpdateGame = {
            if (thrown.gameRepo.peekGame(gameId)?.pendingTransition == PendingGameTransition.SettleExhaustiveDraw) {
                thrown.gameRepo.afterUpdateGame = null
                throw RuleContractViolationException(reasonId = GameAbortReasonIds.RULE_EXECUTION_FAILED, diagnostic = "test follow up violation")
                    .also { it.attributeToRule(thrown.gameRepo.getGameVersioned(gameId)) }
            }
        }

        val aborted = thrown.coordinator.dispatch(gameId, playerId, GameCommand.Draw)

        assertIs<GameError.WallExhausted>(assertIs<Outcome.Error<GameError>>(aborted.outcome).error)
        assertEquals(CommandFollowUp.Aborted(GameAbortReasonIds.RULE_EXECUTION_FAILED), aborted.followUp)
        assertEquals(1, thrown.abortCount)

        val fixtures = Fixtures(ruleDecisionResolvers = failingRoundEndWindow {})
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw)

        assertIs<GameError.WallExhausted>(assertIs<Outcome.Error<GameError>>(result.outcome).error)
        assertEquals(CommandFollowUp.Aborted(GameAbortReasonIds.RULE_EXECUTION_FAILED), result.followUp)
        assertEquals(GameAbortReasonIds.RULE_EXECUTION_FAILED, fixtures.abortReason)
    }

    /**
     * 驗證立即結算一般流局之後，本局結算後的規則選擇開窗失敗、而中止之前同場已提交新版本時，真人命令只保留牌山摸完的回饋：
     * 結算與呈現保留，中止未被採用；牌山摸完已記錄，計時照已採用的寫入依最新桌況校正一次。
     */
    @Test
    fun `a round end window failure overtaken before the abort keeps the feedback for a player`() = runTest {
        val gate = CountingBusyGate()
        var onRoundEndWindow: () -> Unit = {}
        val fixtures = Fixtures(ruleDecisionResolvers = failingRoundEndWindow { onRoundEndWindow() }, busyGate = gate)
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
        var changed: Game? = null
        var checksAtChange = -1
        onRoundEndWindow = {
            val settled = checkNotNull(fixtures.gameRepo.peekGame(gameId))
            changed = settled.copy(decisionRevision = settled.decisionRevision + 1).also(fixtures.gameRepo::setGame)
            checksAtChange = gate.busyChecks
        }

        assertWallExhausted(fixtures, gameId) { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome }

        assertEquals(checkNotNull(changed), fixtures.gameRepo.getGame(gameId))
        assertNotNull(fixtures.presentationPublisher.getPublishedExhaustiveDrawSettlement(gameId))
        assertEquals(1, fixtures.abortCount)
        assertNull(fixtures.abortReason)
        assertFalse(fixtures.presentationPublisher.isRoundConclusionReserved(gameId))
        assertEquals(checksAtChange + RECONCILE_CHECKS, gate.busyChecks, "One timer reconcile should follow.")
    }

    /** 驗證 AI 摸完牌山並立即結算後，本局結算後的規則選擇開窗失敗、而中止之前同場已提交新版本時，這一步視為過期。 */
    @Test
    fun `an ai round end window failure overtaken before the abort stops the step`() = runTest {
        var onRoundEndWindow: () -> Unit = {}
        val fixtures = Fixtures(ruleDecisionResolvers = failingRoundEndWindow { onRoundEndWindow() })
        val aiId = Uuid.random()
        val ai = FakeMahjongPlayerFactory.create(id = aiId, initialSeat = Wind.EAST, components = riichiDeclarationComponents())
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(ai, FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            tileWall = TileWall(emptyList()),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table, mapOf(aiId to RandomAiStrategy.KEY))
        var changed: Game? = null
        onRoundEndWindow = {
            val settled = checkNotNull(fixtures.gameRepo.peekGame(gameId))
            changed = settled.copy(decisionRevision = settled.decisionRevision + 1).also(fixtures.gameRepo::setGame)
        }

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertEquals(checkNotNull(changed), fixtures.gameRepo.getGame(gameId))
        assertEquals(1, fixtures.abortCount)
        assertNull(fixtures.abortReason)
    }

    /** 驗證 AI 摸完牌山、排定一般流局結算之後、立即結算之前局面已換成別的開局時，這一步視為過期，不結算也不中止。 */
    @Test
    fun `an ai draw settlement overtaken right after scheduling stops the step`() = runTest {
        var settlementCalls = 0
        val fixtures = Fixtures(ruleModuleDecorator = countingExhaustiveDraw { settlementCalls++ })
        val aiId = Uuid.random()
        val ai = FakeMahjongPlayerFactory.create(id = aiId, initialSeat = Wind.EAST, components = riichiDeclarationComponents())
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(ai, FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            tileWall = TileWall(emptyList()),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table, mapOf(aiId to RandomAiStrategy.KEY))
        val changed = fixtures.overtakeScheduledDrawSettlement()

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertEquals(checkNotNull(changed.value), fixtures.gameRepo.getGame(gameId))
        assertEquals(0, settlementCalls)
        assertEquals(0, fixtures.abortCount)
        assertFalse(fixtures.presentationPublisher.isRoundConclusionReserved(gameId))
    }

    /**
     * 驗證 AI 摸牌已通過條件比對而摸不到牌、命令返回前有推進以外的寫入時，這一步停止，不排定或結算流局，
     * 牌山摸完的意圖保留；下一步消費同一個意圖，照常結算一次。
     */
    @Test
    fun `a checked wall exhaustion interrupted by an outside write settles once on the next step`() = runTest {
        val fixtures = Fixtures()
        val aiId = Uuid.random()
        val ai = FakeMahjongPlayerFactory.create(id = aiId, initialSeat = Wind.EAST, components = riichiDeclarationComponents())
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(ai, FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            tileWall = TileWall(emptyList()),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setTableState(table, mapOf(aiId to RandomAiStrategy.KEY))
        fixtures.gameRepo.afterUpdateGame = {
            if (currentCoroutineContext()[ExpectedGameScope] != null) {
                fixtures.gameRepo.afterUpdateGame = null
                val current = assertNotNull(fixtures.gameRepo.getGame(gameId))
                fixtures.gameRepo.setGame(current.copy(automaticControlRevision = current.automaticControlRevision + 1))
            }
        }

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertNull(fixtures.gameRepo.afterUpdateGame, "The draw should have been checked inside its transaction.")
        val recorded = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(PendingGameTransition.ResolveExhaustedWall(recorded.decisionRevision), recorded.pendingTransition)
        fixtures.assertNoSettlement()
        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /**
     * 驗證擴充命令記錄牌山摸完之後，處理器回傳的結果換成牌山摸完的回饋（依據是寫入前的局面）、沒有算已套用，接續照常結算一次，
     * 處理器的結果連同命令與場次回報一次診斷：
     *
     * - 處理器把錯誤包成成功。
     * - 處理器回報契約矛盾，不中止這一場。
     */
    @Test
    fun `a handler result after the recorded wall exhaustion is replaced by the wall exhaustion`() = runTest {
        val returnedResults = listOf<Outcome<Unit, GameError>>(Outcome.Success(Unit), Outcome.Error(GameError.InvalidMatchProgression(gameId, "test contradiction")))
        for (returned in returnedResults) {
            val fixtures = Fixtures(extraCommandHandlers = { registry -> registry.register(definition = recordingWallHandler { _, _, _ -> returned }) })
            val playerId = Uuid.random()
            val seeded = Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0))
            fixtures.gameRepo.setGame(seeded)

            val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand))

            assertEquals(Outcome.Error(GameError.WallExhausted(gameId, RoundDecisionBasis.of(seeded))), result.outcome, "returned: $returned")
            assertFalse(result.applied, "returned: $returned")
            assertEquals(CommandFollowUp.Completed, result.followUp, "returned: $returned")
            assertEquals(0, fixtures.abortCount)
            fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
            val wallExhausted = GameError.WallExhausted(gameId, RoundDecisionBasis.of(seeded))
            assertEquals(
                expected = listOf(RecordingGameFailureDiagnosticsReporter.CommandResultNotAdopted(gameId, seeded.matchId, playerId, GameCommand.Extension(ScriptedCommand), wallExhausted, returned)),
                actual = fixtures.diagnostics.notAdoptedCommandResults,
            )
        }
    }

    /** 驗證處理器回傳的正是記錄的牌山摸完時不回報診斷；回報器失敗時回饋與接續照舊，只結算一次。 */
    @Test
    fun `the command result diagnostics follow the recorded wall exhaustion`() = runTest {
        val playerId = Uuid.random()
        val seededWall = Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0))
        val matching = Fixtures(
            extraCommandHandlers = { registry ->
                registry.register(definition = recordingWallHandler { _, gameId, _ -> Outcome.Error(GameError.WallExhausted(gameId, RoundDecisionBasis.of(seededWall))) })
            },
        )
        matching.gameRepo.setGame(seededWall)

        val matched = matching.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand))

        assertEquals(Outcome.Error(GameError.WallExhausted(gameId, RoundDecisionBasis.of(seededWall))), matched.outcome)
        assertEquals(emptyList(), matching.diagnostics.notAdoptedCommandResults)
        matching.assertSingleSettlement(RoundSettlementKind.DRAW)

        val failing = Fixtures(
            extraCommandHandlers = { registry -> registry.register(definition = recordingWallHandler { _, _, _ -> Outcome.Success(Unit) }) },
            onCommandResultNotAdopted = { throw IllegalStateException("diagnostics failure") },
        )
        failing.gameRepo.setGame(seededWall)

        val reported = failing.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand))

        assertEquals(Outcome.Error(GameError.WallExhausted(gameId, RoundDecisionBasis.of(seededWall))), reported.outcome)
        assertEquals(CommandFollowUp.Completed, reported.followUp)
        assertEquals(1, failing.diagnostics.notAdoptedCommandResults.size)
        assertEquals(0, failing.abortCount)
        failing.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /**
     * 驗證記錄牌山摸完之後，同一個命令的下一筆寫入即使登記會接受（只改立牌排列），不論處理器是否攔下都被拒絕：
     * 立牌排列沒有寫入，結果照牌山摸完、沒有中止，只結算一次。處理器攔下之後照常返回時回報它返回的結果，沒有攔下時不回報。
     */
    @Test
    fun `a write after the recorded wall exhaustion is rejected whether or not the handler catches it`() = runTest {
        for (catching in listOf(true, false)) {
            var caught = false
            val sortHand: (ExtensionActionState) -> Outcome<TableState, GameError> = { game ->
                Outcome.Success(game.tableState.copy(players = game.tableState.players.map { it.copy(hand = it.hand.copy(tiles = it.hand.tiles.reversed())) }))
            }
            val fixtures = Fixtures(
                extraCommandHandlers = { registry ->
                    registry.register(
                        definition = recordingWallHandler { context, gameId, playerId ->
                            try {
                                context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction), sortHand)
                            } catch (rejection: RuntimeException) {
                                if (rejection is CancellationException || !catching) throw rejection
                                caught = currentCoroutineContext()[CommandWriteGuard]?.rejection == CommandWriteRejection.EXHAUSTED_WALL_RECORDED
                            }
                            Outcome.Success(Unit)
                        },
                    )
                },
            )
            val playerId = Uuid.random()
            val base = exhaustedWallTable(playerId)
            val tiles = listOf(FakeIdentifiedTileFactory.create(Tile.Honor.East), FakeIdentifiedTileFactory.create(Tile.Honor.South))
            val table = base.copy(players = base.players.mapIndexed { index, player -> if (index == 1) player.copy(hand = Hand(tiles = tiles)) else player })
            val seeded = Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0))
            fixtures.gameRepo.setGame(seeded)
            val writes = fixtures.recordWrites()

            val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand))

            assertEquals(catching, caught)
            assertTrue(writes.none { game -> game.tableState.players[1].hand.tiles == tiles.reversed() }, "catching: $catching")
            assertEquals(Outcome.Error(GameError.WallExhausted(gameId, RoundDecisionBasis.of(seeded))), result.outcome, "catching: $catching")
            assertFalse(result.applied, "catching: $catching")
            assertEquals(0, fixtures.abortCount, "catching: $catching")
            fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
            val expectedReturns = if (catching) listOf<Outcome<Unit, GameError>?>(Outcome.Success(Unit)) else emptyList()
            assertEquals(expectedReturns, fixtures.diagnostics.notAdoptedCommandResults.map { it.returned }, "catching: $catching")
        }
    }

    /**
     * 驗證 AI 的擴充命令記錄牌山摸完、攔下之後寫入的拒絕（原因是已記錄牌山摸完）並回報可後備代打的錯誤時：
     *
     * - 這一步依記錄時的牌山摸完（寫入前的局面）繼續，不走後備的出口；處理器的錯誤只記成診斷。
     * - 不重問策略，接續消費意圖之前沒有其他命令寫入進入交易。
     * - 沒有中止，只結算一次。
     */
    @Test
    fun `an ai command that records the wall exhaustion is not retried with a fallback`() = runTest {
        var calls = 0
        var rejection: CommandWriteRejection? = null
        val strategy = FixedCommandStrategy(GameCommand.Extension(ScriptedCommand))
        val fixtures = Fixtures(
            extraStrategies = mapOf(FIXED_STRATEGY_KEY to strategy),
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = recordingWallHandler { context, gameId, playerId ->
                        calls++
                        runCatching { context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction), NEXT_COMBO) }
                        rejection = currentCoroutineContext()[CommandWriteGuard]?.rejection
                        Outcome.Error(GameError.UnsupportedAction(gameId, playerId))
                    },
                )
            },
        )
        val aiId = Uuid.random()
        fixtures.seedExhaustedAiTurn(aiId = aiId, strategyKey = FIXED_STRATEGY_KEY, holdingDrawnTile = true)
        val seeded = assertNotNull(fixtures.gameRepo.getGame(gameId))
        val commandTransactionsAfterRecording = fixtures.gameRepo.countCommandTransactionsAfterRecording()

        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId), "The step should continue with the recorded wall exhaustion.")

        assertEquals(
            expected = listOf(
                element = RecordingGameFailureDiagnosticsReporter.CommandResultNotAdopted(
                    gameId = gameId,
                    matchId = seeded.matchId,
                    playerId = aiId,
                    command = GameCommand.Extension(ScriptedCommand),
                    recorded = GameError.WallExhausted(gameId, RoundDecisionBasis.of(seeded)),
                    returned = Outcome.Error(GameError.UnsupportedAction(gameId, aiId)),
                ),
            ),
            actual = fixtures.diagnostics.notAdoptedCommandResults,
        )
        assertEquals(1, calls)
        assertEquals(1, strategy.calls)
        assertEquals(CommandWriteRejection.EXHAUSTED_WALL_RECORDED, rejection)
        assertEquals(1, commandTransactionsAfterRecording.value, "Only the recording write should run inside a command.")
        assertEquals(0, fixtures.abortCount)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /**
     * 驗證 AI 的擴充命令記錄牌山摸完後掛起時，恢復流程照常消費意圖並結算；放開處理器後它的寫入因已記錄牌山摸完被拒絕，
     * 這一步停止，沒有預期場次違規或中止，也不再結算。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `recovery consumes the wall exhaustion while the recording ai command is suspended`() = runTest {
        val release = CompletableDeferred<Unit>()
        var rejection: CommandWriteRejection? = null
        val fixtures = Fixtures(
            extraStrategies = mapOf(FIXED_STRATEGY_KEY to FixedCommandStrategy(GameCommand.Extension(ScriptedCommand))),
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = recordingWallHandler { context, gameId, playerId ->
                        release.await()
                        runCatching { context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction), NEXT_COMBO) }
                        rejection = currentCoroutineContext()[CommandWriteGuard]?.rejection
                        Outcome.Success(Unit)
                    },
                )
            },
        )
        fixtures.seedExhaustedAiTurn(aiId = Uuid.random(), strategyKey = FIXED_STRATEGY_KEY, holdingDrawnTile = true)

        val step = async { fixtures.coordinator.advanceAutomatedPlayerStep(gameId) }
        runCurrent()
        assertFalse(step.isCompleted, "The handler should be suspended after recording the wall exhaustion.")
        assertIs<PendingGameTransition.ResolveExhaustedWall>(fixtures.gameRepo.peekGame(gameId)?.pendingTransition)
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
        release.complete(Unit)

        assertFalse(step.await())
        assertEquals(CommandWriteRejection.EXHAUSTED_WALL_RECORDED, rejection)
        assertEquals(0, fixtures.abortCount)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /**
     * 驗證包成成功之後、接續排定一般流局結算的寫入丟出歸屬規則的失敗時，真人與 AI 入口都保留牌山摸完的回饋並中止這一場，
     * AI 這一步停止。
     */
    @Test
    fun `a rule failure while consuming the recorded wall exhaustion aborts behind the wall exhaustion feedback`() = runTest {
        val human = Fixtures(extraCommandHandlers = { registry -> registry.register(definition = recordingWallHandler { _, _, _ -> Outcome.Success(Unit) }) })
        val playerId = Uuid.random()
        val seeded = Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0))
        human.gameRepo.setGame(seeded)
        human.failOnDrawSettlementSchedule()

        val result = human.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand))

        assertEquals(Outcome.Error(GameError.WallExhausted(gameId, RoundDecisionBasis.of(seeded))), result.outcome)
        assertEquals(CommandFollowUp.Aborted(GameAbortReasonIds.RULE_EXECUTION_FAILED), result.followUp)
        assertEquals(1, human.abortCount)
        assertEquals(GameAbortReasonIds.RULE_EXECUTION_FAILED, human.abortReason)

        var aiCalls = 0
        val ai = Fixtures(
            extraStrategies = mapOf(FIXED_STRATEGY_KEY to FixedCommandStrategy(GameCommand.Extension(ScriptedCommand))),
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = recordingWallHandler { _, _, _ ->
                        aiCalls++
                        Outcome.Success(Unit)
                    },
                )
            },
        )
        ai.seedExhaustedAiTurn(aiId = Uuid.random(), strategyKey = FIXED_STRATEGY_KEY, holdingDrawnTile = true)
        val aiSeeded = assertNotNull(ai.gameRepo.getGame(gameId))
        ai.failOnDrawSettlementSchedule()

        assertFalse(ai.coordinator.advanceAutomatedPlayerStep(gameId))

        assertEquals(1, ai.abortCount)
        assertEquals(GameAbortReasonIds.RULE_EXECUTION_FAILED, ai.abortReason)
        // AI 的回饋是記錄時的牌山摸完；處理器的結果只記成診斷，擴充處理器只執行一次。
        assertEquals(listOf(GameError.WallExhausted(gameId, RoundDecisionBasis.of(aiSeeded))), ai.diagnostics.notAdoptedCommandResults.map { it.recorded })
        assertEquals(1, aiCalls)
    }

    /**
     * 排定一般流局結算之後丟出的失敗外層歸屬記錄時（較舊）的局面、內層原因歸屬排定之後的局面：經真人命令、AI 這一步與恢復三個入口，
     * 都以最深的已記錄原因條件式中止，中止依據是排定之後的局面，中止被採用。
     */
    @Test
    fun `a rule failure after scheduling aborts with its deepest recorded cause`() = runTest {
        for (entry in listOf("human", "ai", "recovery")) {
            val fixtures = Fixtures(
                extraStrategies = mapOf(FIXED_STRATEGY_KEY to FixedCommandStrategy(GameCommand.Extension(ScriptedCommand))),
                extraCommandHandlers = { registry -> registry.register(definition = recordingWallHandler { _, _, _ -> Outcome.Success(Unit) }) },
            )
            val playerId = Uuid.random()
            if (entry == "ai") {
                fixtures.seedExhaustedAiTurn(aiId = playerId, strategyKey = FIXED_STRATEGY_KEY, holdingDrawnTile = true)
            } else {
                fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
            }
            val recordedFeedback = GameError.WallExhausted(gameId, RoundDecisionBasis.of(checkNotNull(fixtures.gameRepo.getGame(gameId))))
            if (entry == "recovery") {
                fixtures.interruptOnceAfterWriting { it?.pendingTransition is PendingGameTransition.ResolveExhaustedWall }
                assertFailsWith<CancellationException> { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand)) }
            }
            val scheduled = fixtures.failOnDrawSettlementScheduleWithNestedCause()

            when (entry) {
                "human" -> {
                    val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand))
                    assertEquals(Outcome.Error(recordedFeedback), result.outcome)
                    assertEquals(CommandFollowUp.Aborted(GameAbortReasonIds.RULE_EXECUTION_FAILED), result.followUp)
                }
                "ai" -> {
                    assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))
                    assertEquals(listOf<GameError>(recordedFeedback), fixtures.diagnostics.notAdoptedCommandResults.map { it.recorded })
                }
                else -> assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
            }

            assertEquals(1, fixtures.abortCount, entry)
            assertEquals(GameAbortReasonIds.RULE_EXECUTION_FAILED, fixtures.abortReason, entry)
            assertEquals(scheduled.value, fixtures.abortedGame, entry)
            assertNull(fixtures.gameRepo.getGame(gameId), entry)
        }
    }

    /**
     * 排定一般流局結算之後丟出的失敗外層歸屬目前的局面，但最深的已記錄原因屬於另一個場地，或已經處置過：不嘗試中止，
     * 失敗原樣往外丟。
     */
    @Test
    fun `a rule failure whose deepest cause is elsewhere or handled does not abort`() = runTest {
        for (handled in listOf(false, true)) {
            val fixtures = Fixtures()
            val playerId = Uuid.random()
            fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
            val otherGame = Game(tableState = exhaustedWallTable(Uuid.random()).copy(id = Uuid.random()), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(1))
            fixtures.gameRepo.setGame(otherGame)
            var thrown: Throwable? = null
            fixtures.gameRepo.afterUpdateGame = {
                val current = fixtures.gameRepo.getGameVersioned(gameId)
                if (current.game?.pendingTransition == PendingGameTransition.SettleExhaustiveDraw) {
                    fixtures.gameRepo.afterUpdateGame = null
                    val cause = RuleContractViolationException(reasonId = GameAbortReasonIds.RULE_EXECUTION_FAILED, diagnostic = "test inner violation")
                    if (handled) {
                        cause.attributeToRule(current)
                        assertNotNull(currentCoroutineContext()[RuleFailureLedger]).claim(cause, gameId)
                    } else {
                        cause.attributeToRule(fixtures.gameRepo.getGameVersioned(otherGame.id))
                    }
                    throw IllegalStateException("test wrapper", cause).also {
                        it.attributeToRule(current)
                        thrown = it
                    }
                }
            }

            val failure = assertFails { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw) }

            // 經過協程的情境邊界時，例外可能被複製以補上堆疊，複製品的 cause 是原本的例外。
            assertTrue(generateSequence(failure) { it.cause }.any { it === thrown }, "handled: $handled")
            assertEquals(0, fixtures.abortCount, "handled: $handled")
            assertEquals(PendingGameTransition.SettleExhaustiveDraw, fixtures.gameRepo.getGame(gameId)?.pendingTransition, "handled: $handled")
        }
    }

    /**
     * 恢復消費牌山摸完時規則失敗而中止這一場之後，重新載入失敗前保存的同一份對局（仍掛著牌山摸完的意圖）：新載入的恢復照常消費，
     * 只結算一次並換局，不再中止。
     */
    @Test
    fun `a snapshot saved before a failed consumption is consumed once after the reload`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
        fixtures.interruptOnceAfterWriting { it?.pendingTransition is PendingGameTransition.ResolveExhaustedWall }
        assertFailsWith<CancellationException> { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw) }
        val snapshot = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertIs<PendingGameTransition.ResolveExhaustedWall>(snapshot.pendingTransition)
        fixtures.failOnDrawSettlementSchedule()
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertEquals(1, fixtures.abortCount)
        assertNull(fixtures.gameRepo.getGame(gameId))

        fixtures.gameRepo.reload()
        fixtures.gameRepo.setGame(snapshot)
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertFalse(fixtures.coordinator.resumePendingGameTransition(gameId))

        assertEquals(snapshot.tableState.roundSerial + 1, fixtures.gameRepo.getGame(gameId)?.tableState?.roundSerial)
        assertEquals(1, fixtures.abortCount)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
        assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
    }

    /**
     * 排定一般流局結算之後的規則失敗、中止比對對局之前有不改變決策的寫入讓對局前進：中止不被採用，保留較新的對局，這次接續停止、
     * 不結算；之後的恢復照常結算一次。
     */
    @Test
    fun `a rule failure overtaken before the abort keeps the newer game`() = runTest {
        lateinit var fixtures: Fixtures
        fixtures = Fixtures(
            beforeAbort = {
                fixtures.gameRepo.updateGame(gameId) { game -> game!!.copy(remainingReserveByPlayerId = game.remainingReserveByPlayerId.mapValues { it.value + 3.seconds }) to Unit }
            },
        )
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
        fixtures.failOnDrawSettlementScheduleWithNestedCause()

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw)

        assertIs<GameError.WallExhausted>(assertIs<Outcome.Error<GameError>>(result.outcome).error)
        assertEquals(1, fixtures.abortCount)
        assertNull(fixtures.abortReason)
        val kept = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(PendingGameTransition.SettleExhaustiveDraw, kept.pendingTransition)
        fixtures.assertNoSettlement()
        repeat(2) { fixtures.coordinator.resumePendingGameTransition(gameId) }
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /** 驗證記錄牌山摸完之後、接續之前有不改變決策的外部寫入（立牌排列）時，意圖原樣保留，命令的接續照常消費它，只結算一次。 */
    @Test
    fun `a decision keeping write after the recording keeps the wall exhaustion for the follow up`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val base = exhaustedWallTable(playerId)
        val tiles = listOf(FakeIdentifiedTileFactory.create(Tile.Honor.East), FakeIdentifiedTileFactory.create(Tile.Honor.South))
        val table = base.copy(players = base.players.mapIndexed { index, player -> if (index == 1) player.copy(hand = Hand(tiles = tiles)) else player })
        fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
        var sortedGame: Game? = null
        fixtures.gameRepo.afterFollowUpUpdate {
            val current = checkNotNull(fixtures.gameRepo.peekGame(gameId))
            val sorted = current.tableState.copy(players = current.tableState.players.mapIndexed { index, player -> if (index == 1) player.copy(hand = Hand(tiles = tiles.reversed())) else player })
            fixtures.gameRepo.setTableState(sorted)
            sortedGame = checkNotNull(fixtures.gameRepo.peekGame(gameId)).takeIf { it.pendingTransition == current.pendingTransition && it.decisionRevision == current.decisionRevision }
        }

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw)

        assertIs<GameError.WallExhausted>(assertIs<Outcome.Error<GameError>>(result.outcome).error)
        assertNotNull(sortedGame, "The sort write should have kept the wall exhaustion.")
        assertEquals(CommandFollowUp.Completed, result.followUp)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /**
     * 驗證命令記錄牌山摸完、接續的第一筆寫入之後以同樣內容重新載入時，舊載入的接續不能消費意圖、命令的接續停止；
     * 新載入的恢復消費同一個意圖，只結算一次。
     */
    @Test
    fun `a reload during the consumption leaves the wall exhaustion to the new load`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
        fixtures.gameRepo.afterFollowUpUpdate { fixtures.gameRepo.reload() }

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw)

        assertIs<GameError.WallExhausted>(assertIs<Outcome.Error<GameError>>(result.outcome).error)
        assertEquals(CommandFollowUp.Stopped, result.followUp)
        fixtures.assertNoSettlement()
        assertIs<PendingGameTransition.ResolveExhaustedWall>(fixtures.gameRepo.getGame(gameId)?.pendingTransition)
        fixtures.gameRepo.afterUpdateGame = null
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /**
     * 驗證命令記錄牌山摸完、接續的第一筆寫入之後，核心以改變決策的桌況取代時，意圖被移除、舊的接續停止，不結算取代後的局，
     * 之後的恢復也沒有可收斂的流程。
     */
    @Test
    fun `a table replacement during the consumption drops the wall exhaustion`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
        var replaced: TableState? = null
        fixtures.gameRepo.afterFollowUpUpdate {
            val current = checkNotNull(fixtures.gameRepo.peekGame(gameId))
            replaced = current.tableState.copy(currentPlayerIndex = 1).also { fixtures.gameRepo.setTableState(it) }
        }

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw)

        assertIs<GameError.WallExhausted>(assertIs<Outcome.Error<GameError>>(result.outcome).error)
        assertEquals(CommandFollowUp.Stopped, result.followUp)
        fixtures.assertNoSettlement()
        val after = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(checkNotNull(replaced), after.tableState)
        assertNull(after.pendingTransition)
        fixtures.gameRepo.afterUpdateGame = null
        assertFalse(fixtures.coordinator.resumePendingGameTransition(gameId))
        fixtures.assertNoSettlement()
    }

    /** 驗證擴充命令回報的牌山摸完依據相符、但場地不是這一場時，不記錄意圖，回報照舊傳回，也不結算。 */
    @Test
    fun `a wall exhaustion reported for another venue is not recorded`() = runTest {
        val otherVenue = Uuid.random()
        val fixtures = Fixtures(
            extraCommandHandlers = { registry ->
                registry.register(definition = reportingHandler { game -> GameError.WallExhausted(otherVenue, game.wallExhausted.basis) })
            },
        )
        val playerId = Uuid.random()
        val seeded = Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0))
        fixtures.gameRepo.setGame(seeded)

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ReportingCommand))

        assertEquals(Outcome.Error(GameError.WallExhausted(otherVenue, RoundDecisionBasis.of(seeded))), result.outcome)
        assertEquals(seeded, fixtures.gameRepo.getGame(gameId))
        fixtures.assertNoSettlement()
        assertEquals(0, fixtures.abortCount)
    }

    /**
     * 命令記錄牌山摸完的那一筆寫入提交之後、倉庫呼叫返回與命令接續之前，呼叫端的 Job 被取消：
     *
     * - 對局只多了意圖，沒有結算、沒有呈現，也沒有殘留的預備。
     * - 恢復消費意圖，結算與流局呈現各一次，之後照常換局。
     */
    @Test
    fun `a caller cancelled right after recording the wall exhaustion leaves the intent to recovery`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val table = exhaustedWallTable(playerId)
        val original = Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0))
        fixtures.gameRepo.setGame(original)
        fixtures.gameRepo.afterUpdateGame = {
            if (fixtures.gameRepo.peekGame(gameId)?.pendingTransition is PendingGameTransition.ResolveExhaustedWall) {
                fixtures.gameRepo.afterUpdateGame = null
                currentCoroutineContext().cancel()
                currentCoroutineContext().ensureActive()
            }
        }

        val command = async { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw) }
        assertFailsWith<CancellationException> { command.await() }

        val recorded = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(original.copy(pendingTransition = PendingGameTransition.ResolveExhaustedWall(recorded.decisionRevision)), recorded.copy(decisionRevision = original.decisionRevision))
        fixtures.assertNoSettlement()
        assertEquals(0, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
        assertFalse(fixtures.presentationPublisher.isRoundConclusionReserved(gameId))

        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.getGame(gameId)?.pendingTransition)
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
        assertEquals(table.roundSerial + 1, fixtures.gameRepo.getGame(gameId)?.tableState?.roundSerial)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
        assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
    }

    /**
     * 存檔再讀回的牌山摸完意圖：
     *
     * - 讀檔後第一次恢復消費它，結算與流局呈現各一次；之後的恢復不再結算。
     * - 讀檔前沒有意圖的快照讀回後，恢復不做事，摸牌照常記錄意圖並結算一次。
     */
    @Test
    fun `a saved wall exhaustion is consumed once after a load`() = runTest {
        val codec = AuthoritativeStatePersistenceCodec(
            registries = bundledPersistenceRegistries(),
            componentValidator = bundledComponentValidator(),
            skippedHistoryEventReporter = failOnSkippedHistoryEvent,
        )
        val saveAndLoad: (Fixtures, Game) -> Unit = { target, game ->
            target.gameRepo.reload()
            target.gameRepo.setGame(checkNotNull(codec.decode(codec.encode(rooms = emptyList(), games = listOf(game))).games[game.id]))
        }
        val playerId = Uuid.random()
        // 存檔只收正式的牌河。
        val table = exhaustedWallTable(playerId).let { it.copy(players = it.players.map { player -> player.copy(discardPile = RiichiDiscardPile()) }) }
        val original = Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0))

        val recordedFixtures = Fixtures()
        recordedFixtures.gameRepo.setGame(original)
        recordedFixtures.gameRepo.afterUpdateGame = {
            if (recordedFixtures.gameRepo.peekGame(gameId)?.pendingTransition is PendingGameTransition.ResolveExhaustedWall) throw CancellationException("stopped after the recording")
        }
        assertFailsWith<CancellationException> { recordedFixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw) }
        val recorded = assertNotNull(recordedFixtures.gameRepo.getGame(gameId))
        assertIs<PendingGameTransition.ResolveExhaustedWall>(recorded.pendingTransition)

        val restored = Fixtures()
        saveAndLoad(restored, recorded)
        assertTrue(restored.coordinator.resumePendingGameTransition(gameId))
        assertEquals(PendingGameTransition.AdvanceRound, restored.gameRepo.getGame(gameId)?.pendingTransition)
        assertTrue(restored.coordinator.resumePendingGameTransition(gameId))
        assertFalse(restored.coordinator.resumePendingGameTransition(gameId))
        assertEquals(table.roundSerial + 1, restored.gameRepo.getGame(gameId)?.tableState?.roundSerial)
        restored.assertSingleSettlement(RoundSettlementKind.DRAW)
        assertEquals(1, restored.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))

        val beforeIntent = Fixtures()
        saveAndLoad(beforeIntent, original)
        val loaded = beforeIntent.gameRepo.getGame(gameId)
        assertFalse(beforeIntent.coordinator.resumePendingGameTransition(gameId))
        assertEquals(loaded, beforeIntent.gameRepo.getGame(gameId))
        assertWallExhausted(beforeIntent, gameId) { beforeIntent.coordinator.dispatch(gameId, playerId, GameCommand.Draw).outcome }
        beforeIntent.assertSingleSettlement(RoundSettlementKind.DRAW)
        assertEquals(1, beforeIntent.presentationPublisher.getExhaustiveDrawSettlementCount(gameId))
    }

    /**
     * 驗證命令的接續與恢復競爭消費同一個意圖：兩方都停在判定沒有特殊結果之後、排定之前，再依序放行，先放行的一方消費，
     * 輸的一方停止，只結算一次：
     *
     * - 恢復先放行時，命令的接續停止。
     * - 命令的接續先放行時照常完成，之後的恢復不再結算。
     *
     * 兩種順序都只在結算寫入之後、排定換局之前排入一次結算呈現。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `the command follow up and recovery consume the wall exhaustion once`() = runTest {
        for (recoveryWins in listOf(true, false)) {
            val fixtures = Fixtures()
            val playerId = Uuid.random()
            fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
            val commandGate = CompletableDeferred<Unit>()
            val recoveryGate = CompletableDeferred<Unit>()
            var checks = 0
            val transitionsAtPresentation = mutableListOf<PendingGameTransition?>()
            fixtures.presentationPublisher.onPresented = { operation, presentedGameId ->
                if (operation == "publishExhaustiveDrawSettlement" && presentedGameId == gameId) transitionsAtPresentation += fixtures.gameRepo.peekGame(gameId)?.pendingTransition
            }
            fixtures.gameRepo.afterUpdateGame = {
                // 命令之外、意圖還在時的寫入是兩方各自判定沒有特殊結果；先到的是命令的接續，後到的是恢復。
                if (currentCoroutineContext()[CommandWriteGuard] == null && fixtures.gameRepo.peekGame(gameId)?.pendingTransition is PendingGameTransition.ResolveExhaustedWall) {
                    if (++checks == 1) commandGate.await() else recoveryGate.await()
                }
            }

            val command = async { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw) }
            runCurrent()
            val recovery = async { fixtures.coordinator.resumePendingGameTransition(gameId) }
            runCurrent()
            assertFalse(command.isCompleted || recovery.isCompleted, "Both should pause before scheduling.")
            assertEquals(2, checks)
            if (recoveryWins) {
                recoveryGate.complete(Unit)
                assertTrue(recovery.await())
                commandGate.complete(Unit)
                assertEquals(CommandFollowUp.Stopped, command.await().followUp)
            } else {
                commandGate.complete(Unit)
                assertEquals(CommandFollowUp.Completed, command.await().followUp)
                recoveryGate.complete(Unit)
                recovery.await()
            }

            fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
            assertEquals(0, fixtures.abortCount, "recoveryWins: $recoveryWins")
            // 結算呈現只排入一次，而且在結算寫入之後、排定換局之前。
            assertEquals(1, transitionsAtPresentation.size, "recoveryWins: $recoveryWins")
            assertIs<PendingGameTransition.BeginRoundEndDecision>(transitionsAtPresentation.single(), "recoveryWins: $recoveryWins")
            assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId), "recoveryWins: $recoveryWins")
            assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.getGame(gameId)?.pendingTransition, "recoveryWins: $recoveryWins")
        }
    }

    /**
     * AI 的擴充命令記錄牌山摸完、第二筆寫入被閂鎖拒絕之後，這一步的接續與恢復競爭消費同一個意圖：兩方都停在判定沒有特殊結果之後、
     * 排定之前，再依序放行：
     *
     * - 恢復先放行時，這一步停止。
     * - 這一步的接續先放行時，這一步繼續，之後的恢復不再結算。
     *
     * 兩種順序都只結算一次、只在結算寫入之後排入一次結算呈現，沒有中止；處理器的結果只記成診斷，回饋是記錄時的牌山摸完。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `an ai command follow up and recovery consume the wall exhaustion once`() = runTest {
        for (recoveryWins in listOf(true, false)) {
            var rejection: CommandWriteRejection? = null
            val fixtures = Fixtures(
                extraStrategies = mapOf(FIXED_STRATEGY_KEY to FixedCommandStrategy(GameCommand.Extension(ScriptedCommand))),
                extraCommandHandlers = { registry ->
                    registry.register(
                        definition = recordingWallHandler { context, gameId, playerId ->
                            runCatching { context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction), NEXT_COMBO) }
                            rejection = currentCoroutineContext()[CommandWriteGuard]?.rejection
                            Outcome.Success(Unit)
                        },
                    )
                },
            )
            val aiId = Uuid.random()
            fixtures.seedExhaustedAiTurn(aiId = aiId, strategyKey = FIXED_STRATEGY_KEY, holdingDrawnTile = true)
            val seeded = assertNotNull(fixtures.gameRepo.getGame(gameId))
            val stepGate = CompletableDeferred<Unit>()
            val recoveryGate = CompletableDeferred<Unit>()
            var checks = 0
            val transitionsAtPresentation = mutableListOf<PendingGameTransition?>()
            fixtures.presentationPublisher.onPresented = { operation, presentedGameId ->
                if (operation == "publishExhaustiveDrawSettlement" && presentedGameId == gameId) transitionsAtPresentation += fixtures.gameRepo.peekGame(gameId)?.pendingTransition
            }
            fixtures.gameRepo.afterUpdateGame = {
                // 命令之外、意圖還在時的寫入是兩方各自判定沒有特殊結果；先到的是這一步的接續，後到的是恢復。
                if (currentCoroutineContext()[CommandWriteGuard] == null && fixtures.gameRepo.peekGame(gameId)?.pendingTransition is PendingGameTransition.ResolveExhaustedWall) {
                    if (++checks == 1) stepGate.await() else recoveryGate.await()
                }
            }

            val schedules = mutableListOf<VenueCommitReceipt>()
            val collecting: suspend (suspend () -> Boolean) -> Boolean = { block ->
                collectingCommitReceipts(
                    onReceipt = { if (it.before?.pendingTransition is PendingGameTransition.ResolveExhaustedWall && it.after?.pendingTransition == PendingGameTransition.SettleExhaustiveDraw) schedules += it },
                    block = block,
                )
            }
            val step = async { collecting { fixtures.coordinator.advanceAutomatedPlayerStep(gameId) } }
            runCurrent()
            val recovery = async { collecting { fixtures.coordinator.resumePendingGameTransition(gameId) } }
            runCurrent()
            assertFalse(step.isCompleted || recovery.isCompleted, "Both should pause before scheduling.")
            assertEquals(2, checks)
            if (recoveryWins) {
                recoveryGate.complete(Unit)
                assertTrue(recovery.await())
                stepGate.complete(Unit)
                assertFalse(step.await(), "The step should stop after recovery consumed the wall exhaustion.")
            } else {
                stepGate.complete(Unit)
                runCurrent()
                // 這一步的接續先消費並結算；之後的寫入排在仍停住的恢復之後。
                fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
                recoveryGate.complete(Unit)
                assertTrue(step.await(), "The step should continue with its own consumption.")
                recovery.await()
            }

            val case = "recoveryWins: $recoveryWins"
            assertEquals(CommandWriteRejection.EXHAUSTED_WALL_RECORDED, rejection, case)
            assertEquals(
                expected = listOf(GameError.WallExhausted(gameId, RoundDecisionBasis.of(seeded)) to Outcome.Success(Unit)),
                actual = fixtures.diagnostics.notAdoptedCommandResults.map { it.recorded to it.returned },
                message = case,
            )
            assertEquals(0, fixtures.abortCount, case)
            fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
            assertIs<PendingGameTransition.BeginRoundEndDecision>(transitionsAtPresentation.single(), case)
            assertEquals(1, fixtures.presentationPublisher.getExhaustiveDrawSettlementCount(gameId), case)
            assertEquals(1, schedules.size, "Only the winner should schedule the draw settlement: $case")
        }
    }

    /**
     * 驗證心跳的推進與單獨的恢復入口都從第一次讀取開始：讀到排定的換局之後以同樣內容重新載入時，這一輪不開局；
     * 之後的恢復照常換局。
     */
    @Test
    fun `a reload right after the first read stops the opening`() = runTest {
        for (heartbeat in listOf(true, false)) {
            val fixtures = Fixtures()
            val playerId = Uuid.random()
            val table = exhaustedWallTable(playerId)
            fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
            fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Draw)
            assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.getGame(gameId)?.pendingTransition, "heartbeat: $heartbeat")
            fixtures.gameRepo.afterGetGame = {
                fixtures.gameRepo.afterGetGame = null
                fixtures.gameRepo.reload()
            }

            if (heartbeat) fixtures.coordinator.driveAutomatedPlayers(gameId) else fixtures.coordinator.resumePendingGameTransition(gameId)

            val waiting = assertNotNull(fixtures.gameRepo.getGame(gameId))
            assertEquals(PendingGameTransition.AdvanceRound, waiting.pendingTransition, "heartbeat: $heartbeat")
            assertEquals(table.roundSerial, waiting.tableState.roundSerial, "heartbeat: $heartbeat")
            assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))
            assertEquals(table.roundSerial + 1, fixtures.gameRepo.getGame(gameId)?.tableState?.roundSerial, "heartbeat: $heartbeat")
        }
    }

    /**
     * 驗證恢復把第一次讀取時的載入代數帶到換局排定：已重新載入過一次的權威狀態，讀到本局結算後的待完成流程之後又以同樣內容
     * 重新載入時，這一輪不排定換局，對局不變；之後的恢復以新的代數照常排定。心跳的推進與單獨的恢復入口各驗一次。
     */
    @Test
    fun `a reload after the first read stops the round change scheduled by recovery`() = runTest {
        for (heartbeat in listOf(true, false)) {
            val case = "heartbeat: $heartbeat"
            val fixtures = Fixtures()
            val table = exhaustedWallTable(Uuid.random())
            val waiting = Game(
                tableState = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi))),
                flowConfig = GameFlowConfig(),
                matchSeed = testMatchSeed(0),
                pendingTransition = PendingGameTransition.BeginRoundEndDecision(instance = 1L),
                decisionRevision = 1L,
            )
            fixtures.gameRepo.setGame(waiting)
            fixtures.gameRepo.reload()
            val captured = fixtures.gameRepo.loadGeneration()
            fixtures.gameRepo.afterGetGame = {
                fixtures.gameRepo.afterGetGame = null
                fixtures.gameRepo.reload()
            }

            if (heartbeat) fixtures.coordinator.driveAutomatedPlayers(gameId) else fixtures.coordinator.resumePendingGameTransition(gameId)

            assertTrue(captured > 0L, case)
            assertEquals(captured + 1, fixtures.gameRepo.loadGeneration(), case)
            assertEquals(waiting, fixtures.gameRepo.peekGame(gameId), case)
            assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId), case)
            assertEquals(PendingGameTransition.AdvanceRound, fixtures.gameRepo.getGame(gameId)?.pendingTransition, case)
            assertEquals(0, fixtures.abortCount, case)
        }
    }

    /**
     * 兩個恢復入口同時收斂同一個本局結算後的待完成流程：先開始的取得恢復鎖、讀到對局後停住，另一個排在同一把恢復鎖後面，
     * 不改變對局。放開後換局只排定一次，沒有中止。心跳的推進與單獨的恢復入口兩種先後各驗一次。
     */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a second recovery entry waits for the recovery lock and schedules nothing twice`() = runTest {
        for (heartbeatFirst in listOf(true, false)) {
            val case = "heartbeatFirst: $heartbeatFirst"
            val fixtures = Fixtures()
            val table = exhaustedWallTable(Uuid.random())
            val waiting = Game(
                tableState = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi))),
                flowConfig = GameFlowConfig(),
                matchSeed = testMatchSeed(0),
                pendingTransition = PendingGameTransition.BeginRoundEndDecision(instance = 1L),
                decisionRevision = 1L,
            )
            fixtures.gameRepo.setGame(waiting)
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            // 恢復鎖內的第一次讀取：只有持有鎖的那一個呼叫時停住。
            fixtures.gameRepo.afterGetGame = {
                if (fixtures.coordinator.recoveryLockUsers(gameId) == 1) {
                    fixtures.gameRepo.afterGetGame = null
                    entered.complete(Unit)
                    release.await()
                }
            }
            val schedules = mutableListOf<VenueCommitReceipt>()
            val recording: suspend (suspend () -> Unit) -> Unit = { block ->
                collectingCommitReceipts(
                    onReceipt = { receipt -> if (receipt.before?.pendingTransition == waiting.pendingTransition && receipt.after?.pendingTransition != waiting.pendingTransition) schedules += receipt },
                ) { block() }
            }
            val heartbeat: suspend () -> Unit = { recording { fixtures.coordinator.driveAutomatedPlayers(gameId) } }
            val resume: suspend () -> Unit = { recording { fixtures.coordinator.resumePendingGameTransition(gameId) } }
            val (first, second) = if (heartbeatFirst) heartbeat to resume else resume to heartbeat
            val firstRun = async { first() }
            entered.await()
            val secondRun = async { second() }
            runCurrent()

            assertFalse(secondRun.isCompleted, case)
            assertEquals(2, fixtures.coordinator.recoveryLockUsers(gameId), "The second entry waits for the recovery lock: $case")
            assertEquals(waiting, fixtures.gameRepo.peekGame(gameId), case)
            release.complete(Unit)
            firstRun.await()
            secondRun.await()

            assertEquals(1, schedules.size, "Only one entry schedules the round change: $case")
            assertEquals(PendingGameTransition.AdvanceRound, schedules.single().after?.pendingTransition, case)
            assertEquals(0, fixtures.abortCount, case)
            assertEquals(0, fixtures.coordinator.recoveryLockUsers(gameId), case)
        }
    }

    /**
     * 驗證真人有計時的決策遇到牌山摸完、命令在意圖採用後被取消時，心跳的推進接手：
     *
     * - 校正退休這個決策的計時，寫回剛好用掉的保留時間。
     * - 舊計時之後到期也不會被認領，玩家不進入強制自動操作。
     * - 同一次心跳消費意圖，只結算一次；之後的心跳不再結算。
     */
    @Test
    fun `a heartbeat takes over the timed decision of a cancelled recording command`() = runTest {
        val fixtures = Fixtures(
            ruleDecisionResolvers = singleResolverRegistry(CancelOnceResolver(RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW, "test:coordinator-rule")),
            extraCommandHandlers = { registry -> registry.register(definition = recordingWallHandler { _, _, _ -> Outcome.Success(Unit) }) },
            ruleModuleDecorator = { it },
        )
        val playerId = Uuid.random()
        val turn = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        fixtures.gameRepo.setGame(turn.copy(tableState = turn.tableState.copy(tileWall = TileWall(emptyList()))))
        val started = fixtures.decisionTimerManager.reconcile(gameId).getValue(playerId).time
        val reserveUsed = 1.seconds
        assertTrue(started.reserveRemaining > reserveUsed * 2, "The test needs a reserve to spend: $started")
        fixtures.clock.now += started.baseRemaining + reserveUsed

        assertFailsWith<CancellationException> { fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand)) }
        assertIs<PendingGameTransition.ResolveExhaustedWall>(fixtures.gameRepo.getGame(gameId)?.pendingTransition)
        fixtures.coordinator.driveAutomatedPlayers(gameId)

        assertFalse(playerId in fixtures.decisionTimerManager.getStatuses(gameId))
        assertEquals(started.reserveRemaining - reserveUsed, fixtures.gameRepo.getGame(gameId)?.remainingReserveByPlayerId?.get(playerId))
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
        fixtures.clock.now += started.reserveRemaining
        assertEquals(emptyList(), fixtures.decisionTimerManager.claimTimedOutDecisions(onClaimed = { _, _ -> }))
        assertFalse(playerId in assertNotNull(fixtures.gameRepo.getGame(gameId)).forcedAutoPlayPlayerIds)
        fixtures.coordinator.driveAutomatedPlayers(gameId)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /**
     * 真人有計時的決策遇到牌山摸完、命令正常返回時：
     *
     * - 命令的計時校正退休這個決策的計時，寫回剛好用掉的保留時間。
     * - 以命令前讀到的局面送出的命令視為過期；舊計時之後到期也不會被認領，玩家不進入強制自動操作。
     * - 只結算一次；之後的推進不再結算。
     */
    @Test
    fun `a timed decision that records the wall exhaustion retires its timer on return`() = runTest {
        val fixtures = Fixtures(
            extraCommandHandlers = { registry -> registry.register(definition = recordingWallHandler { _, _, _ -> Outcome.Success(Unit) }) },
            ruleModuleDecorator = { it },
        )
        val playerId = Uuid.random()
        val turn = forcedTurn(playerId).copy(forcedAutoPlayPlayerIds = emptySet())
        fixtures.gameRepo.setGame(turn.copy(tableState = turn.tableState.copy(tileWall = TileWall(emptyList()))))
        val started = fixtures.decisionTimerManager.reconcile(gameId).getValue(playerId).time
        val reserveUsed = 1.seconds
        assertTrue(started.reserveRemaining > reserveUsed * 2, "The test needs a reserve to spend: $started")
        fixtures.clock.now += started.baseRemaining + reserveUsed
        val decidedOn = assertNotNull(fixtures.coordinator.readGame(gameId))

        val result = fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand))

        assertIs<GameError.WallExhausted>(assertIs<Outcome.Error<GameError>>(result.outcome).error)
        assertEquals(CommandFollowUp.Completed, result.followUp)
        assertFalse(playerId in fixtures.decisionTimerManager.getStatuses(gameId))
        assertEquals(started.reserveRemaining - reserveUsed, fixtures.gameRepo.getGame(gameId)?.remainingReserveByPlayerId?.get(playerId))
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
        assertNull(fixtures.coordinator.dispatchOnBehalf(gameId, playerId, GameCommand.Extension(ScriptedCommand), expected = decidedOn))
        fixtures.clock.now += started.reserveRemaining
        assertEquals(emptyList(), fixtures.decisionTimerManager.claimTimedOutDecisions(onClaimed = { _, _ -> }))
        assertFalse(playerId in assertNotNull(fixtures.gameRepo.getGame(gameId)).forcedAutoPlayPlayerIds)
        fixtures.coordinator.driveAutomatedPlayers(gameId)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /**
     * 強制自動操作的玩家輪到摸牌、牌山已摸完：代摸只記錄牌山摸完，記錄的寫入與之前的寫入都不套用完成標記（強制名單與本局活動不變），
     * 只有一張記錄回執；只有這一個命令進入寫入（沒有寫入的後備命令不在這裡觀察）；這一步繼續並只結算一次。
     */
    @Test
    fun `a forced draw that records the wall exhaustion applies no completion mark`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val forced = forcedDraw(playerId)
        val before = forced.copy(tableState = forced.tableState.copy(tileWall = TileWall(emptyList())))
        fixtures.gameRepo.setGame(before)
        assertTrue(playerId in before.forcedAutoPlayPlayerIds)
        val receipts = mutableListOf<VenueCommitReceipt>()
        val commands = mutableSetOf<CommandWriteGuard>()
        fixtures.gameRepo.beforeWrite = { currentCoroutineContext()[CommandWriteGuard]?.let { commands += it } }

        val continued = collectingCommitReceipts(onReceipt = { if (it.venueId == gameId) receipts += it }) {
            fixtures.coordinator.advanceAutomatedPlayerStep(gameId)
        }

        assertTrue(continued)
        val recorded = receipts.single { it.kind == VenueWriteKind.EXHAUSTED_WALL }
        val beforeRecording = checkNotNull(recorded.before)
        // 記錄之前的寫入（計時校正）也沒有套用完成標記。
        receipts.takeWhile { it !== recorded }.forEach { earlier ->
            assertEquals(before.forcedAutoPlayPlayerIds, earlier.after?.forcedAutoPlayPlayerIds)
            assertEquals(before.roundActivity, earlier.after?.roundActivity)
        }
        assertEquals(before.forcedAutoPlayPlayerIds, beforeRecording.forcedAutoPlayPlayerIds)
        assertEquals(before.roundActivity, beforeRecording.roundActivity)
        val revision = beforeRecording.nextDecisionRevision()
        assertEquals(beforeRecording.copy(pendingTransition = PendingGameTransition.ResolveExhaustedWall(revision), decisionRevision = revision), recorded.after)
        assertEquals(1, commands.size, "Only the forced draw should enter a command write.")
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /**
     * 經預期決策入口送出、處理器記錄牌山摸完之後的各種返回：
     *
     * - 包成成功、回報可後備代打的錯誤、回報 [GameError.InvalidMatchProgression]、攔下第二筆寫入的拒絕。
     * - 公開結果一律是寫入前局面的牌山摸完，命令不算已套用，接續完成，只結算一次，沒有中止。
     * - 命令只有一張記錄牌山摸完的回執，處理器只執行一次。
     * - 攔下的拒絕原因是已記錄牌山摸完。
     */
    @Test
    fun `the expected decision entry keeps the recorded wall exhaustion whatever the handler returns`() = runTest {
        for (case in listOf("success", "fallback error", "invalid progression", "caught rejection")) {
            var calls = 0
            var rejection: CommandWriteRejection? = null
            val fixtures = Fixtures(
                extraCommandHandlers = { registry ->
                    registry.register(
                        definition = recordingWallHandler { context, gameId, playerId ->
                            calls++
                            when (case) {
                                "success" -> Outcome.Success(Unit)
                                "fallback error" -> Outcome.Error(GameError.UnsupportedAction(gameId, playerId))
                                "invalid progression" -> Outcome.Error(GameError.InvalidMatchProgression(gameId, "test contradiction"))
                                else -> {
                                    runCatching { context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction), NEXT_COMBO) }
                                    rejection = currentCoroutineContext()[CommandWriteGuard]?.rejection
                                    Outcome.Success(Unit)
                                }
                            }
                        },
                    )
                },
            )
            val playerId = Uuid.random()
            val before = Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0))
            fixtures.gameRepo.setGame(before)
            val receipts = mutableListOf<VenueCommitReceipt>()
            val commandTransactions = fixtures.gameRepo.countCommandTransactionsAfterRecording()

            val result = collectingCommitReceipts(onReceipt = { if (it.venueId == gameId) receipts += it }) {
                fixtures.coordinator.dispatchOnBehalf(gameId, playerId, GameCommand.Extension(ScriptedCommand), expected = assertNotNull(fixtures.coordinator.readGame(gameId)))
            }

            assertNotNull(result, case)
            assertEquals(1, commandTransactions.value, "Only the recording write should commit inside the command: $case")
            assertEquals(Outcome.Error(GameError.WallExhausted(gameId, RoundDecisionBasis.of(before))), result.outcome, case)
            assertFalse(result.applied, case)
            assertEquals(CommandFollowUp.Completed, result.followUp, case)
            assertEquals(receipts.first(), receipts.single { it.kind == VenueWriteKind.EXHAUSTED_WALL }, case)
            assertEquals(1, calls, case)
            assertEquals(if (case == "caught rejection") CommandWriteRejection.EXHAUSTED_WALL_RECORDED else null, rejection, case)
            assertEquals(0, fixtures.abortCount, case)
            fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
        }
    }

    /**
     * 命令先有一筆一般寫入、再記錄牌山摸完：回執依序是一般寫入與記錄的寫入，兩者前後相接；命令算已套用，
     * 公開結果是記錄那一筆寫入前局面的牌山摸完，只結算一次。
     */
    @Test
    fun `an earlier regular write before the recording makes the command applied`() = runTest {
        val fixtures = Fixtures(
            extraCommandHandlers = { registry ->
                registry.register(
                    definition = scriptedHandler { context, gameId, playerId ->
                        context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction), NEXT_COMBO)
                        context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction)) { game -> Outcome.Error(game.wallExhausted) }
                    },
                )
            },
        )
        val playerId = Uuid.random()
        fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
        val receipts = mutableListOf<VenueCommitReceipt>()

        val result = collectingCommitReceipts(onReceipt = { if (it.venueId == gameId) receipts += it }) {
            fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand))
        }

        val (regular, recorded) = receipts.take(2)
        assertEquals(listOf(VenueWriteKind.REGULAR, VenueWriteKind.EXHAUSTED_WALL), listOf(regular.kind, recorded.kind))
        assertEquals(regular.after, recorded.before)
        assertEquals(1, receipts.count { it.kind == VenueWriteKind.EXHAUSTED_WALL })
        assertEquals(Outcome.Error(GameError.WallExhausted(gameId, RoundDecisionBasis.of(checkNotNull(recorded.before)))), result.outcome)
        assertTrue(result.applied)
        fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
    }

    /**
     * 處理器沒有寫入、只回報目前局面的牌山摸完：沒有意圖、沒有回執、沒有結算。
     *
     * - 經預期決策入口時視為過期，回傳 `null`。
     * - 經一般入口時照原樣回報。
     */
    @Test
    fun `a bare matching wall exhaustion report records nothing`() = runTest {
        for (expectedEntry in listOf(true, false)) {
            val playerId = Uuid.random()
            val before = Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0))
            val reported = GameError.WallExhausted(gameId, RoundDecisionBasis.of(before))
            val fixtures = Fixtures(extraCommandHandlers = { registry -> registry.register(definition = scriptedHandler { _, _, _ -> Outcome.Error(reported) }) })
            fixtures.gameRepo.setGame(before)
            val receipts = mutableListOf<VenueCommitReceipt>()

            val result = collectingCommitReceipts(onReceipt = { if (it.venueId == gameId) receipts += it }) {
                if (expectedEntry) {
                    fixtures.coordinator.dispatchOnBehalf(gameId, playerId, GameCommand.Extension(ScriptedCommand), expected = assertNotNull(fixtures.coordinator.readGame(gameId)))
                } else {
                    fixtures.coordinator.dispatch(gameId, playerId, GameCommand.Extension(ScriptedCommand))
                }
            }

            if (expectedEntry) assertNull(result) else assertEquals(Outcome.Error(reported), assertNotNull(result).outcome)
            assertEquals(emptyList(), receipts, "expected entry: $expectedEntry")
            assertEquals(before, fixtures.gameRepo.getGame(gameId), "expected entry: $expectedEntry")
            fixtures.assertNoSettlement()
        }
    }

    /**
     * 會在牌山摸完時記錄意圖的一種命令。
     *
     * @property name 案例名稱。
     * @property fixtures 建立這個案例的測試環境。
     * @property seed 放入對局，回傳送出命令的玩家與命令。
     */
    private class ExhaustingProducer(
        val name: String,
        val fixtures: () -> Fixtures,
        val seed: suspend (Fixtures) -> Pair<Uuid, GameCommand>,
    )

    /** 六種會記錄牌山摸完的命令：摸牌、暗槓、拔北、捨牌反應的明槓、搶槓全員放過與擴充動作。 */
    private fun exhaustingProducers(): List<ExhaustingProducer> {
        val pullNorth = scriptedHandler { context, gameId, playerId -> context.declareTileSetAside(gameId, playerId, RIICHI_PULL_NORTH_GAME_ACTION) }
        val applyAction = scriptedHandler { context, gameId, playerId ->
            context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction)) { game -> Outcome.Error(game.wallExhausted) }
        }
        return listOf(
            ExhaustingProducer("draw", { Fixtures() }) { fixtures ->
                val playerId = Uuid.random()
                fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
                playerId to GameCommand.Draw
            },
            ExhaustingProducer("closed kan", { Fixtures() }) { fixtures ->
                val playerId = Uuid.random()
                val easts = List(4) { FakeIdentifiedTileFactory.create(Tile.Honor.East) }
                val player = FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST, hand = Hand(tiles = easts.take(3), lastDrawn = easts[3]))
                fixtures.gameRepo.setTableState(
                    state = FakeRiichiTableStateFactory.create(
                        id = gameId,
                        players = listOf(player, FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)),
                        config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
                        currentPlayerIndex = 0,
                        components = riichiTableComponents(potPoints = 0),
                    ),
                )
                playerId to GameCommand.Kan(GameAction.KanType.CLOSED_KAN, easts[3].id)
            },
            ExhaustingProducer("north pull", { Fixtures(extraCommandHandlers = { it.register(definition = pullNorth) }) }) { fixtures ->
                val playerId = Uuid.random()
                val north = FakeIdentifiedTileFactory.create(Tile.Honor.North)
                val dots = listOf(1, 5).map { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, it)) }
                val puller = FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST, hand = Hand(tiles = dots, lastDrawn = north), components = riichiDeclarationComponents())
                val bystanders = listOf(Wind.SOUTH, Wind.WEST).map { seat ->
                    FakeMahjongPlayerFactory.create(initialSeat = seat, hand = Hand(tiles = listOf(FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 9)))), components = riichiDeclarationComponents())
                }
                fixtures.gameRepo.setTableState(
                    state = FakeRiichiTableStateFactory.create(
                        id = gameId,
                        players = listOf(puller) + bystanders,
                        config = ThreePlayerRiichiRuleConfig(),
                        currentPlayerIndex = 0,
                        components = riichiTableComponents(potPoints = 0),
                    ),
                )
                playerId to GameCommand.Extension(ScriptedCommand)
            },
            ExhaustingProducer("open kan", { Fixtures() }) { fixtures ->
                val discarderId = Uuid.random()
                val respondentId = Uuid.random()
                val whites = List(3) { FakeIdentifiedTileFactory.create(Tile.Honor.White) }
                val table = discardReactionTable(discarderId, respondentId, Hand(tiles = whites)).copy(components = riichiTableComponents(potPoints = 0))
                fixtures.gameRepo.setTableState(table)
                val reaction = checkNotNull(table.pendingReaction)
                respondentId to GameCommand.RespondToDiscard(GameAction.Kan(GameAction.KanType.OPEN_KAN, reaction.tileId, whites.map { it.id }), reaction.id)
            },
            ExhaustingProducer("robbing pass", { Fixtures() }) { fixtures ->
                val robberId = Uuid.random()
                val table = chankanTable(Uuid.random(), robberId, emptyList(), ronReadyHand())
                fixtures.gameRepo.setTableState(table)
                robberId to GameCommand.RespondToRobbing(GameAction.Pass, checkNotNull(table.pendingRobbingReaction).id)
            },
            ExhaustingProducer("extension action", { Fixtures(extraCommandHandlers = { it.register(definition = applyAction) }) }) { fixtures ->
                val playerId = Uuid.random()
                fixtures.gameRepo.setGame(Game(tableState = exhaustedWallTable(playerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0)))
                playerId to GameCommand.Extension(ScriptedCommand)
            },
        )
    }

    /**
     * 各種會記錄牌山摸完的命令正常返回時：
     *
     * - 公開結果是寫入前局面的牌山摸完，命令不算已套用，接續完成。
     * - 命令只有一張記錄牌山摸完的回執，前像是命令前的對局，後像只多了待處理的牌山摸完與下一個決策修訂。
     * - 接續只結算一次。
     */
    @Test
    fun `every producer reports the exhausted wall with one recording receipt`() = runTest {
        for (producer in exhaustingProducers()) {
            val fixtures = producer.fixtures()
            val (playerId, command) = producer.seed(fixtures)
            val before = checkNotNull(fixtures.gameRepo.getGame(gameId))
            val receipts = mutableListOf<VenueCommitReceipt>()

            val result = collectingCommitReceipts(onReceipt = { if (it.venueId == gameId) receipts += it }) {
                fixtures.coordinator.dispatch(gameId, playerId, command)
            }

            val revision = before.nextDecisionRevision()
            assertEquals(Outcome.Error(GameError.WallExhausted(gameId, RoundDecisionBasis.of(before))), result.outcome, producer.name)
            assertFalse(result.applied, producer.name)
            assertEquals(CommandFollowUp.Completed, result.followUp, producer.name)
            val recorded = receipts.single { it.kind == VenueWriteKind.EXHAUSTED_WALL }
            assertEquals(recorded, receipts.first(), producer.name)
            assertEquals(before, recorded.before, producer.name)
            assertEquals(before.copy(pendingTransition = PendingGameTransition.ResolveExhaustedWall(revision), decisionRevision = revision), recorded.after, producer.name)
            fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
        }
    }

    /**
     * 各種會記錄牌山摸完的命令在記錄的寫入之後、返回之前被中斷時：
     *
     * - 對局只多了待處理的牌山摸完，沒有歷史事實、沒有結算。
     * - 恢復消費同一個意圖，期間沒有任何在命令守門下嘗試的寫入，各家的手牌不變，只結算一次。
     */
    @Test
    fun `every producer interrupted after recording leaves the intent to recovery`() = runTest {
        for (producer in exhaustingProducers()) {
            val fixtures = producer.fixtures()
            val (playerId, command) = producer.seed(fixtures)
            val before = checkNotNull(fixtures.gameRepo.getGame(gameId))
            val historyBefore = fixtures.gameRepo.historyDrafts.size
            fixtures.interruptOnceAfterWriting { it?.pendingTransition is PendingGameTransition.ResolveExhaustedWall }

            assertFailsWith<CancellationException>(producer.name) { fixtures.coordinator.dispatch(gameId, playerId, command) }

            val revision = before.nextDecisionRevision()
            assertEquals(before.copy(pendingTransition = PendingGameTransition.ResolveExhaustedWall(revision), decisionRevision = revision), fixtures.gameRepo.getGame(gameId), producer.name)
            assertEquals(historyBefore, fixtures.gameRepo.historyDrafts.size, producer.name)
            fixtures.assertNoSettlement()
            var commandWrites = 0
            fixtures.gameRepo.beforeWrite = { if (currentCoroutineContext()[CommandWriteGuard] != null) commandWrites++ }

            assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId), producer.name)
            assertEquals(0, commandWrites, "Recovery should not attempt a command write: ${producer.name}")
            val resumed = checkNotNull(fixtures.gameRepo.getGame(gameId))
            assertEquals(before.tableState.roundSerial, resumed.tableState.roundSerial, producer.name)
            assertEquals(before.tableState.players.map { it.hand }, resumed.tableState.players.map { it.hand }, producer.name)
            fixtures.assertSingleSettlement(RoundSettlementKind.DRAW)
        }
    }

    /**
     * 建立 [ScriptedCommand] 的處理器：先以不改變桌況的動作回報目前局面的牌山摸完，再執行 [after]。
     *
     * @param after 回報之後執行的內容，回傳處理器的結果。
     * @return 處理器定義。
     */
    private fun recordingWallHandler(
        after: suspend (context: ExtensionGameCommandContext, gameId: Uuid, playerId: Uuid) -> Outcome<Unit, GameError>,
    ) = scriptedHandler { context, gameId, playerId ->
        context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction)) { game -> Outcome.Error(game.wallExhausted) }
        after(context, gameId, playerId)
    }

    /**
     * 命令記錄牌山摸完之後，在命令之外（接續或恢復）第一次寫入對局時執行一次 [action]。
     *
     * @receiver 測試的資料倉庫。
     * @param action 要執行的動作。
     */
    private fun FakeGameRepository.afterFollowUpUpdate(action: suspend () -> Unit) {
        afterUpdateGame = {
            if (currentCoroutineContext()[CommandWriteGuard] == null && peekGame(gameId)?.pendingTransition is PendingGameTransition.ResolveExhaustedWall) {
                afterUpdateGame = null
                action()
            }
        }
    }

    /**
     * 計算命令之內（有命令守門）、提交之後意圖仍掛著的寫入交易次數，包括記錄那一筆。接續消費意圖之後的寫入不計。
     *
     * @receiver 測試的資料倉庫。
     * @return 目前的次數。
     */
    private fun FakeGameRepository.countCommandTransactionsAfterRecording(): Ref<Int> {
        val count = Ref(0)
        afterUpdateGame = {
            if (currentCoroutineContext()[CommandWriteGuard] != null && peekGame(gameId)?.pendingTransition is PendingGameTransition.ResolveExhaustedWall) count.value++
        }
        return count
    }

    /** 排定一般流局結算的寫入提交後丟出一次歸屬於規則的契約違反。 */
    private fun Fixtures.failOnDrawSettlementSchedule() {
        gameRepo.afterUpdateGame = {
            if (gameRepo.peekGame(gameId)?.pendingTransition == PendingGameTransition.SettleExhaustiveDraw) {
                gameRepo.afterUpdateGame = null
                throw RuleContractViolationException(reasonId = GameAbortReasonIds.RULE_EXECUTION_FAILED, diagnostic = "test follow up violation")
                    .also { it.attributeToRule(gameRepo.getGameVersioned(gameId)) }
            }
        }
    }

    /**
     * 排定一般流局結算的寫入提交後丟出一次失敗：外層歸屬記錄牌山摸完時的局面，內層原因是歸屬排定之後局面的規則契約違反。
     *
     * @return 丟出時排定之後的對局；還沒丟出時為 null。
     */
    private fun Fixtures.failOnDrawSettlementScheduleWithNestedCause(): Ref<Game?> {
        val scheduled = Ref<Game?>(null)
        var recorded: VersionedGame? = null
        gameRepo.afterUpdateGame = {
            val current = gameRepo.getGameVersioned(gameId)
            when (current.game?.pendingTransition) {
                is PendingGameTransition.ResolveExhaustedWall -> if (recorded == null) recorded = current
                PendingGameTransition.SettleExhaustiveDraw -> {
                    gameRepo.afterUpdateGame = null
                    scheduled.value = current.game
                    val cause = RuleContractViolationException(reasonId = GameAbortReasonIds.RULE_EXECUTION_FAILED, diagnostic = "test nested violation")
                        .also { it.attributeToRule(current) }
                    throw IllegalStateException("test wrapper", cause).also { it.attributeToRule(checkNotNull(recorded)) }
                }
                else -> Unit
            }
        }
        return scheduled
    }

    /**
     * 放入輪到 AI、牌山已摸完的兩人桌。
     *
     * @param aiId 莊家 AI。
     * @param strategyKey AI 使用的策略。
     * @param holdingDrawnTile AI 是否已摸入一張牌、輪到它打牌（會問策略）。否則輪到它摸牌。
     */
    private suspend fun Fixtures.seedExhaustedAiTurn(aiId: Uuid, strategyKey: String, holdingDrawnTile: Boolean = false) {
        val drawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5)).takeIf { holdingDrawnTile }
        val ai = FakeMahjongPlayerFactory.create(id = aiId, initialSeat = Wind.EAST, hand = Hand(lastDrawn = drawn), components = riichiDeclarationComponents())
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(ai, FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            tileWall = TileWall(emptyList()),
            currentPlayerIndex = 0,
        )
        gameRepo.setTableState(table, mapOf(aiId to strategyKey))
    }

    /** 驗證初次校正計時之後呈現才轉為忙碌時，一般 AI 與規則 AI 都不擷取、不問策略。 */
    @Test
    fun `presentation turning busy after the initial reconcile stops before asking a strategy`() = runTest {
        val turnStrategy = GatedStrategy()
        val turnFixtures = Fixtures(extraStrategies = mapOf(GATED_STRATEGY_KEY to turnStrategy), busyGate = BusyAfterReconcileGate())
        turnFixtures.seedAiTurn(aiId = Uuid.random(), strategyKey = GATED_STRATEGY_KEY)

        assertFalse(turnFixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        assertEquals(0, turnStrategy.calls)

        val ruleStrategy = GatedStrategy()
        val ruleFixtures = Fixtures(
            extraStrategies = mapOf(GATED_STRATEGY_KEY to ruleStrategy),
            ruleDecisionResolvers = confirmationResolvers(),
            busyGate = BusyAfterReconcileGate(),
        )
        val aiId = Uuid.random()
        ruleFixtures.seedRuleDecision(players = listOf(Uuid.random(), aiId), participants = listOf(aiId), strategyKeys = mapOf(aiId to GATED_STRATEGY_KEY))

        assertFalse(ruleFixtures.coordinator.advanceAutomatedPlayerStep(gameId))
        assertEquals(0, ruleStrategy.calls)
        assertNotNull(ruleFixtures.gameRepo.getGame(gameId)?.pendingRuleDecision)
    }

    /** 驗證呈現在初次校正計時之後轉忙時，規則 AI 不備齊資料，預設提交會失敗也不中止場次。 */
    @Test
    fun `presentation turning busy stops a rule ai before its capture`() = runTest {
        val fixtures = Fixtures(
            extraStrategies = mapOf(FIXED_RULE_DECISION_STRATEGY_KEY to FixedRuleDecisionStrategy),
            ruleDecisionResolvers = singleResolverRegistry(ThrowingFallbackResolver(IllegalStateException("fallback failed"))),
            busyGate = BusyAfterReconcileGate(),
        )
        val aiId = Uuid.random()
        fixtures.seedRuleDecision(players = listOf(Uuid.random(), aiId), participants = listOf(aiId), strategyKeys = mapOf(aiId to FIXED_RULE_DECISION_STRATEGY_KEY))

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertEquals(0, fixtures.abortCount)
        assertNotNull(fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision)
    }

    /** 驗證規則沒有解析器時，規則 AI 的自動步不進展，規則選擇維持等待，也不中止場次。 */
    @Test
    fun `a rule decision without a resolver keeps waiting`() = runTest {
        val fixtures = Fixtures(extraStrategies = mapOf(FIXED_RULE_DECISION_STRATEGY_KEY to FixedRuleDecisionStrategy))
        val aiId = Uuid.random()
        val seeded = fixtures.seedRuleDecision(players = listOf(Uuid.random(), aiId), participants = listOf(aiId), strategyKeys = mapOf(aiId to FIXED_RULE_DECISION_STRATEGY_KEY))

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertEquals(0, fixtures.abortCount)
        assertEquals(seeded, fixtures.gameRepo.getGame(gameId))
    }

    /** 驗證擷取時無法隔離的錯誤原樣外傳，不中止場次。 */
    @Test
    fun `a fatal capture failure propagates without aborting`() = runTest {
        val fixtures = Fixtures(
            extraStrategies = mapOf(FIXED_RULE_DECISION_STRATEGY_KEY to FixedRuleDecisionStrategy),
            ruleDecisionResolvers = singleResolverRegistry(ThrowingFallbackResolver(FatalTestError())),
        )
        val aiId = Uuid.random()
        fixtures.seedRuleDecision(players = listOf(Uuid.random(), aiId), participants = listOf(aiId), strategyKeys = mapOf(aiId to FIXED_RULE_DECISION_STRATEGY_KEY))

        assertFailsWith<FatalTestError> { fixtures.coordinator.advanceAutomatedPlayerStep(gameId) }

        assertEquals(0, fixtures.abortCount)
        assertNotNull(fixtures.gameRepo.getGame(gameId))
    }

    /** 驗證策略丟出無法隔離的錯誤時，錯誤原樣外傳，不改用後備命令，也不中止場次。 */
    @Test
    fun `a fatal strategy failure propagates without aborting`() = runTest {
        for (ruleDecision in listOf(false, true)) {
            val strategy = GatedStrategy(StrategyEnding.FAILS, failure = FatalTestError())
            strategy.release.complete(Unit)
            val fixtures = Fixtures(extraStrategies = mapOf(GATED_STRATEGY_KEY to strategy), ruleDecisionResolvers = confirmationResolvers())
            val aiId = Uuid.random()
            val seeded = if (ruleDecision) {
                fixtures.seedRuleDecision(players = listOf(Uuid.random(), aiId), participants = listOf(aiId), strategyKeys = mapOf(aiId to GATED_STRATEGY_KEY))
            } else {
                fixtures.seedAiTurn(aiId = aiId, strategyKey = GATED_STRATEGY_KEY)
            }

            assertFailsWith<FatalTestError>("rule decision: $ruleDecision") { fixtures.coordinator.advanceAutomatedPlayerStep(gameId) }

            assertEquals(0, fixtures.abortCount, "rule decision: $ruleDecision")
            assertEquals(seeded.tableState, fixtures.gameRepo.getGame(gameId)?.tableState, "rule decision: $ruleDecision")
        }
    }

    /** 驗證規則選擇中排在 AI 前的逾時真人先以預設提交完成，不問策略，成功後解除強制自動操作並記為逾時。 */
    @Test
    fun `a timed out human ahead of an ai submits the default without asking a strategy`() = runTest {
        val strategy = GatedStrategy()
        val fixtures = Fixtures(extraStrategies = mapOf(GATED_STRATEGY_KEY to strategy), ruleDecisionResolvers = confirmationResolvers())
        val humanId = Uuid.random()
        val aiId = Uuid.random()
        fixtures.seedRuleDecision(
            players = listOf(humanId, aiId),
            participants = listOf(humanId, aiId),
            strategyKeys = mapOf(aiId to GATED_STRATEGY_KEY),
            forced = setOf(humanId),
        )

        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        val updated = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(setOf(humanId), updated.pendingRuleDecision?.completedPlayerIds)
        assertTrue(humanId !in updated.forcedAutoPlayPlayerIds)
        assertEquals(RoundPlayerActivity(timedOutPlayerIds = setOf(humanId)), updated.roundActivity)
        assertEquals(0, strategy.calls)
    }

    /** 驗證規則選擇中排在逾時真人前的 AI 先問策略，真人等 AI 提交後才輪到。 */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `an ai ahead of a timed out human is asked first`() = runTest {
        val strategy = GatedStrategy()
        val fixtures = Fixtures(extraStrategies = mapOf(GATED_STRATEGY_KEY to strategy), ruleDecisionResolvers = confirmationResolvers())
        val humanId = Uuid.random()
        val aiId = Uuid.random()
        fixtures.seedRuleDecision(
            players = listOf(aiId, humanId),
            participants = listOf(aiId, humanId),
            strategyKeys = mapOf(aiId to GATED_STRATEGY_KEY),
            forced = setOf(humanId),
        )

        val step = async { fixtures.coordinator.advanceAutomatedPlayerStep(gameId) }
        runCurrent()
        assertTrue(strategy.entered.isCompleted)
        assertEquals(emptySet(), fixtures.gameRepo.getGame(gameId)?.pendingRuleDecision?.completedPlayerIds)
        strategy.release.complete(Unit)

        assertTrue(step.await())
        val updated = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(setOf(aiId), updated.pendingRuleDecision?.completedPlayerIds)
        assertTrue(humanId in updated.forcedAutoPlayPlayerIds)
    }

    /** 驗證同時在強制自動操作名單內的 AI 提交規則選擇後，解除名單；AI 的決策不記入本局活動。 */
    @Test
    fun `an ai in the forced list leaves it after its rule decision`() = runTest {
        val fixtures = Fixtures(
            extraStrategies = mapOf(FIXED_RULE_DECISION_STRATEGY_KEY to FixedRuleDecisionStrategy),
            ruleDecisionResolvers = confirmationResolvers(),
        )
        val aiId = Uuid.random()
        fixtures.seedRuleDecision(
            players = listOf(Uuid.random(), aiId),
            participants = listOf(aiId),
            strategyKeys = mapOf(aiId to FIXED_RULE_DECISION_STRATEGY_KEY),
            forced = setOf(aiId),
        )

        assertTrue(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        val updated = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertNull(updated.pendingRuleDecision)
        assertTrue(aiId !in updated.forcedAutoPlayPlayerIds)
        assertEquals(RoundPlayerActivity(), updated.roundActivity)
    }

    /** 驗證強制自動操作的提交過期時，這一步沒有進展：不解除強制自動操作、不記活動，也不接續換局。 */
    @Test
    fun `a stale forced auto play submission stops the step`() = runTest {
        val gate = BusyAfterReconcileGate(turnsBusy = false)
        val fixtures = Fixtures(busyGate = gate)
        val playerId = Uuid.random()
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(
                FakeMahjongPlayerFactory.create(id = playerId, initialSeat = Wind.EAST, hand = Hand(lastDrawn = FakeIdentifiedTileFactory.create(Tile.Honor.East))),
                FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH),
            ),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
        )
        fixtures.gameRepo.setGame(Game(tableState = table, flowConfig = GameFlowConfig(), forcedAutoPlayPlayerIds = setOf(playerId), matchSeed = testMatchSeed(0)))
        val changed = fixtures.changeBeforeSubmission(gate, ExternalChange.NEXT_ROUND)

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertEquals(changed(), fixtures.gameRepo.getGame(gameId))
        assertTrue(playerId in changed().forcedAutoPlayPlayerIds)
        assertEquals(RoundPlayerActivity(), changed().roundActivity)
    }

    /** 驗證真人自動設定的提交過期時，這一步沒有進展，也不記活動。 */
    @Test
    fun `a stale automatic control submission stops the step`() = runTest {
        val gate = BusyAfterReconcileGate(turnsBusy = false)
        val fixtures = Fixtures(busyGate = gate)
        val discarded = FakeIdentifiedTileFactory.create(Tile.Honor.South)
        val discarder = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST, discardPile = FakeDiscardPile().discardTile(discarded))
        val respondent = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.SOUTH,
            hand = Hand(tiles = List(2) { FakeIdentifiedTileFactory.create(Tile.Honor.South) } + FakeIdentifiedTileFactory.create(Tile.Honor.North)),
            components = riichiDeclarationComponents(),
        )
        fixtures.gameRepo.setGame(
            game = Game(
                tableState = FakeRiichiTableStateFactory.create(
                    id = gameId,
                    players = listOf(discarder, respondent),
                    config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
                    pendingReaction = PendingReaction(discarder.id, discarded.id, setOf(respondent.id), ronPlayerIds = emptySet(), id = Uuid.random()),
                ),
                flowConfig = GameFlowConfig(),
                enabledAutomaticControlIdsByPlayerId = mapOf(respondent.id to setOf(BuiltInAutomaticControlIds.DECLINE_CALLS)),
                matchSeed = testMatchSeed(0),
            ),
        )
        val changed = fixtures.changeBeforeSubmission(gate, ExternalChange.NEXT_ROUND)

        assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId))

        assertEquals(changed(), fixtures.gameRepo.getGame(gameId))
        assertNotNull(changed().tableState.pendingReaction)
        assertEquals(RoundPlayerActivity(), changed().roundActivity)
    }

    /**
     * 以受測環境的倉庫、規則與呈現建立強制結束本局的用例。
     *
     * @param resolvers 規則選擇的解析器，應與受測環境相同。
     * @param busyGate 呈現忙碌查詢，應與受測環境給協調器的相同。
     * @return 用例。
     */
    private fun Fixtures.forceEndRoundUseCase(
        resolvers: RuleDecisionResolverRegistry = RuleDecisionResolverRegistry().apply { freeze() },
        busyGate: GamePresentationBusyGate = presentationBusyGate,
    ): ForceEndRoundUseCase = ForceEndRoundUseCase(
        gameRepository = gameRepo,
        moduleRegistry = moduleRegistry,
        resolverRegistry = resolvers,
        presentationPublisher = presentationPublisher,
        presentationBusyGate = busyGate,
        drawPresentation = ExhaustiveDrawSettlementPresentationService(presentationPublisher, moduleRegistry),
        failurePolicy = ExtensionFailurePolicy.Default,
    )

    /**
     * 建立輪到 AI 打牌的兩人桌。
     *
     * @param aiId 剛摸牌、該打牌的 AI。
     * @param strategyKey AI 的策略識別碼。
     * @return 寫入倉庫的遊戲。
     */
    private suspend fun Fixtures.seedAiTurn(aiId: Uuid, strategyKey: String): Game {
        val ai = FakeMahjongPlayerFactory.create(
            id = aiId,
            initialSeat = Wind.EAST,
            hand = Hand(lastDrawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5))),
            components = riichiDeclarationComponents(),
        )
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(ai, FakeMahjongPlayerFactory.create(initialSeat = Wind.SOUTH)),
            config = RiichiRuleConfig(),
            tileWall = TileWall(listOf(FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 9)))),
            currentPlayerIndex = 0,
        )
        gameRepo.setTableState(table, mapOf(aiId to strategyKey))
        return assertNotNull(gameRepo.getGame(gameId))
    }

    /**
     * 把 [game] 改成正在等待續打的和牌呈現，模擬和牌後本局繼續的寫入剛提交、呈現還沒排入。
     *
     * @param game 本局進行中的對局。
     * @param claimed 是否登記為提交它的工作仍在接續。
     * @return 寫入倉庫的對局。
     */
    private fun Fixtures.awaitContinuation(game: Game, claimed: Boolean = true): Game {
        val waiting = game.copy(
            pendingTransition = PendingGameTransition.AwaitContinuationPresentation(game.nextDecisionRevision()),
            decisionRevision = game.nextDecisionRevision(),
        )
        gameRepo.setGame(waiting)
        if (claimed) roundConclusionClaims.add(RoundConclusionCredential.of(waiting, 0L))
        return waiting
    }

    /**
     * 建立正在等待確認的規則選擇。
     *
     * @param players 依座位排列的玩家。
     * @param participants 需要確認的玩家。
     * @param strategyKeys AI 玩家的策略識別碼。
     * @param forced 強制自動操作中的玩家。
     * @param id 場地識別碼。
     * @return 寫入倉庫的遊戲。
     */
    private fun Fixtures.seedRuleDecision(
        players: List<Uuid>,
        participants: List<Uuid>,
        strategyKeys: Map<Uuid, String>,
        forced: Set<Uuid> = emptySet(),
        id: Uuid = gameId,
    ): Game {
        val seats = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH)
        val game = Game(
            tableState = FakeRiichiTableStateFactory.create(
                id = id,
                players = players.mapIndexed { index, playerId -> FakeMahjongPlayerFactory.create(id = playerId, initialSeat = seats[index]) },
                config = RiichiRuleConfig(),
                currentPlayerIndex = 0,
            ),
            aiPlayerStrategyKeys = strategyKeys,
            flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
            pendingRuleDecision = PendingRuleDecision.open(
                step = RuleDecisionStep(
                    stepId = "test:confirm",
                    stepIndex = 0,
                    inputSpecsByPlayerId = participants.associateWith { RuleDecisionInputSpec.Confirmation },
                ),
                timing = RuleDecisionTiming.ROUND_START,
            ),
            forcedAutoPlayPlayerIds = forced,
            matchSeed = testMatchSeed(0),
        )
        gameRepo.setGame(game)
        return game
    }

    /**
     * 不經任何條件範圍，直接改變權威遊戲，模擬另一個入口的寫入。
     *
     * @param change 要套用的改變。
     * @return 改變後的遊戲。
     */
    private suspend fun Fixtures.changeGame(change: ExternalChange): Game {
        val changed = change.apply(assertNotNull(gameRepo.getGame(gameId)))
        gameRepo.setGame(changed)
        return changed
    }

    /**
     * 規則 AI 擷取時規則失敗、以擷取時的對局中止的測試依賴。
     *
     * @param beforeAbort 中止判定前執行的動作。
     * @return 測試依賴。
     */
    private fun failingRuleCaptureFixtures(beforeAbort: suspend () -> Unit = {}): Fixtures = Fixtures(
        extraStrategies = mapOf(FIXED_RULE_DECISION_STRATEGY_KEY to FixedRuleDecisionStrategy),
        ruleDecisionResolvers = singleResolverRegistry(ThrowingFallbackResolver(IllegalStateException("fallback failed"))),
        beforeAbort = beforeAbort,
    )

    /**
     * 寫入一局只有 AI 參與、擷取時規則會失敗的規則選擇，見 [failingRuleCaptureFixtures]。
     */
    private fun Fixtures.seedFailingRuleCapture() {
        val aiId = Uuid.random()
        seedRuleDecision(players = listOf(Uuid.random(), aiId), participants = listOf(aiId), strategyKeys = mapOf(aiId to FIXED_RULE_DECISION_STRATEGY_KEY))
    }

    /**
     * 在之後第 [readsBeforeChange] 次讀取遊戲後，從推進鏈之外寫入一筆純校正，只寫一次。場地已沒有對局時不寫。
     *
     * @param readsBeforeChange 寫入前要經過的讀取次數。
     */
    private fun Fixtures.correctAfterReads(readsBeforeChange: Int) {
        var reads = 0
        gameRepo.afterGetGame = {
            if (++reads == readsBeforeChange) {
                gameRepo.afterGetGame = null
                gameRepo.peekGame(gameId)?.let { current -> gameRepo.setGame(current.copy(automaticControlRevision = current.automaticControlRevision + 1)) }
            }
        }
    }

    /**
     * 在之後第 [readsBeforeChange] 次讀取遊戲後改成 [changed]，只改一次。
     *
     * @param readsBeforeChange 改變前要經過的讀取次數。
     * @param changed 改變後的遊戲。
     */
    private fun Fixtures.changeAfterReads(readsBeforeChange: Int, changed: Game) {
        var reads = 0
        gameRepo.afterGetGame = {
            if (++reads == readsBeforeChange) {
                gameRepo.afterGetGame = null
                gameRepo.setGame(changed)
            }
        }
    }

    /**
     * 場地目前的對局正在等 [playerId] 做的決策。
     *
     * @param playerId 玩家。
     * @return 決策。沒有對局或沒有在等他時為 null。
     */
    private suspend fun Fixtures.decisionOf(playerId: Uuid): PlayerDecisionIdentity? = gameRepo.getGame(gameId)?.playerDecisionIdentity(playerId, PlayerActionContextResolver())

    /**
     * 執行 [dispatch]，找出第一筆讓桌況改變的權威寫入，也就是命令本身的寫入。之前的寫入（例如計時校正）不改變桌況。
     *
     * @param dispatch 送出命令，必須成功。
     * @return 這筆寫入從 1 起算的序號，以及它開始之前讀取對局的次數。
     */
    private suspend fun Fixtures.locateCommandWrite(dispatch: suspend () -> GameCommandResult): Pair<Int, Int> {
        val seededTable = checkNotNull(gameRepo.peekGame(gameId)).tableState
        val readsAtStart = gameRepo.getGameCallCount
        val readsAtWrites = mutableListOf<Int>()
        val tablesBeforeWrites = mutableListOf<TableState?>()
        gameRepo.beforeWrite = {
            readsAtWrites += gameRepo.getGameCallCount - readsAtStart
            tablesBeforeWrites += gameRepo.peekGame(gameId)?.tableState
        }
        assertEquals(Outcome.Success(Unit), dispatch().outcome)
        gameRepo.beforeWrite = null
        val tablesAfterWrites = tablesBeforeWrites.drop(1) + gameRepo.peekGame(gameId)?.tableState
        val index = tablesAfterWrites.indexOfFirst { it != seededTable }
        check(index >= 0) { "The command never changed the table." }
        return (index + 1) to readsAtWrites[index]
    }

    /**
     * 在第 [writeIndex] 筆權威寫入開始、讀取對局之前，把場地換成 [replacement]。
     *
     * @param writeIndex 從 1 起算的寫入序號。
     * @param replacement 換上的對局。null 時移除場地的對局。
     */
    private fun Fixtures.replaceBeforeWrite(writeIndex: Int, replacement: Game?) {
        var writes = 0
        gameRepo.beforeWrite = {
            if (++writes == writeIndex) {
                gameRepo.beforeWrite = null
                if (replacement == null) gameRepo.removeGame(gameId) else gameRepo.setGame(replacement)
            }
        }
    }

    /**
     * 在恢復流程之後的下一次呈現忙碌查詢時改變權威遊戲。
     *
     * 沒有待完成流程時，恢復流程會檢查兩次續打的和牌呈現。第二次之後的下一次忙碌查詢，在代打或自動設定已依讀到的遊戲
     * 決定命令、提交之前；沒有這類命令而輪到 AI 打牌時，則在讀取 AI 擷取所依據的遊戲之前。
     *
     * @param gate 協調器使用的呈現忙碌查詢。
     * @param change 要套用的改變。
     * @return 取得改變後遊戲的函式，改變發生後才可呼叫。
     */
    private fun Fixtures.changeBeforeSubmission(gate: BusyAfterReconcileGate, change: ExternalChange): () -> Game {
        var changed: Game? = null
        var continuingWinChecks = 0
        gate.onContinuingWinCheck = {
            continuingWinChecks++
            if (continuingWinChecks == 2) {
                gate.onContinuingWinCheck = null
                gate.onBusyCheck = {
                    gate.onBusyCheck = null
                    val current = checkNotNull(gameRepo.peekGame(gameId))
                    changed = change.apply(current).also(gameRepo::setGame)
                }
            }
        }
        return { checkNotNull(changed) { "The game should have been changed during the step." } }
    }

    /**
     * 只登記確認型解析器的規則選擇登記中心。
     *
     * @return 登記中心。
     */
    private fun confirmationResolvers(): RuleDecisionResolverRegistry = RuleDecisionResolverRegistry().apply { register(ConfirmationResolver) }

    /** 擷取後、提交前可能發生的外部改變。 */
    private enum class ExternalChange(val apply: (Game) -> Game) {
        /** 其他入口寫入並排定換局。 */
        OTHER_WRITE({ it.copy(automaticControlRevision = it.automaticControlRevision + 1, pendingTransition = PendingGameTransition.AdvanceRound) }),

        /** 已進入下一局。 */
        NEXT_ROUND({ it.copy(tableState = it.tableState.copy(roundSerial = it.tableState.roundSerial + 1)) }),

        /** 回到房間後，同一場地開始了新的一場。 */
        NEW_MATCH({ it.copy(matchId = Uuid.random()) }),
    }

    /** 策略等待後的結局。 */
    private enum class StrategyEnding {
        /** 正常給出結果。 */
        SUCCEEDS,

        /** 丟出可隔離的例外。 */
        FAILS,

        /** 一直不給結果，直到等待上限。 */
        TIMES_OUT,
    }

    /**
     * 計算呈現查詢次數；第 [writeAtCheck] 次查詢時轉為忙碌，並在同一刻從推進鏈之外寫入一筆純校正，模擬呈現開始時其他工作也寫入了場地。
     *
     * @property writeAtCheck 轉為忙碌的查詢序號。null 時只計數、一直閒置。
     * @property fixtures 取得測試依賴。
     * @property checks 已查詢的次數。
     * @property wrote 是否已寫入。
     */
    private class WriteWhenBusyGate(private val writeAtCheck: Int?, private val fixtures: () -> Fixtures) : GamePresentationBusyGate {
        var checks = 0
            private set
        var wrote = false
            private set

        override fun isBusy(gameId: Uuid): Boolean {
            if (wrote) return true
            if (++checks != writeAtCheck) return false
            val current = assertNotNull(fixtures().gameRepo.peekGame(gameId))
            fixtures().gameRepo.setGame(current.copy(automaticControlRevision = current.automaticControlRevision + 1))
            wrote = true
            return true
        }
    }

    /**
     * 等測試放行才給結果的 AI 策略。
     *
     * @property ending 放行後的結局。
     * @property failure [StrategyEnding.FAILS] 時丟出的失敗。
     * @property entered 策略第一次被呼叫時完成。
     * @property release 測試放行策略。
     * @property calls 被呼叫的次數。
     */
    private class GatedStrategy(
        private val ending: StrategyEnding = StrategyEnding.SUCCEEDS,
        private val failure: Throwable = IllegalStateException("strategy failed"),
    ) : MahjongAiStrategy {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0
            private set

        override suspend fun decideGameCommand(context: AiDecisionContext): GameCommand {
            awaitRelease()
            val lastDrawn = context.snapshot.players.first { it.id == context.selfId }.hand.lastDrawn
            return GameCommand.Discard(checkNotNull(lastDrawn).id)
        }

        override suspend fun decideRuleDecision(context: RuleDecisionAiContext): RuleDecisionSubmission {
            awaitRelease()
            return RuleDecisionSubmission.Confirmed
        }

        /** 等待放行，再依 [ending] 結束。 */
        private suspend fun awaitRelease() {
            calls++
            entered.complete(Unit)
            if (ending == StrategyEnding.TIMES_OUT) awaitCancellation()
            release.await()
            if (ending == StrategyEnding.FAILS) throw failure
        }
    }

    /**
     * 呈現忙碌查詢的替身：待完成流程的檢查時才轉為忙碌，也就是初次校正計時之後。
     *
     * @property turnsBusy 檢查時是否轉為忙碌。
     * @property onContinuingWinCheck 檢查時額外執行的動作。
     * @property onBusyCheck 呈現忙碌查詢時額外執行的動作。
     */
    private class BusyAfterReconcileGate(private val turnsBusy: Boolean = true) : GamePresentationBusyGate {
        private var busy = false
        var onContinuingWinCheck: (() -> Unit)? = null
        var onBusyCheck: (() -> Unit)? = null

        override fun isBusy(gameId: Uuid): Boolean {
            onBusyCheck?.invoke()
            return busy
        }

        override fun isPresentingContinuingWin(gameId: Uuid): Boolean {
            if (turnsBusy) busy = true
            onContinuingWinCheck?.invoke()
            return false
        }
    }

    /**
     * 有本局結算的呈現預備時視為忙碌的呈現查詢，對應平台在預備期間把對局標成忙碌。
     *
     * @property publisher 記錄預備的呈現替身。建立 [Fixtures] 後設定。
     * @property answers [isBusy] 每次的回答。
     */
    private class RoundConclusionReservationBusyGate : GamePresentationBusyGate {
        lateinit var publisher: FakeGamePresentationPublisher

        /** [isBusy] 每次的回答，依呼叫順序排列。 */
        val answers = mutableListOf<Boolean>()

        override fun isBusy(gameId: Uuid): Boolean = publisher.isRoundConclusionReserved(gameId).also { answers += it }

        override fun isBusyFor(gameId: Uuid, matchId: Uuid, excluding: PresentationReservation?): Boolean = if (excluding == null) isBusy(gameId) else publisher.isRoundConclusionReservedExcluding(gameId, excluding)

        override fun isPresentingContinuingWin(gameId: Uuid): Boolean = false
    }

    /**
     * 有開局呈現預備時視為忙碌的呈現查詢，對應平台在預備期間把對局標成忙碌。
     *
     * @property publisher 記錄預備的呈現替身。建立 [Fixtures] 後設定。
     */
    private class OpeningReservationBusyGate : GamePresentationBusyGate {
        lateinit var publisher: FakeGamePresentationPublisher

        override fun isBusy(gameId: Uuid): Boolean = publisher.isOpeningReservedExcluding(gameId, reservation = null)

        override fun isBusyFor(gameId: Uuid, matchId: Uuid, excluding: PresentationReservation?): Boolean = publisher.isOpeningReservedExcluding(gameId, excluding)
    }

    /**
     * 計算 [isBusy] 呼叫次數、永不忙碌的呈現查詢。每次校正計時與接續待完成流程都會先查一次。
     *
     * @property presentingContinuingWin 是否正在呈現繼續本局的胡牌。
     * @property onCheck 每次 [isBusy] 被呼叫時收到目前累計的次數。
     * @property busyChecks [isBusy] 被呼叫的次數。
     */
    private class CountingBusyGate(
        private val presentingContinuingWin: Boolean = false,
        private val onCheck: (Int) -> Unit = {},
    ) : GamePresentationBusyGate {
        var busyChecks = 0
            private set

        override fun isBusy(gameId: Uuid): Boolean {
            busyChecks++
            onCheck(busyChecks)
            return false
        }

        override fun isPresentingContinuingWin(gameId: Uuid): Boolean = presentingContinuingWin
    }

    /**
     * 第 [at] 次查詢時執行 [replace]，並從這一次起回報呈現忙碌的閘門。
     *
     * @property at 換場並開始忙碌的查詢序號，從 1 起算。
     * @property replace 換場的動作。
     */
    private class ReplacingBusyGate(private val at: Int, private val replace: () -> Unit) : GamePresentationBusyGate {
        /** 已查詢的次數。 */
        private var checks = 0

        override fun isBusy(gameId: Uuid): Boolean {
            if (++checks == at) replace()
            return checks >= at
        }

        override fun isPresentingContinuingWin(gameId: Uuid): Boolean = false
    }

    /**
     * 第 [firstBusyCheck] 次查詢起回報呈現忙碌的閘門。
     *
     * @property firstBusyCheck 第一次回報忙碌的查詢序號，從 1 起算。
     */
    private class BusyFromCheckGate(private val firstBusyCheck: Int) : GamePresentationBusyGate {
        /** 已查詢的次數。 */
        private var checks = 0

        override fun isBusy(gameId: Uuid): Boolean = ++checks >= firstBusyCheck

        override fun isPresentingContinuingWin(gameId: Uuid): Boolean = false
    }

    /** 不接受任何提交的規則選擇解析器，讓 AI 的提交與預設提交都不成立。 */
    private object RejectingResolver : RuleDecisionResolver {
        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

        override fun ruleDecisionConfig(ruleConfig: MahjongRuleConfig): RuleDecisionConfig = RuleDecisionConfig(30.seconds)

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = null

        override fun accepts(
            tableState: TableState,
            decision: PendingRuleDecision,
            playerId: Uuid,
            submission: RuleDecisionSubmission,
            ruleModule: MahjongRuleModule<*>,
        ): Boolean = false

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = RuleDecisionResolution(tableState, nextStep = null)
    }

    /**
     * 產生預設提交時丟出 [failure] 的規則選擇解析器，讓擷取失敗。
     *
     * @property failure 要丟出的失敗。
     */
    private class ThrowingFallbackResolver(private val failure: Throwable) : RuleDecisionResolver {
        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

        override fun ruleDecisionConfig(ruleConfig: MahjongRuleConfig): RuleDecisionConfig = RuleDecisionConfig(30.seconds)

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = null

        override fun fallbackSubmission(
            tableState: TableState,
            decision: PendingRuleDecision,
            playerId: Uuid,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionSubmission = throw failure

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = RuleDecisionResolution(tableState, nextStep = null)
    }

    /**
     * 保留其餘日麻行為，[failing] 為 true 時查詢可捨牌張丟出一般例外。
     *
     * @property delegate 提供其餘正常日麻行為的規則模組。
     * @property failing 是否讓查詢失敗。
     */
    private class DiscardableFailingRuleModule(
        private val delegate: RiichiRuleModule,
        private val failing: () -> Boolean,
    ) : MahjongRuleModule<RiichiRuleConfig> by delegate {
        override fun discardableTileIds(tableState: TableState, player: MahjongPlayer): Set<Uuid>? {
            check(!failing()) { "discardable tiles failed" }
            return delegate.discardableTileIds(tableState, player)
        }
    }

    /**
     * 只讓 AI 擷取使用的可見性投影丟出 [failure]，其餘照常。
     *
     * @property delegate 一般的可見性投影。
     * @property failure 投影時丟出的失敗。
     */
    private class FailingSnapshotPolicy(
        private val delegate: GameVisibilityPolicy,
        private val failure: Throwable,
    ) : GameVisibilityPolicy by delegate {
        override fun snapshotFor(game: Game, observerId: Uuid): TableStateSnapshot = throw failure
    }

    /** 沒有寫入就拒絕的測試用擴充命令。 */
    private data object EarlyRejectCommand : ExtensionGameCommand

    /**
     * 建立 [EarlyRejectCommand] 的處理器：先執行 [onExecute]，再不寫入地拒絕命令。
     *
     * @param onExecute 拒絕前執行的動作。
     * @return 處理器定義。
     */
    private fun earlyRejectHandler(onExecute: () -> Unit) = ExtensionGameCommandHandlerDefinition(EarlyRejectCommand::class) {
        object : ExtensionGameCommandHandler<EarlyRejectCommand> {
            override suspend fun execute(
                gameId: Uuid,
                playerId: Uuid,
                command: EarlyRejectCommand,
            ): Outcome<Unit, GameError> {
                onExecute()
                return Outcome.Error(GameError.UnsupportedAction(gameId, playerId))
            }
        }
    }

    /** 由測試指定執行內容的擴充命令。 */
    private data object ScriptedCommand : ExtensionGameCommand

    /**
     * 建立 [ScriptedCommand] 的處理器。
     *
     * @param run 以擴充命令的流程服務、對局與玩家執行命令。
     * @return 處理器定義。
     */
    private fun scriptedHandler(
        run: suspend (context: ExtensionGameCommandContext, gameId: Uuid, playerId: Uuid) -> Outcome<Unit, GameError>,
    ) = ExtensionGameCommandHandlerDefinition(ScriptedCommand::class) { context ->
        object : ExtensionGameCommandHandler<ScriptedCommand> {
            override suspend fun execute(
                gameId: Uuid,
                playerId: Uuid,
                command: ScriptedCommand,
            ): Outcome<Unit, GameError> = run(context, gameId, playerId)
        }
    }

    /** 不寫入、只回報指定錯誤的測試用擴充命令。 */
    private data object ReportingCommand : ExtensionGameCommand

    /**
     * 測試掛鉤寫下、測試本體讀取的值。
     *
     * @property value 目前的值。
     */
    private class Ref<T>(var value: T)

    /**
     * 建立 [ReportingCommand] 的處理器：讀取目前的對局，不寫入地回報 [error] 算出的錯誤。
     *
     * @param error 由目前的對局算出要回報的錯誤。
     * @return 處理器定義。
     */
    private fun reportingHandler(error: (ExtensionActionState) -> GameError) = ExtensionGameCommandHandlerDefinition(ReportingCommand::class) { context ->
        object : ExtensionGameCommandHandler<ReportingCommand> {
            override suspend fun execute(
                gameId: Uuid,
                playerId: Uuid,
                command: ReportingCommand,
            ): Outcome<Unit, GameError> = context.applyAction(gameId, playerId, GameAction.Extension(DoubleWriteAction)) { game ->
                Outcome.Error(error(game))
            }
        }
    }

    /** 失敗政策不會隔離的測試錯誤。 */
    private class FatalTestError : Error("fatal test error")

    /** 永遠不會給出結果、只在被取消時結束的 AI 策略。 */
    private object HangingStrategy : MahjongAiStrategy {
        override suspend fun decideGameCommand(context: AiDecisionContext): GameCommand = awaitCancellation()

        override suspend fun decideRuleDecision(context: RuleDecisionAiContext): RuleDecisionSubmission = awaitCancellation()
    }

    /** 決策中途被取消的 AI 策略。 */
    private object CancellingStrategy : MahjongAiStrategy {
        override suspend fun decideGameCommand(context: AiDecisionContext): GameCommand = throw CancellationException("cancelled while deciding")

        override suspend fun decideRuleDecision(context: RuleDecisionAiContext): RuleDecisionSubmission = throw CancellationException("cancelled while deciding")
    }

    /** 只完成規則選擇、不改變桌況的測試策略。 */
    private object FixedRuleDecisionStrategy : MahjongAiStrategy {
        override suspend fun decideGameCommand(context: AiDecisionContext): GameCommand {
            val lastDrawn = context.snapshot.players.first { it.id == context.selfId }.hand.lastDrawn
            return lastDrawn?.let { GameCommand.Discard(it.id) } ?: GameCommand.Draw
        }

        override suspend fun decideRuleDecision(context: RuleDecisionAiContext): RuleDecisionSubmission = RuleDecisionSubmission.Confirmed
    }

    /**
     * 每次都回傳同一個命令的 AI 策略。
     *
     * @property command 固定回傳的命令。
     */
    private class FixedCommandStrategy(private val command: GameCommand) : MahjongAiStrategy {
        /** 被呼叫的次數。 */
        var calls = 0
            private set

        override suspend fun decideGameCommand(context: AiDecisionContext): GameCommand {
            calls++
            return command
        }
    }

    /** 連續寫入兩次的擴充命令所宣告的動作。 */
    private data object DoubleWriteAction : ExtensionGameAction {
        override val id: String = "test:double_write"
    }

    /** 對同一局寫入兩次的測試用擴充命令。 */
    private data object DoubleWriteCommand : ExtensionGameCommand

    /**
     * 決策時可選擇先改變權威遊戲一次的 AI 策略，用來模擬 AI 思考期間其他入口修改了同一局。
     *
     * @property changesGameOnFirstCall 第一次被呼叫時是否改變權威遊戲。
     */
    private class ChangingGameStrategy(private val changesGameOnFirstCall: Boolean) : MahjongAiStrategy {
        /** 決策期間要改變的權威倉庫。建立 [Fixtures] 後設定。 */
        lateinit var gameRepo: FakeGameRepository

        /** [decideGameCommand] 的呼叫次數。 */
        var gameCommandCalls = 0
            private set

        /** [decideRuleDecision] 的呼叫次數。 */
        var ruleDecisionCalls = 0
            private set

        override suspend fun decideGameCommand(context: AiDecisionContext): GameCommand {
            gameCommandCalls++
            if (gameCommandCalls == 1) changeGame(context.snapshot.id)
            val tile = context.snapshot.players.first { it.id == context.selfId }.hand.lastDrawn
            return GameCommand.Discard(checkNotNull(tile).id)
        }

        override suspend fun decideRuleDecision(context: RuleDecisionAiContext): RuleDecisionSubmission {
            ruleDecisionCalls++
            if (ruleDecisionCalls == 1) changeGame(context.snapshot.id)
            return RuleDecisionSubmission.Confirmed
        }

        /**
         * 依測試設定增加自動操作修訂號，模擬權威遊戲已改變。
         *
         * @param gameId 欲改變的對局。
         */
        private suspend fun changeGame(gameId: Uuid) {
            if (!changesGameOnFirstCall) return
            gameRepo.updateGame(gameId) { game -> game?.copy(automaticControlRevision = game.automaticControlRevision + 1) to Unit }
        }
    }

    /** 收齊確認後不改桌況、也沒有下一步的規則選擇解析器。 */
    private object ConfirmationResolver : RuleDecisionResolver {
        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

        override fun ruleDecisionConfig(ruleConfig: MahjongRuleConfig): RuleDecisionConfig = RuleDecisionConfig(30.seconds)

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = null

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = RuleDecisionResolution(tableState, nextStep = null)
    }

    /**
     * 在指定時間點請第一位玩家確認的規則選擇解析器。收齊後不改桌況。
     *
     * @property timings 要開啟確認的時間點。
     * @property ruleModuleId 對應的規則模組 ID。
     */
    private class TimedConfirmationResolver(
        private val timings: Set<RuleDecisionTiming>,
        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI,
    ) : RuleDecisionResolver {

        override fun ruleDecisionConfig(ruleConfig: MahjongRuleConfig): RuleDecisionConfig = RuleDecisionConfig(30.seconds)

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = RuleDecisionStep(
            stepId = "test:confirm_${timing.name.lowercase()}",
            stepIndex = 0,
            inputSpecsByPlayerId = mapOf(tableState.players.first().id to RuleDecisionInputSpec.Confirmation),
        ).takeIf { timing in timings }

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = RuleDecisionResolution(tableState, nextStep = null)
    }

    /**
     * 在一般流局結算前請第一位玩家確認，確認後直接成立第一位玩家的自摸，由第二位玩家支付 [WIN_BEFORE_DRAW_POINTS]。
     *
     * @property ruleModuleId 套用的規則模組。
     * @property opensOnce 只在第一次一般流局結算前開啟確認，之後的流局直接結算。
     */
    private class WinBeforeDrawResolver(
        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI,
        private val opensOnce: Boolean = false,
    ) : RuleDecisionResolver {
        private var opened = false

        override fun ruleDecisionConfig(ruleConfig: MahjongRuleConfig): RuleDecisionConfig = RuleDecisionConfig(30.seconds)

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? {
            if (timing != RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW || (opensOnce && opened)) return null
            opened = true
            return RuleDecisionStep(
                stepId = "test:win_before_draw",
                stepIndex = 0,
                inputSpecsByPlayerId = mapOf(tableState.players.first().id to RuleDecisionInputSpec.Confirmation),
            )
        }

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution {
            val winner = tableState.players[0]
            val payer = tableState.players[1]
            return RuleDecisionResolution(
                tableState = tableState.copy(
                    players = tableState.players.map { player ->
                        when (player.id) {
                            winner.id -> player.copy(score = player.score + WIN_BEFORE_DRAW_POINTS).recordAction(GameAction.Tsumo)
                            payer.id -> player.copy(score = player.score - WIN_BEFORE_DRAW_POINTS)
                            else -> player
                        }
                    },
                    turnPhase = TurnPhase.RoundOver(RoundConclusion.Win(setOf(winner.id))),
                ),
                nextStep = null,
                win = RuleDecisionWin(
                    outcome = RuleDecisionWinOutcome(
                        outcomeId = "test:win_before_draw",
                        winnerPlayerIds = setOf(winner.id),
                        responsiblePlayerIds = setOf(payer.id),
                        winningTileId = Uuid.random(),
                        revealsWinnerHands = true,
                    ),
                    scoreDeltas = mapOf(winner.id to WIN_BEFORE_DRAW_POINTS, payer.id to -WIN_BEFORE_DRAW_POINTS),
                    extensionDetail = null,
                ),
            )
        }
    }

    /**
     * 在 [timing] 請第一位玩家確認，卻沒有提供選擇時間：開窗時違反規則契約。
     *
     * @property timing 開啟確認的時間點。
     */
    private class UntimedConfirmationResolver(private val timing: RuleDecisionTiming) : RuleDecisionResolver {
        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = RuleDecisionStep(
            stepId = "test:untimed_${timing.name.lowercase()}",
            stepIndex = 0,
            inputSpecsByPlayerId = mapOf(tableState.players.first().id to RuleDecisionInputSpec.Confirmation),
        ).takeIf { timing == this.timing }

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = RuleDecisionResolution(tableState, nextStep = null)
    }

    /**
     * 第一次在 [timing] 詢問規則時模擬中斷，之後不開任何選擇。
     *
     * @property timing 模擬中斷的時間點。
     * @property ruleModuleId 對應的規則模組 ID。
     */
    private class CancelOnceResolver(
        private val timing: RuleDecisionTiming,
        override val ruleModuleId: String,
    ) : RuleDecisionResolver {
        private var cancelled = false

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? {
            if (timing == this.timing && !cancelled) {
                cancelled = true
                throw CancellationException("interrupted while scheduling")
            }
            return null
        }

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = RuleDecisionResolution(tableState, nextStep = null)
    }

    /** 測試使用的策略識別碼與固定訊息。 */
    private companion object {
        /** 一次計時校正的呈現查詢次數：取得寫入之前一次，交易內再確認一次。 */
        const val RECONCILE_CHECKS = 2

        /** 一步開始到恢復流程讀到待完成流程為止的讀取次數：場次、步驟開始、校正後與恢復流程各一次。 */
        const val READS_BEFORE_RESUME = 4

        /** [WinBeforeDrawResolver] 成立的和牌點數。 */
        const val WIN_BEFORE_DRAW_POINTS = 8

        /** [ChangingGameStrategy] 的策略 key。 */
        const val CHANGING_STRATEGY_KEY = "test:changing_game"

        /** [FixedCommandStrategy] 的策略 key。 */
        const val FIXED_STRATEGY_KEY = "test:fixed_command"

        /** 把連莊數加一的寫入，同一局內一筆會生效的寫入。 */
        val NEXT_COMBO: (ExtensionActionState) -> Outcome<TableState, GameError> = { game -> Outcome.Success(game.tableState.copy(comboCount = game.tableState.comboCount + 1)) }

        /** 把局序加一的寫入，測試用的一筆會生效的寫入。 */
        val NEXT_ROUND_SERIAL: (ExtensionActionState) -> Outcome<TableState, GameError> = { game -> Outcome.Success(game.tableState.copy(roundSerial = game.tableState.roundSerial + 1)) }

        /** [CancellingStrategy] 的策略識別碼。 */
        const val CANCELLING_STRATEGY_KEY = "test:cancelling"

        /** 把任何失敗都當成可隔離的失敗政策，用來確認取消不靠失敗政策往外傳。 */
        val ISOLATE_EVERY_FAILURE = ExtensionFailurePolicy { true }

        /** [HangingStrategy] 的策略 key。 */
        const val HANGING_STRATEGY_KEY = "test:hanging"

        /** [FixedRuleDecisionStrategy] 的策略 key。 */
        const val FIXED_RULE_DECISION_STRATEGY_KEY = "test:fixed_rule_decision"

        /** [GatedStrategy] 的策略 key。 */
        const val GATED_STRATEGY_KEY = "test:gated"

        /** 中止收尾故障的例外訊息。 */
        const val ABORT_CLEANUP_MESSAGE = "abort cleanup failed"

        /** [ThrowingExhaustiveDrawRuleModule] 拋出的例外訊息。 */
        const val THROWING_RULE_MESSAGE = "exhaustive draw settlement failed"

        /**
         * AI 擷取使用的可見性投影。
         *
         * @param moduleRegistry 規則模組註冊中心。
         * @param failure 投影時丟出的失敗。為 null 時照常投影。
         * @return 可見性投影。
         */
        private fun aiVisibilityPolicy(moduleRegistry: MahjongModuleRegistry, failure: Throwable?): GameVisibilityPolicy {
            val policy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry)
            return failure?.let { FailingSnapshotPolicy(policy, it) } ?: policy
        }
    }
}

/** coordinator 計時整合測試使用的可控單調時間來源。 */
private class MutableMonotonicClock : MonotonicClock {
    /** 目前回傳的單調時間毫秒數。 */
    var now: Duration = Duration.ZERO

    /** 回傳測試指定的單調時間。 */
    override fun now(): Duration = now
}

/** 模擬交易提交後通知接收者時發生的不可隔離錯誤。 */
private class PostCommitFatalError : Error("post-commit fatal error")
