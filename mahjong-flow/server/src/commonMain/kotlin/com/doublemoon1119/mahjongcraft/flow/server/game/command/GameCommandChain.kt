package com.doublemoon1119.mahjongcraft.flow.server.game.command

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundDecisionBasis
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.game.service.PresentationReservation
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.abortIfCurrent
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.CleanupStepRunner
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.CommandCompletionMark
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.CommandWriteGuard
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.CommandWriteRejection
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ExpectedGameResult
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ExpectedGameWrittenTwiceException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameExpectation
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GuardedCommandResult
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.PresentationBusyDeferredException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.RuleFailureLedger
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VenueWorkSupersededException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VersionedGameReader
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.acceptsPlayerCommand
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.attributeToRule
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.checkVenueScopes
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.expectedMatchScopeFor
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.getGameVersioned
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.runGuardedCommand
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.stoppingWhenSuperseded
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedDecision
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedMatch
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.game.round.RoundConclusionFollowUp
import com.doublemoon1119.mahjongcraft.flow.server.game.round.RoundFollowUpResult
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueCommitReceipt
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteKind
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.collectingCommitReceipts
import kotlinx.coroutines.CancellationException
import kotlin.uuid.Uuid
/**
 * 命令與它的系統銜接：分派一個命令、接續它登記的本局收尾與牌山摸完，並把規則失敗換成條件中止。[GameFlowCoordinator] 的真人入口、
 * 代送入口與自動推進的一步都經這裡提交命令。
 *
 * 場次、推進鏈、規則失敗紀錄、本局收尾的登記與提交回執都在協程情境或參數中，不是這個物件的狀態。
 *
 * @property gameActionRouter 命令的路由入口。
 * @property gameRepository 權威對局數據倉庫。
 * @property roundConclusionFollowUp 本局結束的後續處理。
 * @property decisionAvailabilityService 校正決策計時，並判斷所有真人離線時的暫停。
 * @property presentationBusyGate 命令的寫入在交易內確認呈現閒置。
 * @property abortGameUseCase 依規則失敗的依據中止原場次。
 * @property failurePolicy 判斷失敗是否能隔離。
 * @property diagnostics 接收記錄牌山摸完之後沒有被採用的命令結果。
 * @property claims 命令與其後的銜接在本局收尾的登記範圍內執行。
 * @property humanCommandObserver 接收被採用的真人命令與它的來源。
 */
internal class GameCommandChain(
    private val gameActionRouter: GameActionRouter,
    private val gameRepository: GameRepository,
    private val roundConclusionFollowUp: RoundConclusionFollowUp,
    private val decisionAvailabilityService: GameDecisionAvailabilityService,
    private val presentationBusyGate: GamePresentationBusyGate,
    private val abortGameUseCase: GameAbortHandler,
    private val failurePolicy: ExtensionFailurePolicy,
    private val diagnostics: GameFailureDiagnosticsReporter,
    private val claims: RoundConclusionClaims,
    private val humanCommandObserver: HumanCommandObserver,
) {
    /** 依桌況解析操作權，用來確認對局仍在等玩家看到的決策。 */
    internal val actionContexts = PlayerActionContextResolver()

    /** 依玩家正在做的決策建立命令的完成標記。 */
    private val completionMarks = CommandCompletionMarks(actionContexts)

    /**
     * 對局已不在等送出者看到的決策，命令沒有執行。
     *
     * @param gameId 場地。
     * @return 沒有生效的 [GameError.Superseded]，銜接停止。
     */
    internal fun decisionChanged(gameId: Uuid): GameCommandResult = GameCommandResult(
        outcome = Outcome.Error(GameError.Superseded(gameId)),
        applied = false,
        followUp = CommandFollowUp.Stopped,
    )

    /**
     * 命令執行期間場地已沒有送出時的那一場：主命令已回傳時保留它的結果，否則為 [GameError.Superseded]。銜接沒有做完。
     *
     * @param gameId 場地。
     * @param adoption 這次命令的接受紀錄。
     * @return 命令結果。
     */
    internal fun replacedDuring(gameId: Uuid, adoption: CommandAdoption): GameCommandResult = GameCommandResult(
        outcome = adoption.mainOutcome ?: Outcome.Error(GameError.Superseded(gameId)),
        applied = adoption.applied,
        followUp = CommandFollowUp.Stopped,
    )

    /**
     * 命令沒有執行或沒有生效時的結果。
     *
     * @param error 拒絕的原因。
     * @return 命令結果。
     */
    internal fun notApplied(error: GameError): GameCommandResult = GameCommandResult(Outcome.Error(error), applied = false, followUp = CommandFollowUp.Completed)

    /**
     * 讀取場地的對局，並以目前協程的場次範圍與推進鏈核對，見 [checkVenueScopes]。作為擷取、命令或失敗依據的讀取經這裡；
     * 接續待完成流程時取得鎖之後的讀取先確認呈現，再自行核對，見 [GameFlowCoordinator.resumePendingGameTransition]。
     *
     * @param gameId 場地。
     * @return 讀到的對局與版本。
     * @throws VenueWorkSupersededException 場地已沒有預期的那一場，或讀到的不是推進鏈的鏈尾（推進鏈同時記下過期）。
     */
    internal suspend fun readChecked(gameId: Uuid): VersionedGame = gameRepository.getGameVersioned(gameId).also { checkVenueScopes(it) }

    /**
     * 在 [guardProgress] 保護下執行命令與它的銜接（[chain]），把失敗換成命令結果。
     *
     * 命令或銜接以規則失敗中止（或中止依據已過期）時：
     * - 主命令已回傳時，保留主命令的結果，中止記在 [GameCommandResult.followUp]。
     * - 主命令沒有回傳（失敗發生在命令本身），或主命令回報了契約矛盾（[GameError.InvalidMatchProgression]）時，結果是中止錯誤。
     *
     * 是否生效一律取自 [adoption]。沒有規則失敗依據的可隔離失敗、取消與無法隔離的失敗原樣外傳。
     *
     * @param input 這次操作開始前讀到的對局與版本。
     * @param adoption 主命令的接受紀錄。
     * @param chain 命令與它的銜接。
     * @return 銜接結果，或換成命令結果的中止。
     */
    internal suspend fun runCommand(input: VersionedGame, adoption: CommandAdoption, chain: suspend () -> Chained): Chained {
        val guarded = guardProgress(input) {
            when (val chained = chain()) {
                is Chained.Completed -> chained.reportingProgressionError()
                else -> Outcome.Success(chained)
            }
        }
        return when (guarded) {
            is Outcome.Success -> guarded.value

            is Outcome.Error -> {
                val abort = (guarded.error as? GameError.MatchAborted)?.let { CommandFollowUp.Aborted(it.reasonId) } ?: CommandFollowUp.Stopped
                // 主命令自己回報的契約矛盾是命令本身的失敗，結果換成中止。
                adoption.mainOutcome
                    ?.takeUnless { main -> main is Outcome.Error && main.error is GameError.InvalidMatchProgression }
                    ?.let { main -> Chained.Completed(main, applied = adoption.applied, followUp = abort) }
                    ?: Chained.Completed(guarded, applied = adoption.applied, followUp = CommandFollowUp.Stopped)
            }

            null -> error("A command chain always reports a result")
        }
    }

    /**
     * 只為主要命令建立一次條件式寫入範圍，後備與系統銜接不共用舊範圍。
     *
     * @param gameId 場地識別碼。
     * @param playerId 行動者。
     * @param command 要提交的命令。
     * @param expectation 決策依據必須符合的條件。
     * @param adoption 這次命令的接受紀錄。
     * @param onBehalfOfPlayer 平台代真人送出時為 true，見 [dispatchAndChain]。
     * @param completion 見 [dispatchAndChain]。
     * @param source 見 [dispatchAndChain]。
     * @return 套用結果與接續是否過期。命令過期，或命令回報的牌山摸完沒有後續處理、而且命令沒有寫入生效時為 null。
     */
    internal suspend fun dispatchExpectedCommand(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        expectation: GameExpectation,
        adoption: CommandAdoption,
        onBehalfOfPlayer: Boolean,
        completion: DecisionCompletion?,
        source: HumanCommandSource,
    ): Chained.Completed? = when (
        val chained = dispatchAndChain(gameId, playerId, command, expectation, adoption, onBehalfOfPlayer, completion = completion, source = source) {
            dispatchExpectedCommandWrite(gameId, playerId, command, expectation)
        }
    ) {
        is Chained.Completed -> chained
        // 命令已有寫入生效時保留它的結果，銜接沒有做完。
        is Chained.Unfollowed -> if (chained.applied) Chained.Completed(chained.feedback, applied = true, followUp = CommandFollowUp.Stopped) else null
        // 回報的牌山摸完沒有後續處理、也沒有寫入生效時視為過期：不改試後備命令，也不調整計時。
        Chained.Stale -> null
    }

    /**
     * 在交易內比對 [expectation] 後執行命令的權威寫入。值比對經 [GameRepository.withExpectedGame]，決策比對經
     * [VersionedGameReader.withExpectedDecision]。
     *
     * @param gameId 場地識別碼。
     * @param playerId 行動者。
     * @param command 要提交的命令。
     * @param expectation 決策依據必須符合的條件。
     * @return 套用結果。比對不符時為 null。
     * @throws RuleContractViolationException 命令嘗試第二次權威寫入時，附上第一次寫入留下的依據，見
     *   [ExpectedGameWrittenTwiceException.basis]。
     * @throws ExpectedGameWrittenTwiceException 命令嘗試第二次權威寫入，而第一次寫入沒有正常完成時。
     */
    private suspend fun dispatchExpectedCommandWrite(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        expectation: GameExpectation,
    ): Outcome<Unit, GameError>? {
        val conditional = try {
            when (expectation) {
                is GameExpectation.SameGame -> gameRepository.withExpectedGame(gameId, expectation.game) { gameActionRouter(gameId, playerId, command) }
                is GameExpectation.SameDecision -> gameRepository.withExpectedDecision(expectation.reading) { gameActionRouter(gameId, playerId, command) }
            }
        } catch (violation: ExpectedGameWrittenTwiceException) {
            // 第一次寫入沒有正常完成時沒有中止依據，原樣往外丟，不以送出前的對局中止。
            val basis = violation.basis ?: throw violation
            throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.AUTOMATIC_DECISION_FAILED,
                diagnostic = "Automated command ${command::class.simpleName} by $playerId attempted a second authoritative write; first write may be committed: ${violation.message}",
                cause = violation,
            ).also { it.attributeToRule(basis) }
        }
        return when (conditional) {
            is ExpectedGameResult.Applied -> conditional.value
            ExpectedGameResult.Stale -> null
        }
    }

    /**
     * 保護命令或系統銜接，把有規則失敗依據的失敗轉成條件中止。正常拒絕與過期結果保持原語意。
     *
     * - 取消、無法隔離的失敗、工作已被取代與呈現忙碌的延後（[PresentationBusyDeferredException]）原樣外傳。
     * - 依據只來自實際執行規則的邊界，或流程自己判定的契約矛盾。其他地方丟出的契約矛盾（[RuleContractViolationException]）
     *   不在這裡補上依據。
     * - 用例回報的 [GameError.InvalidMatchProgression] 是流程判定的契約矛盾，以 [input]（這次操作開始前讀到的對局與版本）為依據。
     *   之後只要同一場地有改變對局的採用寫入，中止就不會被採用。
     * - 其餘處理見 [abortForFailure]。
     *
     * @param T 用例成功結果型別。
     * @param input 這次操作開始前讀到的對局與版本。
     * @param block 要保護的命令或系統銜接。
     * @return 原結果，或中止結果。過期仍為 null。
     */
    internal suspend fun <T> guardProgress(input: VersionedGame, block: suspend () -> Outcome<T, GameError>?): Outcome<T, GameError>? {
        val ruleFailures = RuleFailureLedger.open()
        return try {
            ruleFailures.track {
                val result = block()
                val progressionError = (result as? Outcome.Error)?.error as? GameError.InvalidMatchProgression
                if (progressionError != null) {
                    throw RuleContractViolationException(GameAbortReasonIds.INVALID_PROGRESSION, progressionError.reason).also { it.attributeToRule(input) }
                }
                result
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (superseded: VenueWorkSupersededException) {
            throw superseded
        } catch (deferred: PresentationBusyDeferredException) {
            throw deferred
        } catch (failure: Throwable) {
            if (!failurePolicy.isIsolatable(failure)) throw failure
            abortForFailure(ruleFailures, input.venueId, failure)
        }
    }

    /**
     * 依這次操作的規則失敗紀錄處理可隔離的失敗，見 [RuleFailureLedger]。
     *
     * - 有依據時，只在權威對局的版本仍是依據的版本時中止。依據之後有任何寫入時不中止，只回報未採用的診斷。
     * - 沒有依據的失敗不是規則造成的，例如儲存或通知故障：不中止，原樣丟出，由呼叫端回報。
     * - 兩種情況都處置了這一次失敗，見 [RuleFailureLedger.claim]。
     *
     * @param ruleFailures 涵蓋失敗發生處的規則失敗紀錄。
     * @param venueId 失敗所屬的場地。其他場地的依據不採用。
     * @param failure 可隔離的失敗。
     * @return 中止錯誤。依據已過期而沒有中止時為 [GameError.GameNotFound]（推進鏈由 [AbortGameUseCase] 記下過期）。
     * @throws Throwable 沒有這個場地的依據時丟出 [failure]。
     */
    internal suspend fun abortForFailure(ruleFailures: RuleFailureLedger, venueId: Uuid, failure: Throwable): Outcome.Error<GameError> {
        val evidence = ruleFailures.claim(failure, venueId) ?: throw failure
        val reasonId = (failure as? RuleContractViolationException)?.reasonId ?: GameAbortReasonIds.RULE_EXECUTION_FAILED
        return if (abortGameUseCase.abortIfCurrent(evidence, reasonId, failure)) {
            Outcome.Error(GameError.MatchAborted(evidence.venueId, reasonId))
        } else {
            Outcome.Error(GameError.GameNotFound(evidence.venueId))
        }
    }

    /**
     * 分派命令與系統銜接完成後，依最終權威桌況調整決策計時器，見 [GameDecisionAvailabilityService.reconcile]：玩家換到另一個決策時重新計時，
     * 仍在做同一個決策時沿用原本的計時器。
     *
     * 在預期場次範圍內呼叫時，校正之前或校正完成時場地已沒有這一場，就不替新的一場校正，回傳 false；命令的結果由呼叫端決定如何回報。
     *
     * @param gameId 對局識別碼。
     * @return 校正完成時場地仍是這一場為 true。
     */
    internal suspend fun reconcileAfter(gameId: Uuid): Boolean = stoppingWhenSuperseded(onSuperseded = { false }) {
        decisionAvailabilityService.reconcile(gameId)
        checkVenueScopes(gameRepository.getGameVersioned(gameId))
        true
    }

    /**
     * 分派 [command] 並自動銜接對應的系統觸發 use case。抽出成獨立方法讓 [GameFlowCoordinator.driveAutomatedPlayers] 能
     * 直接呼叫——AI 送出的命令也必須經過同一套系統銜接邏輯，不能繞過去。
     *
     * 對局是否接受命令見 [acceptsPlayerCommand]：等待續打的和牌呈現時一律拒絕；規則選擇視窗開著，或已排定
     * [Game.pendingTransition] 時，除了 [GameCommand.SubmitRuleDecision] 以外一律拒絕。讀到時先判斷一次，命令本身的寫入再由
     * [CommandWriteGuard] 在交易內判斷，系統銜接不受守門。命令與其後的銜接在本局收尾的登記範圍內執行，見 [RoundConclusionClaims]。
     *
     * 帶 [expectation] 時：
     *
     * - 讀到的權威遊戲不符合 [expectation] 就不分派，回傳 [Chained.Stale]。
     * - 上述拒絕判斷與結算前桌況都取自這次讀到的遊戲。
     * - 回傳拒絕前再讀一次權威遊戲，已不符合 [expectation] 時改回傳 [Chained.Stale]。
     * - 因等待續打的和牌呈現而拒絕時，一律回傳 [Chained.Stale]，不視為命令失敗。
     * - 命令的寫入改變對局之前，交易內也確認呈現閒置；呈現已開始忙碌時不寫入，回傳 [Chained.Stale]。
     *
     * 讀到的已是另一場或沒有對局（見 [withExpectedMatch]），或推進鏈已不能接續（見 [withProgressionChain]）時，丟出
     * [VenueWorkSupersededException]，不依讀到的對局拒絕或分派。
     *
     * 命令回報牌山摸完時，回報的場地必須是 [gameId]，而且只在對局仍是回報的局面時接著處理；場地不符，或接著處理時發現已過期，
     * 回傳 [Chained.Unfollowed]；判定過期之前已提交的結算與已發布的呈現保留，命令只是不再做後續銜接。
     *
     * 命令本身（[dispatchCommand]）改變這個場地對局的交易採用時記到 [adoption]，見 [CommandAdoption]。之後的銜接：
     * - 命令回報契約矛盾（[GameError.InvalidMatchProgression]）：不銜接，直接交給呼叫端的中止守門。
     * - 牌山摸完：命令已生效時，先接續這次命令登記的本局收尾（不開摸牌後的規則選擇視窗）；再依回報的局面處理牌山摸完。
     * - 命令沒有生效（包括沒有改變對局的合法成功）：不銜接。
     * - 命令已生效：接續這次命令登記的本局收尾；命令也成功時，先依命令最後一筆生效寫入之後的局面開摸牌後的規則選擇視窗，
     *   決策基準已不符或命令最後移除了對局時不開，銜接停止，見 [RoundConclusionFollowUp.afterCommandApplied]。
     *
     * @param gameId 對局識別碼。
     * @param playerId 發出命令的玩家識別碼。
     * @param command 欲分派的命令。
     * @param expectation 自動決策或平台代送時，決策依據必須符合的條件。真人命令為 null。
     * @param adoption 這次命令的接受紀錄。
     * @param onBehalfOfPlayer 命令由玩家自己或平台代他送出時為 true：他在強制自動操作名單內時，改變對局之前的寫入在交易內拒絕。伺服器自動決策為 false。
     * @param sameDecision 真人命令時，對局是否仍在等送出者看到的決策，見 [GameFlowCoordinator.dispatch]。不符時回傳沒有生效的 [GameError.Superseded]：
     *   讀到時檢查，改變對局之前的寫入在交易內檢查，沒有改變對局就回傳時回傳前再檢查（中止對局、契約矛盾與牌山摸完的回報除外）。
     *   null 時不檢查。
     * @param completion 命令完成真人玩家決策的方式。標記以這個函式讀到的對局上他正在做的決策（見 [pendingDecisionOf]）建立：
     *   真人命令省略預期決策時，活動歸屬於分派時讀到的局面；交易前像已換局或已在等另一個決策時不套用。採用這個決策的那一筆寫入一併記錄活動，
     *   逾時代打時也解除強制自動操作，見 [CommandCompletionMark]；AI 只解除、不記活動。null 時都不做，例如 AI 回合或平台代真人送出的機械動作。
     * @param source [playerId] 是真人時命令由誰決定。命令的第一筆一般寫入生效時，在交易鎖內回報給 [humanCommandObserver]。
     * @param dispatchCommand 實際分派 [command] 的方式。回傳 null 代表命令因過期而沒有執行，此時不做任何系統銜接。
     * @return 命令的執行結果。已過期或 [dispatchCommand] 回傳 null 時為 [Chained.Stale]。
     */
    internal suspend fun dispatchAndChain(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        expectation: GameExpectation?,
        adoption: CommandAdoption,
        onBehalfOfPlayer: Boolean,
        sameDecision: ((Game) -> Boolean)? = null,
        completion: DecisionCompletion? = null,
        source: HumanCommandSource,
        dispatchCommand: suspend () -> Outcome<Unit, GameError>?,
    ): Chained = claims.withScope(gameId) {
        val versioned = gameRepository.getGameVersioned(gameId)
        val current = versioned.game
        // 讀到的已是另一場，或推進鏈已不能接續時，不依它的資格拒絕或分派。
        checkVenueScopes(versioned)
        if (expectation != null && !expectation.matches(versioned)) return@withScope Chained.Stale
        val game = current ?: return@withScope Chained.Completed(Outcome.Error(GameError.GameNotFound(gameId)), applied = false)
        if (sameDecision?.invoke(game) == false) return@withScope decisionChanged(gameId).toChained()
        val ruleSubmission = command is GameCommand.SubmitRuleDecision
        if (!acceptsPlayerCommand(game, ruleSubmission)) {
            if (expectation != null) {
                if (game.pendingTransition is PendingGameTransition.AwaitContinuationPresentation) return@withScope Chained.Stale
                if (!expectation.matches(gameRepository.getGameVersioned(gameId))) return@withScope Chained.Stale
            }
            return@withScope Chained.Completed(Outcome.Error(GameError.UnsupportedAction(gameId, playerId)), applied = false)
        }
        // 命令的寫入要在呈現閒置、也沒有因所有真人離線而暫停時發生：平台最後一次檢查之後才開始的呈現或暫停，在交易內以交易讀到的
        // 那一場擋下。寫入自己的預備不算。
        val isBusy = { current: Game, owned: PresentationReservation? ->
            presentationBusyGate.isBusyFor(gameId, current.matchId, owned) || decisionAvailabilityService.isOfflinePaused(current)
        }
        var commandAfter: Game? = null
        var exhaustedWall: VenueCommitReceipt? = null
        var reported = false
        val guarded = collectingCommitReceipts(
            onReceipt = { receipt ->
                if (receipt.venueId == gameId) {
                    when (receipt.kind) {
                        // 只記錄牌山已摸完的寫入不算命令生效；之後的寫入都被閂鎖拒絕，所以至多一張。
                        VenueWriteKind.EXHAUSTED_WALL -> exhaustedWall = receipt
                        VenueWriteKind.REGULAR -> {
                            if (!reported && !game.isAi(playerId)) {
                                humanCommandObserver.onAdopted(
                                    command = AdoptedHumanCommand(venueId = gameId, matchId = game.matchId, playerId = playerId, command = command, source = source),
                                )
                            }
                            reported = true
                            adoption.markApplied()
                            commandAfter = receipt.after
                        }
                    }
                }
            },
        ) {
            runGuardedCommand(
                gameId = gameId,
                ruleSubmission = ruleSubmission,
                forcedAutoPlayPlayerId = playerId.takeIf { onBehalfOfPlayer },
                isBusy = isBusy,
                sameDecision = sameDecision,
                completion = completion?.let { completionMarks.of(game, playerId, it) },
            ) { dispatchCommand() }
        }
        // 記錄了牌山已摸完時，結果與接續都依它決定，優先於下面所有依處理器結果判斷的出口。
        exhaustedWall?.let { recorded ->
            val returned = when (guarded) {
                is GuardedCommandResult.Completed -> guarded
                is GuardedCommandResult.Rejected -> guarded.returnedAfterCatching
            }
            return@withScope chainExhaustedWall(gameId, playerId, command, recorded, returned, adoption)
        }
        val result = when (guarded) {
            // 交易內比對不符：沒有任何寫入生效。
            is GuardedCommandResult.Completed -> guarded.value ?: return@withScope Chained.Stale

            is GuardedCommandResult.Rejected -> when (guarded.reason) {
                // 只可能發生在命令改變對局之前：沒有任何寫入生效。
                CommandWriteRejection.DECISION_CHANGED -> return@withScope decisionChanged(gameId).toChained()

                CommandWriteRejection.FORCED_AUTO_PLAY -> Outcome.Error(GameError.ForcedAutoPlayActive(playerId, gameId))
                // 自動命令沒有任何寫入生效時視為過期，由下一輪重新判斷；已部分套用時保留拒絕。
                CommandWriteRejection.NOT_ACCEPTED ->
                    if (expectation != null && !adoption.applied) return@withScope Chained.Stale else Outcome.Error(GameError.UnsupportedAction(gameId, playerId))

                // 只檢查命令改變對局之前的寫入：沒有任何寫入生效。自動命令由下一輪重新判斷。
                CommandWriteRejection.PRESENTATION_BUSY ->
                    if (expectation != null) return@withScope Chained.Stale else Outcome.Error(GameError.UnsupportedAction(gameId, playerId, GameFlowCoordinator.PRESENTATION_BUSY_REASON_ID))

                CommandWriteRejection.EXHAUSTED_WALL_RECORDED -> error("A latched command always recorded the exhausted wall")
            }
        }
        // 沒有改變對局就回傳的命令可能沒有經過交易內的檢查：回傳前確認仍是送出者看到的決策，而且權威狀態沒有重新載入。
        // 中止與局末的回報照原樣處理。
        if (sameDecision != null && !adoption.applied && !result.reportsMatchProgress()) {
            val after = gameRepository.getGameVersioned(gameId)
            val reloaded = expectedMatchScopeFor(gameId)?.let { it.loadGeneration != after.version.loadGeneration } == true
            if (after.game?.let(sameDecision) != true || reloaded) return@withScope decisionChanged(gameId).toChained()
        }
        adoption.recordMainOutcome(result)
        val applied = adoption.applied
        // 命令自己回報的契約矛盾不銜接，直接交給中止守門。
        if (result is Outcome.Error && result.error is GameError.InvalidMatchProgression) return@withScope Chained.Completed(result, applied)
        // 命令已套用之後場地才換場時，命令的結果照常回傳，銜接停止。
        stoppingWhenSuperseded(
            onSuperseded = {
                if (result is Outcome.Error && result.error is GameError.WallExhausted) {
                    Chained.Unfollowed(result, applied)
                } else {
                    Chained.Completed(result, applied, CommandFollowUp.Stopped)
                }
            },
        ) {
            chainFollowUp(gameId, result, applied, commandBasis = commandAfter?.let(RoundDecisionBasis::of))
        }
    }

    /**
     * [dispatchAndChain] 在命令執行之後的系統銜接。
     *
     * @param gameId 對局識別碼。
     * @param result 命令的結果。
     * @param applied 命令是否有改變對局的寫入已生效。
     * @param commandBasis 命令最後一筆生效寫入之後的局面，見 [RoundConclusionFollowUp.afterCommandApplied]。沒有生效寫入或命令最後移除了對局時為 null。
     * @return 銜接後的結果。
     */
    private suspend fun chainFollowUp(
        gameId: Uuid,
        result: Outcome<Unit, GameError>,
        applied: Boolean,
        commandBasis: RoundDecisionBasis?,
    ): Chained {
        val error = (result as? Outcome.Error)?.error
        return when {
            // 沒有記錄成牌山已摸完的回報（指向別的場地、條件不成立，或處理器自行建構）沒有後續；命令已生效的寫入登記的本局收尾照常接續。
            error is GameError.WallExhausted -> {
                if (applied) {
                    val claimed = roundConclusionFollowUp.afterCommandApplied(gameId, completed = false, commandBasis = commandBasis)
                    if (claimed is RoundFollowUpResult.Aborted) return Chained.Completed(result, applied, claimed.toCommandFollowUp())
                }
                Chained.Unfollowed(result, applied)
            }

            // 沒有生效的命令（包括沒有改變對局的合法成功）沒有需要接續的事。
            !applied -> Chained.Completed(result, applied = false)

            else -> Chained.Completed(
                result = result,
                applied = true,
                followUp = roundConclusionFollowUp.afterCommandApplied(
                    gameId = gameId,
                    completed = result is Outcome.Success,
                    commandBasis = commandBasis,
                ).toCommandFollowUp(),
            )
        }
    }

    /**
     * 命令記錄了牌山已摸完（[recorded]）之後的結果與接續，三個入口共用：
     *
     * - 公開結果一律是記錄時的 [GameError.WallExhausted]，依據是寫入前的局面，取代處理器回傳的任何結果與之後被閂鎖拒絕的寫入。
     *   是否生效只看較早的一般寫入。這個結果在接續之前就記為主命令的結果，之後的取代與中止轉接都沿用它。
     * - 不做「決策已改變」的回傳前檢查，自動命令也不視為過期、不改送後備。
     * - 依提交順序接續這次命令登記的本局收尾與牌山已摸完，不開摸牌後的規則選擇視窗。接續內的規則失敗在這裡收斂成中止或停止，
     *   見 [guardProgress]；推進鏈或預期場次被取代時停止。
     *
     * - 處理器照常返回、結果不是這個 [GameError.WallExhausted] 時，接續之後交給 [GameFailureDiagnosticsReporter.onCommandResultNotAdopted]。
     *   回報器的失敗照 [CleanupStepRunner.runReporter] 處理，不改變結果與已完成的接續。
     *
     * @param gameId 場地。
     * @param playerId 命令所屬的玩家。
     * @param command 處理器執行的命令。
     * @param recorded 記錄牌山已摸完的寫入的回執。
     * @param returned 處理器照常返回的結果，包括攔下拒絕之後返回的。拒絕直接結束處理器時為 null。
     * @param adoption 這次命令的接受紀錄。
     * @return 銜接結果。
     */
    private suspend fun chainExhaustedWall(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        recorded: VenueCommitReceipt,
        returned: GuardedCommandResult.Completed<Outcome<Unit, GameError>?>?,
        adoption: CommandAdoption,
    ): Chained.Completed {
        val before = checkNotNull(recorded.before)
        val wallExhausted = GameError.WallExhausted(gameId, RoundDecisionBasis.of(before))
        val feedback = Outcome.Error(wallExhausted)
        adoption.recordMainOutcome(feedback)
        val followUp = stoppingWhenSuperseded(onSuperseded = { CommandFollowUp.Stopped }) {
            when (val guarded = guardProgress(recorded.afterImage) { Outcome.Success(roundConclusionFollowUp.afterExhaustedWallRecorded(gameId)) }) {
                is Outcome.Success -> guarded.value.toCommandFollowUp()
                is Outcome.Error -> (guarded.error as? GameError.MatchAborted)?.let { CommandFollowUp.Aborted(it.reasonId) } ?: CommandFollowUp.Stopped
                null -> CommandFollowUp.Stopped
            }
        }
        if (returned != null && returned.value != feedback) {
            val steps = CleanupStepRunner.create(venueId = gameId, reporter = diagnostics, failurePolicy = failurePolicy)
            steps.runReporter {
                diagnostics.onCommandResultNotAdopted(
                    gameId = gameId,
                    matchId = before.matchId,
                    playerId = playerId,
                    command = command,
                    recorded = wallExhausted,
                    returned = returned.value,
                )
            }
            steps.finish()
        }
        return Chained.Completed(feedback, adoption.applied, followUp)
    }

    /** 換成 [dispatchAndChain] 的結果。 */
    private fun GameCommandResult.toChained(): Chained.Completed = Chained.Completed(outcome, applied, followUp)

    /**
     * 換成命令結果的銜接欄位。
     *
     * @return [RoundFollowUpResult.Handled] 為完成，[RoundFollowUpResult.Stale] 為停止，[RoundFollowUpResult.Aborted] 為中止。
     */
    private fun RoundFollowUpResult.toCommandFollowUp(): CommandFollowUp = when (this) {
        RoundFollowUpResult.Handled -> CommandFollowUp.Completed
        RoundFollowUpResult.Stale -> CommandFollowUp.Stopped
        is RoundFollowUpResult.Aborted -> (error.error as? GameError.MatchAborted)?.let { CommandFollowUp.Aborted(it.reasonId) } ?: CommandFollowUp.Stopped
    }
}

/**
 * 包成 [GameCommandChain.guardProgress] 的結果。命令回報的契約矛盾（[GameError.InvalidMatchProgression]）原樣交給 [GameCommandChain.guardProgress] 換成中止。
 *
 * @return 契約矛盾的錯誤，或包著這個結果的成功。
 */
internal fun <C : Chained> C.reportingProgressionError(): Outcome<C, GameError> {
    val error = ((this as? Chained.Completed)?.result as? Outcome.Error)?.takeIf { it.error is GameError.InvalidMatchProgression }
    return error ?: Outcome.Success(this)
}

/**
 * 命令的結果是否回報了對局本身的進展：中止對局、契約矛盾或牌山摸完。這些結果照原樣處理，不改成決策已改變。
 *
 * @return 是這三種錯誤之一時為 true。
 */
private fun Outcome<Unit, GameError>.reportsMatchProgress(): Boolean = this is Outcome.Error &&
    (error is GameError.MatchAborted || error is GameError.InvalidMatchProgression || error is GameError.WallExhausted)

/** [GameCommandChain.dispatchAndChain] 的結果。 */
internal sealed interface Chained {
    /**
     * 命令與系統銜接已完成。
     *
     * @property result 命令本身的結果，或命令本身失敗時的中止錯誤。
     * @property applied 命令是否有改變對局的寫入已生效。
     * @property followUp 之後的系統銜接。沒有做完時，真人命令照常收到結果；自動推進停止這一輪。
     */
    data class Completed(
        val result: Outcome<Unit, GameError>,
        val applied: Boolean,
        val followUp: CommandFollowUp = CommandFollowUp.Completed,
    ) : Chained {
        /** 銜接沒有完成。 */
        val stopped: Boolean get() = followUp != CommandFollowUp.Completed

        /** 換成對外的命令結果。 */
        fun toCommandResult(): GameCommandResult = GameCommandResult(result, applied, followUp)
    }

    /**
     * 命令回報牌山摸完，但回報指向別的場地，或接著處理時發現已不是對局目前的局面，命令不再做後續銜接。
     * 判定過期之前已提交的結算與已發布的呈現保留。
     * 真人命令只收到這個回饋，不調整計時；自動命令視為過期。
     *
     * @property feedback 命令回報的牌山摸完。
     * @property applied 命令是否有改變對局的寫入已生效。
     */
    data class Unfollowed(val feedback: Outcome.Error<GameError>, val applied: Boolean) : Chained

    /** 命令因過期而沒有執行或結果被捨棄，沒有任何系統銜接。 */
    data object Stale : Chained
}
