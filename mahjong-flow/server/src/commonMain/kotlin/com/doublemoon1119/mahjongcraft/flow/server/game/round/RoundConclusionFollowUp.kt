package com.doublemoon1119.mahjongcraft.flow.server.game.round

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.isIsolatableInSynchronousCall
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ContinuingWinSettlementDetail
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundDecisionBasis
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.SettledWinPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameFlowCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaimScope
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionCredential
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.currentRoundConclusionClaimScope
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.EndContinuationPresentationWaitUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.ExhaustiveDrawSettlementPresentationService
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.RoundEndScoreTotal
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.RuleFailureLedger
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.attributeToRule
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.getGameVersioned
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withOwnedPresentationReservation
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.BeginRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueCommitReceipt
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.collectingCommitReceipts
import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import kotlin.uuid.Uuid

/**
 * 本局結束時的後續處理：流局結算、補上結算摘要或判定和牌後本局繼續、發布結算呈現，以及開啟本局結算後的規則選擇並排定換局。
 *
 * 由 [GameFlowCoordinator] 在以下時機呼叫：
 *
 * - 命令執行後：命令記錄了牌山已摸完（由 [afterCommandApplied] 與 [afterExhaustedWallRecorded] 接續 [resolveExhaustedWall]），或命令成功（[afterCommandApplied]）。
 * - 無須玩家輸入的規則選擇收斂後（[afterRuleDecisionConverged]）。
 * - 恢復牌山已摸完時（[resolveExhaustedWall]）、恢復已排定的一般流局結算時（[settleExhaustiveDraw]）、本局已結束而待補結算摘要時（[concludeRound]）、已結算、
 *   待開啟本局結算後選擇時（[beginRoundEndDecision]），或沒有工作接續的續打等待時（[endContinuationPresentationWait]）。
 *
 * 一般流程只接續自己登記範圍（[RoundConclusionClaimScope]）內提交的本局收尾，見 [RoundConclusionClaims]；
 * 恢復流程接手沒有登記的待完成流程，不發布呈現。每一步都只處理讀到的同一局、同一次待完成流程，對局已改變時不做任何事。
 *
 * 失敗處理：
 *
 * - 規則無法履行或後續流程出現契約矛盾時丟出 [RuleContractViolationException]，本類別不自行中止場次，由協調器按這次操作開始時的場次中止。
 * - 補摘要、開啟規則選擇與排定換局時規則違反契約，由用例以交易讀到的對局中止，這裡回報 [GameError.MatchAborted]。
 * - 結算與胡牌呈現由產生結果的寫入在返回之前排入，呼叫端在寫入之後被取消也照常排入；排入的可隔離失敗只交給 [diagnostics]，照常接續。
 *
 * 換局只持久化為待完成流程，實際換局由 [GameFlowCoordinator.resumePendingGameTransition] 收斂。
 *
 * @property gameRepository 權威對局數據倉庫。
 * @property declareExhaustiveDrawUseCase 一般流局結算用例。
 * @property resolvePostReactionRoundOutcomeUseCase 反應完成後解析規則專屬回合結果的用例。
 * @property beginRuleDecisionUseCase 命令後開啟摸牌後的規則選擇視窗。
 * @property scheduleRoundConclusionStepUseCase 排定一般流局結算與其後的換局，並開啟對應的規則選擇。
 * @property concludeRoundUseCase 補上本局結算摘要或判定和牌後本局繼續。
 * @property endContinuationPresentationWaitUseCase 和牌呈現排入後讓續打開始。
 * @property exhaustiveDrawSettlementPresentationService 建立並發布流局結算呈現資料的服務。
 * @property winPresentationHandoff 胡牌 use case 建構好的呈現內容交接點，見 [WinPresentationHandoff]。
 * @property presentationPublisher 發布不依賴特定平台的呈現請求。
 * @property diagnostics 接收呈現發布時的可隔離失敗。
 * @property failurePolicy 判斷失敗能否隔離。
 */
class RoundConclusionFollowUp(
    private val gameRepository: GameRepository,
    private val declareExhaustiveDrawUseCase: DeclareExhaustiveDrawUseCase,
    private val resolvePostReactionRoundOutcomeUseCase: ResolvePostReactionRoundOutcomeUseCase,
    private val beginRuleDecisionUseCase: BeginRuleDecisionUseCase,
    private val scheduleRoundConclusionStepUseCase: ScheduleRoundConclusionStepUseCase,
    private val concludeRoundUseCase: ConcludeRoundUseCase,
    private val endContinuationPresentationWaitUseCase: EndContinuationPresentationWaitUseCase,
    private val exhaustiveDrawSettlementPresentationService: ExhaustiveDrawSettlementPresentationService,
    private val winPresentationHandoff: WinPresentationHandoff,
    private val presentationPublisher: GamePresentationPublisher,
    private val diagnostics: GameFailureDiagnosticsReporter,
    private val failurePolicy: ExtensionFailurePolicy,
) {
    /**
     * 接手 [exhaustedWall] 代表的牌山已摸完（[PendingGameTransition.ResolveExhaustedWall]）。一般流程與恢復流程共用。
     *
     * - 先取得本局結算呈現的預備，持有到這次處理返回：接手的寫入提交後，恢復流程看到呈現忙碌而不搶先。
     * - 先解析反應完成後的規則專屬結果。成立時同一筆寫入把牌山已摸完換成本局結算後的待完成流程，並在寫入返回之前排入它附帶的胡牌結算，
     *   再開啟本局結算後的規則選擇並排定換局。
     * - 否則在一筆寫入中把牌山已摸完換成一般流局結算，並開啟結算前的規則選擇視窗。開啟時暫停，視窗關閉後由恢復流程結算；
     *   沒有開啟視窗時接著結算。
     * - 每一筆接手的寫入都在交易內確認對局仍掛著同一次牌山已摸完。已被其他工作接手、被取代或對局已不在時不寫入，結果為過期。
     *
     * @param exhaustedWall 要接手的牌山已摸完。
     * @return 這次處理的結果。
     */
    internal suspend fun resolveExhaustedWall(exhaustedWall: RoundConclusionCredential): RoundFollowUpResult {
        val gameId = exhaustedWall.venueId
        val reservation = presentationPublisher.reserveRoundConclusion(gameId, exhaustedWall.matchId)
        try {
            return withOwnedPresentationReservation(gameId, reservation) { resolveReservedExhaustedWall(exhaustedWall) }
        } finally {
            reservation.release()
        }
    }

    /**
     * 已預備本局結算呈現時接手牌山已摸完，見 [resolveExhaustedWall]。
     *
     * @param exhaustedWall 要接手的牌山已摸完。
     * @return 這次處理的結果。
     */
    private suspend fun resolveReservedExhaustedWall(exhaustedWall: RoundConclusionCredential): RoundFollowUpResult {
        val gameId = exhaustedWall.venueId
        val special = resolvePostReactionRoundOutcomeUseCase(exhaustedWall) { adopted, applied -> specialOutcomePresentation(adopted, applied) }
        when (special) {
            is ResolvePostReactionRoundOutcomeUseCase.Result.Applied -> return followUpOf(special.game, scheduleRoundChange(special.game, special.roundEnd, exhaustedWall.loadGeneration))
            ResolvePostReactionRoundOutcomeUseCase.Result.Stale -> return RoundFollowUpResult.Stale
            is ResolvePostReactionRoundOutcomeUseCase.Result.Aborted ->
                return RoundFollowUpResult.Aborted(Outcome.Error(GameError.MatchAborted(gameId, special.reasonId)))
            ResolvePostReactionRoundOutcomeUseCase.Result.NoOutcome -> Unit
        }
        val step = ScheduleRoundConclusionStepUseCase.Step.ExhaustiveDrawSettlement(exhaustedWall)
        return when (val scheduled = scheduleRoundConclusionStepUseCase(gameId, step)) {
            is ScheduleRoundConclusionStepUseCase.Result.Scheduled -> settleReservedExhaustiveDraw(scheduled.game, exhaustedWall.loadGeneration)
            ScheduleRoundConclusionStepUseCase.Result.Opened -> RoundFollowUpResult.Handled
            ScheduleRoundConclusionStepUseCase.Result.NotApplicable -> RoundFollowUpResult.Stale
            is ScheduleRoundConclusionStepUseCase.Result.Aborted ->
                RoundFollowUpResult.Aborted(Outcome.Error(GameError.MatchAborted(gameId, scheduled.reasonId)))
        }
    }

    /**
     * 把本局結算後排定換局的結果換成接續的結果。
     *
     * @param round 排定時讀到的對局。
     * @param scheduled 排定換局的結果。
     * @return 中止時為 [RoundFollowUpResult.Aborted]；排定已不適用（另一個工作已接手，或中止未被採用）時為
     *   [RoundFollowUpResult.Stale]；其餘為 [RoundFollowUpResult.Handled]。
     */
    private fun followUpOf(round: Game, scheduled: ScheduleRoundConclusionStepUseCase.Result): RoundFollowUpResult = when (scheduled) {
        is ScheduleRoundConclusionStepUseCase.Result.Aborted ->
            RoundFollowUpResult.Aborted(Outcome.Error(GameError.MatchAborted(round.id, scheduled.reasonId)))
        ScheduleRoundConclusionStepUseCase.Result.NotApplicable -> RoundFollowUpResult.Stale
        ScheduleRoundConclusionStepUseCase.Result.Opened, is ScheduleRoundConclusionStepUseCase.Result.Scheduled -> RoundFollowUpResult.Handled
    }

    /**
     * 命令有寫入生效後的處理：
     *
     * - 命令完成了玩家的決策（[completed]）時，先依 [commandBasis] 開啟摸牌後的規則選擇視窗；開啟時本局收尾等視窗關閉後由恢復流程接續。
     *   開窗交易讀到的對局決策基準已不符 [commandBasis] 時不開窗。
     * - 接續這次命令在目前登記範圍內提交的本局收尾。命令之後被拒絕（只有部分寫入生效）時也接續，各項依自己的實例比對。
     * - 開窗中止這一場時不再接續。開窗回報其他錯誤（決策基準已不符、對局已不存在，或中止依據已過期），或命令最後移除了對局而不開窗時，
     *   仍接續本局收尾；接續中止時結果為中止，否則為過期。
     *
     * @param gameId 對局識別碼。
     * @param completed 命令是否完成了玩家的決策：已有寫入生效，而且命令成功。
     * @param commandBasis 命令最後一筆生效寫入之後的局面。命令最後移除了對局時為 null。
     * @return 開窗或接續中止時為 [RoundFollowUpResult.Aborted]。
     *   - 命令完成了決策但開窗未成立（決策基準已不符、對局已不存在、命令最後移除了對局，或中止依據已過期）時為 [RoundFollowUpResult.Stale]。
     *   - 接續的本局收尾已不適用時為 [RoundFollowUpResult.Stale]。
     *   - 其餘為 [RoundFollowUpResult.Handled]。
     * @throws RuleContractViolationException 後續流程出現契約矛盾時。
     */
    internal suspend fun afterCommandApplied(gameId: Uuid, completed: Boolean, commandBasis: RoundDecisionBasis?): RoundFollowUpResult {
        if (completed) {
            // 命令最後移除了對局時沒有可開窗的局面，接續後結果為過期。
            val opened = commandBasis?.let { beginRuleDecisionUseCase(gameId, RuleDecisionTiming.DRAW_FOLLOW_UP, expectedBasis = it) }
            if (opened is Outcome.Success && opened.value) return RoundFollowUpResult.Handled
            if (opened is Outcome.Error && opened.error is GameError.MatchAborted) return RoundFollowUpResult.Aborted(opened)
            if (opened !is Outcome.Success) {
                val claimed = followUpClaimed(gameId)
                return if (claimed is RoundFollowUpResult.Aborted) claimed else RoundFollowUpResult.Stale
            }
        }
        return followUpClaimed(gameId)
    }

    /**
     * 命令記錄了牌山已摸完之後，依提交順序接續這次命令在目前登記範圍內提交的本局收尾與牌山已摸完。不開摸牌後的規則選擇視窗。
     *
     * @param gameId 對局識別碼。
     * @return 接續的結果，見 [afterCommandApplied]。
     * @throws RuleContractViolationException 後續流程出現契約矛盾時。
     */
    internal suspend fun afterExhaustedWallRecorded(gameId: Uuid): RoundFollowUpResult = followUpClaimed(gameId)

    /**
     * 無須玩家輸入的規則選擇收斂後，接續收斂在目前登記範圍內提交的本局收尾。
     *
     * @param gameId 對局識別碼。
     * @return 接續的結果，見 [afterCommandApplied]。
     * @throws RuleContractViolationException 後續流程出現契約矛盾時。
     */
    internal suspend fun afterRuleDecisionConverged(gameId: Uuid): RoundFollowUpResult = followUpClaimed(gameId)

    /**
     * 依提交順序接續目前登記範圍這一層提交的本局收尾。沒有範圍時不做任何事。一項過期或中止時不再接續後面的項目。
     *
     * @param gameId 對局識別碼。
     * @return 第一個不是 [RoundFollowUpResult.Handled] 的結果。全部處理完時為 [RoundFollowUpResult.Handled]。
     */
    private suspend fun followUpClaimed(gameId: Uuid): RoundFollowUpResult {
        val scope = currentRoundConclusionClaimScope(gameId) ?: return RoundFollowUpResult.Handled
        scope.credentials.forEach { credential ->
            val result = followUp(credential)
            if (result != RoundFollowUpResult.Handled) return result
        }
        return RoundFollowUpResult.Handled
    }

    /**
     * 接續 [claimed] 代表的本局收尾。對局已不再掛著這一次的待完成流程時不做任何事。
     *
     * - [PendingGameTransition.ResolveExhaustedWall]：見 [resolveExhaustedWall]。
     * - [PendingGameTransition.ConcludeRound]：取得結算呈現預備，補上摘要或判定續局，同一筆寫入返回之前排入胡牌或流局呈現；
     *   本局結束時接著開啟本局結算後的規則選擇並排定換局，本局繼續時接著讓續打開始。
     * - [PendingGameTransition.BeginRoundEndDecision]（掛上它的寫入同筆寫入了流局摘要，並自己排入了結算呈現）：開啟本局結算後的規則選擇並排定換局。
     *
     * @param credential 這次登記的本局收尾。
     * @return 接續的結果。
     *   - 同一次載入的同一場已不再掛著這一次的待完成流程時為 [RoundFollowUpResult.Handled]：同一範圍後面提交的寫入可能已取代它。
     *     [PendingGameTransition.ResolveExhaustedWall] 例外，一律為 [RoundFollowUpResult.Stale]。
     *   - 場地已沒有對局、已換成另一場，或權威狀態已重新載入時為 [RoundFollowUpResult.Stale]。
     */
    private suspend fun followUp(credential: RoundConclusionCredential): RoundFollowUpResult {
        val gameId = credential.venueId
        val read = gameRepository.getGameVersioned(gameId)
        val current = read.game?.takeIf { credential.matches(read) }
        if (current == null) {
            winPresentationHandoff.take(credential)
            // 牌山已摸完不在時不區分已被恢復接手或已失效，一律停止。
            if (credential.transition is PendingGameTransition.ResolveExhaustedWall) return RoundFollowUpResult.Stale
            val sameLoadedMatch = read.version.loadGeneration == credential.loadGeneration && read.game?.matchId == credential.matchId
            return if (sameLoadedMatch) RoundFollowUpResult.Handled else RoundFollowUpResult.Stale
        }
        return when (val transition = credential.transition) {
            is PendingGameTransition.ResolveExhaustedWall -> resolveExhaustedWall(credential)

            is PendingGameTransition.ConcludeRound -> concludeClaimed(current, transition, credential)

            // 掛上它的寫入已自己排入結算呈現，這裡只排定換局。
            is PendingGameTransition.BeginRoundEndDecision -> followUpOf(current, scheduleRoundChange(current, transition, credential.loadGeneration))

            else -> RoundFollowUpResult.Handled
        }
    }

    /**
     * 接續一般流程自己提交的 [PendingGameTransition.ConcludeRound]。
     *
     * 胡牌或流局呈現由補摘要或判定續局的那一筆寫入在返回之前排入。和牌後本局繼續時，續打要等同一筆寫入掛上的
     * [PendingGameTransition.AwaitContinuationPresentation] 移除才開始；這裡在那筆寫入返回之後才移除它，續打的操作不會搶在前一次和牌的呈現之前。
     *
     * @param current 仍掛著 [transition] 的對局。
     * @param transition 要接手的待完成流程。
     * @param credential 這次登記的本局收尾。
     * @return 接續的結果。
     */
    private suspend fun concludeClaimed(
        current: Game,
        transition: PendingGameTransition.ConcludeRound,
        credential: RoundConclusionCredential,
    ): RoundFollowUpResult {
        val gameId = current.id
        // 無論後續判定成不成功都先取走交接內容，不留到範圍結束。
        val presentation = winPresentationHandoff.take(credential)
        val reservation = presentationPublisher.reserveRoundConclusion(gameId, current.matchId)
        try {
            val concluded = concludeRoundUseCase(
                round = current,
                transition = transition,
                loadGeneration = credential.loadGeneration,
            ) { adopted, result ->
                when (result) {
                    is ConcludeRoundUseCase.Result.Ended -> if (presentation != null) {
                        winPresentation(adopted, presentation, continuing = null)
                    } else {
                        drawReason(adopted.tableState)?.let { reason -> concludedDrawPresentation(adopted, transition.previousTableState, reason) }
                    }

                    is ConcludeRoundUseCase.Result.Continued -> presentation?.let {
                        winPresentation(adopted, it, continuing = result.directive, settlementAtRoundEnd = result.wallExhausted)
                    }

                    ConcludeRoundUseCase.Result.Stale, is ConcludeRoundUseCase.Result.Aborted -> null
                }
            }
            return when (concluded) {
                is ConcludeRoundUseCase.Result.Ended -> followUpOf(concluded.game, scheduleRoundChange(concluded.game, concluded.roundEnd, credential.loadGeneration))

                is ConcludeRoundUseCase.Result.Continued -> startContinuing(current, concluded.wait, credential.loadGeneration)

                ConcludeRoundUseCase.Result.Stale -> RoundFollowUpResult.Stale

                is ConcludeRoundUseCase.Result.Aborted -> RoundFollowUpResult.Aborted(Outcome.Error(GameError.MatchAborted(gameId, concluded.reasonId)))
            }
        } finally {
            reservation.release()
        }
    }

    /**
     * 恢復排定的一般流局結算：結算並在結算的寫入返回之前排入結算呈現，再開啟本局結算後的規則選擇並排定換局。
     *
     * - 結算之前取得本局結算呈現的預備，持有到接續返回才釋放；結算提交後、呈現排入前，恢復流程看到呈現忙碌而不搶先接續。
     * - 結算與 [PendingGameTransition.BeginRoundEndDecision] 在同一筆寫入。結算提交後中斷或重新載入時，只要這個待完成流程
     *   仍在，恢復流程就從它接著換局，不會再結算一次。
     * - 結算呈現以結算交易讀到的桌況為結算前的桌況計算差異，局取自採用的結算對局。結算提交之後呼叫端被取消也照常排入。
     * - 結算呈現排入的可隔離失敗只交給 [diagnostics]，照常接續。
     *
     * @param round 決定結算時讀到的對局，用來辨認同一局。
     * @param loadGeneration 讀到 [round] 時權威狀態的載入代數，結算與換局排定都以它核對。
     * @return 接續的結果。對局已不是待結算的同一局（包括權威狀態已重新載入），或本局結算後的換局排定已不適用時為 [RoundFollowUpResult.Stale]。
     * @throws RuleContractViolationException 同 [settleReservedExhaustiveDraw]。
     */
    internal suspend fun settleExhaustiveDraw(round: Game, loadGeneration: Long): RoundFollowUpResult {
        val reservation = presentationPublisher.reserveRoundConclusion(round.id, round.matchId)
        try {
            return withOwnedPresentationReservation(round.id, reservation) { settleReservedExhaustiveDraw(round, loadGeneration) }
        } finally {
            reservation.release()
        }
    }

    /**
     * 在呼叫端持有本局結算呈現的預備時結算排定的一般流局，見 [settleExhaustiveDraw]。
     *
     * @param round 決定結算時讀到的對局，用來辨認同一局。
     * @param loadGeneration 讀到 [round] 時權威狀態的載入代數，見 [settleExhaustiveDraw]。
     * @return 結算或其後的規則選擇中止這一場時為 [RoundFollowUpResult.Aborted]；對局已不是待結算的同一局，或本局結算後的換局
     *   排定已不適用時為 [RoundFollowUpResult.Stale]；其餘為 [RoundFollowUpResult.Handled]。
     * @throws RuleContractViolationException 結算提交後沒有排定本局結算後的待完成流程時，附上結算最後一筆
     *   交易的後像，見 [RuleFailureLedger]。
     * @throws IllegalStateException 結算回報 [DeclareExhaustiveDrawUseCase] 約定以外的錯誤時。這是流程本身的缺陷，不當成規則失敗中止。
     */
    private suspend fun settleReservedExhaustiveDraw(round: Game, loadGeneration: Long): RoundFollowUpResult {
        val gameId = round.id
        var settledReceipt: VenueCommitReceipt? = null
        val exhaustiveDraw = collectingCommitReceipts(onReceipt = { receipt -> if (receipt.venueId == gameId) settledReceipt = receipt }) {
            declareExhaustiveDrawUseCase(round, loadGeneration) { declared ->
                val settled = declared.game
                val settlement = declared.settlement
                presenting(gameId, EXHAUSTIVE_DRAW_PRESENTATION_STEP) {
                    exhaustiveDrawSettlementPresentationService.publish(
                        gameId = gameId,
                        matchId = settled.matchId,
                        openingGeneration = settled.openingGeneration,
                        previousState = declared.previousState,
                        currentState = settled.tableState,
                        aiPlayerIds = settled.aiPlayerIds,
                        reasonId = settlement.reason.id,
                        tenpaiPlayerIds = settlement.tenpaiPlayerIds.takeIf { settlement.stickPotCollectorPlayerIds.isEmpty() },
                        revealedHands = settlement.revealedHands,
                        earlierWinSettlements = settled.deferredWinSettlements,
                        roundTotal = settled.roundCompletion?.roundTotal,
                        statusIdsByPlayerId = settlement.statusIdsByPlayerId,
                        paymentReasonsByPlayerId = settlement.paymentReasonsByPlayerId,
                    )
                }
            }
        }
        if (exhaustiveDraw is Outcome.Error) {
            return when (exhaustiveDraw.error) {
                is GameError.GameNotFound -> RoundFollowUpResult.Stale
                is GameError.MatchAborted -> RoundFollowUpResult.Aborted(exhaustiveDraw)
                else -> error("Exhaustive draw settlement returned an unexpected error: ${exhaustiveDraw.error::class.simpleName}")
            }
        }
        exhaustiveDraw as Outcome.Success
        val settled = exhaustiveDraw.value.game
        val roundEnd = settled.pendingTransition as? PendingGameTransition.BeginRoundEndDecision
            ?: throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.MISSING_DRAW_SETTLEMENT,
                diagnostic = "Exhaustive draw settlement must schedule the round end decision",
            ).also { violation -> settledReceipt?.let { violation.attributeToRule(it.afterImage) } }
        return followUpOf(settled, scheduleRoundChange(settled, roundEnd, loadGeneration))
    }

    /**
     * 恢復本局已結束、待補結算摘要的待完成流程：補上摘要或判定和牌後續局，不發布結算或和牌呈現。
     *
     * - 補上摘要時，接著以同一次結果帶回的實例開啟本局結算後的規則選擇並排定換局。
     * - 和牌後本局繼續時，續打的規則選擇已在同一筆寫入開啟，不再排定換局；接著移除同筆掛上的等待，讓續打開始；有要移動的
     *   和牌張時保留等待，由恢復流程另外接手。
     * - 另一個接手的工作已完成同一步，或對局已改變時，不做任何事。
     *
     * @param round 讀到 [transition] 時的對局，用來辨認同一局。
     * @param transition 要接手的待完成流程。
     * @param loadGeneration 讀到 [round] 時權威狀態的載入代數。補摘要、排定換局與移除續打等待都以它核對。
     * @return 接續的結果。對局已改變（包括權威狀態已重新載入）時不做任何事，為 [RoundFollowUpResult.Stale]。
     */
    internal suspend fun concludeRound(
        round: Game,
        transition: PendingGameTransition.ConcludeRound,
        loadGeneration: Long,
    ): RoundFollowUpResult = when (val concluded = concludeRoundUseCase(round, transition, loadGeneration)) {
        is ConcludeRoundUseCase.Result.Ended -> beginRoundEndDecision(concluded.game, concluded.roundEnd, loadGeneration)
        is ConcludeRoundUseCase.Result.Continued -> startContinuing(round, concluded.wait, loadGeneration)
        ConcludeRoundUseCase.Result.Stale -> RoundFollowUpResult.Stale
        is ConcludeRoundUseCase.Result.Aborted -> RoundFollowUpResult.Aborted(Outcome.Error(GameError.MatchAborted(round.id, concluded.reasonId)))
    }

    /**
     * 恢復沒有工作接續的續打等待：直接移除，不重新發布胡牌呈現。
     *
     * @param round 讀到 [wait] 時的對局，用來辨認同一局。
     * @param wait 要移除的等待。
     * @param loadGeneration 讀到 [wait] 時權威狀態的載入代數。
     * @return 接續的結果。對局已不再掛著這一次等待（包括權威狀態已重新載入）時不做任何事，為 [RoundFollowUpResult.Stale]。
     */
    internal suspend fun endContinuationPresentationWait(
        round: Game,
        wait: PendingGameTransition.AwaitContinuationPresentation,
        loadGeneration: Long,
    ): RoundFollowUpResult = endWait(round, wait, loadGeneration)

    /**
     * 本局繼續的寫入採用之後讓續打開始：沒有要移動的和牌張時立即移除等待；有時保留等待，由恢復流程在和牌呈現結束後移牌並移除。
     *
     * @param round 讀到待完成流程時的對局。
     * @param wait 這次掛上的等待。
     * @param loadGeneration 採用 [wait] 時權威狀態的載入代數。
     * @return 保留等待或確實移除時為 [RoundFollowUpResult.Handled]，否則為 [RoundFollowUpResult.Stale]。
     */
    private suspend fun startContinuing(
        round: Game,
        wait: PendingGameTransition.AwaitContinuationPresentation,
        loadGeneration: Long,
    ): RoundFollowUpResult = if (wait.wonTile != null) RoundFollowUpResult.Handled else endWait(round, wait, loadGeneration)

    /**
     * 移除續打等待，有要移動的和牌張時一併移動。
     *
     * @param round 讀到 [wait] 時的對局。
     * @param wait 要移除的等待。
     * @param loadGeneration 讀到或採用 [wait] 時權威狀態的載入代數。
     * @return 確實移除時為 [RoundFollowUpResult.Handled]，否則為 [RoundFollowUpResult.Stale]。
     */
    private suspend fun endWait(
        round: Game,
        wait: PendingGameTransition.AwaitContinuationPresentation,
        loadGeneration: Long,
    ): RoundFollowUpResult = if (endContinuationPresentationWaitUseCase(round, wait, loadGeneration)) RoundFollowUpResult.Handled else RoundFollowUpResult.Stale

    /**
     * 接續已結算的本局：開啟本局結算後的規則選擇並排定換局，不重新發布結算呈現。
     *
     * @param round 讀到 [transition] 時的對局，用來辨認同一局。
     * @param transition 要接手的本局結算後待完成流程。對局已不再掛著這一次登記時不做任何事。
     * @param loadGeneration 讀到 [transition] 時權威狀態的載入代數。
     * @return 接續的結果。排定已不適用（對局已改變、權威狀態已重新載入、另一個工作已接手，或中止未被採用）時為 [RoundFollowUpResult.Stale]。
     */
    internal suspend fun beginRoundEndDecision(
        round: Game,
        transition: PendingGameTransition.BeginRoundEndDecision,
        loadGeneration: Long,
    ): RoundFollowUpResult = followUpOf(round, scheduleRoundChange(round, transition, loadGeneration))

    /**
     * 開啟本局結算後的規則選擇並排定換局，見 [beginRoundEndDecision]。
     *
     * @param round 讀到 [transition] 時的對局。
     * @param transition 要接手的本局結算後待完成流程。
     * @param loadGeneration 讀到或採用 [transition] 時權威狀態的載入代數。
     * @return 排定的結果。
     */
    private suspend fun scheduleRoundChange(
        round: Game,
        transition: PendingGameTransition.BeginRoundEndDecision,
        loadGeneration: Long,
    ): ScheduleRoundConclusionStepUseCase.Result = scheduleRoundConclusionStepUseCase(
        gameId = round.id,
        step = ScheduleRoundConclusionStepUseCase.Step.RoundChange(round = round, transition = transition, loadGeneration = loadGeneration),
    )

    /**
     * 建立排入胡牌呈現的動作。
     *
     * @param round 補摘要或判定續局的寫入採用的對局，取它的場地、場次、開局世代與局。
     * @param presentation 胡牌 use case 建構的呈現內容。
     * @param continuing 本局繼續時的判定。本局結束時為 null。
     * @param settlementAtRoundEnd 結算是否留到本局結束時呈現，這次只呈現胡牌演出。
     * @return 排入胡牌呈現的動作。
     */
    private fun winPresentation(
        round: Game,
        presentation: SettledWinPresentation,
        continuing: WinRoundDirective.ContinueRound?,
        settlementAtRoundEnd: Boolean = false,
    ): () -> Unit {
        val gameId = round.id
        // 「結算提供多少資訊」由 settlementDetail 決定；「是否暫停其他玩家」由 roundContinues 與平台
        // 決定（見 WinPresentationRequest KDoc），兩者互不牽連。
        val detail = continuing?.settlementDetail ?: ContinuingWinSettlementDetail.WINNER_DETAILS
        val settlement = shownSettlement(presentation, continuing, includesWinnerDetails = detail == ContinuingWinSettlementDetail.WINNER_DETAILS)
        // 本局就此結束時，較早的胡牌只列贏家詳情，分數排行在最後一筆合計整局。
        val (earlier, shown) = if (continuing == null) {
            RoundEndScoreTotal.ofWins(round.deferredWinSettlements, settlement, round.roundCompletion?.roundTotal)
        } else {
            emptyList<WinSettlementPresentationRequest>() to settlement
        }
        return presenting(gameId, WIN_PRESENTATION_STEP) {
            presentationPublisher.publishWinPresentation(
                gameId = gameId,
                matchId = round.matchId,
                openingGeneration = round.openingGeneration,
                roundSerial = round.tableState.roundSerial,
                request = WinPresentationRequest(
                    winnerPlayerIds = presentation.winnerPlayerIds,
                    // 結算模式只決定結算提供的資訊範圍，不影響胡牌演出（見 ContinuingWinSettlementDetail KDoc）。
                    celebration = shownCelebration(presentation, continuing),
                    settlement = shown,
                    roundContinues = continuing != null,
                    earlierWinSettlements = earlier,
                    settlementAtRoundEnd = settlementAtRoundEnd,
                ),
            )
        }
    }

    /**
     * 呈現給玩家的胡牌演出。
     *
     * 本局繼續而且規則回報不倒牌時，贏家之後還要用同一副手牌，所以去掉所有展示理由：大牌展示的名稱會讓其他玩家推測出手牌。
     * 規則選擇直接成立的和牌不受影響，例如湊齊的花牌本來就公開。
     *
     * @param presentation 胡牌 use case 建構的呈現內容。
     * @param continuing 本局繼續時的判定。本局結束時為 null。
     * @return 胡牌演出請求。
     */
    private fun shownCelebration(presentation: SettledWinPresentation, continuing: WinRoundDirective.ContinueRound?): WinCelebrationRequest {
        val celebration = presentation.celebration.copy(revealsWinnerHands = revealsWinnerHands(presentation, continuing))
        if (continuing == null || presentation.fromRuleDecision || continuing.revealsWinnerHands) return celebration
        return celebration.copy(winners = celebration.winners.map { it.copy(cueIds = emptyList()) })
    }

    /**
     * 這次胡牌是否倒牌：本局繼續時，自摸、榮和與搶槓照規則回報的設定；本局結束或規則選擇直接成立的和牌照胡牌演出自己的決定。
     *
     * @param presentation 胡牌 use case 建構的呈現內容。
     * @param continuing 本局繼續時的判定。本局結束時為 null。
     * @return 倒牌時為 true。
     */
    private fun revealsWinnerHands(presentation: SettledWinPresentation, continuing: WinRoundDirective.ContinueRound?): Boolean = if (continuing == null || presentation.fromRuleDecision) {
        presentation.celebration.revealsWinnerHands
    } else {
        continuing.revealsWinnerHands
    }

    /**
     * 呈現給玩家的結算。不倒牌時結算也不列出贏家的手牌，與規則選擇不倒牌的和牌相同。
     *
     * @param presentation 胡牌 use case 建構的呈現內容。
     * @param continuing 本局繼續時的判定。本局結束時為 null。
     * @param includesWinnerDetails 是否列出贏家詳情。
     * @return 結算請求。
     */
    private fun shownSettlement(
        presentation: SettledWinPresentation,
        continuing: WinRoundDirective.ContinueRound?,
        includesWinnerDetails: Boolean,
    ): WinSettlementPresentationRequest = presentation.settlement.shownAs(
        revealsWinnerHands = revealsWinnerHands(presentation, continuing),
        includesWinnerDetails = includesWinnerDetails,
    )

    /**
     * 建立排入反應後特殊結果的結算呈現的動作。
     *
     * - 等同胡牌的結果呈現它的胡牌結算；本局較早有列出的胡牌時，排行與收付改成整局合計。
     * - 等同流局的結果在本局較早有列出的胡牌時呈現整局合計的流局結算；沒有時不呈現結算。
     *
     * @param adopted 採用的對局。
     * @param applied 套用的特殊結果。
     * @return 排入呈現的動作。沒有要呈現的結算時為 null。
     */
    private fun specialOutcomePresentation(adopted: Game, applied: ResolvePostReactionRoundOutcomeUseCase.Result.Applied): (() -> Unit)? {
        val gameId = adopted.id
        val total = adopted.roundCompletion?.roundTotal
        val settlement = applied.winSettlement
        if (settlement != null) {
            // 與結束本局的胡牌相同：較早的胡牌依序列出贏家詳情，分數排行在最後一筆合計整局。
            val (earlier, shown) = RoundEndScoreTotal.ofWins(adopted.deferredWinSettlements, settlement, total)
            return presenting(gameId, SPECIAL_OUTCOME_PRESENTATION_STEP) {
                presentationPublisher.publishWinSettlement(
                    gameId = gameId,
                    matchId = adopted.matchId,
                    openingGeneration = adopted.openingGeneration,
                    roundSerial = adopted.tableState.roundSerial,
                    request = shown,
                    earlierWinSettlements = earlier,
                )
            }
        }
        if (adopted.deferredWinSettlements.isEmpty()) return null
        return presenting(gameId, SPECIAL_OUTCOME_PRESENTATION_STEP) {
            exhaustiveDrawSettlementPresentationService.publish(
                gameId = gameId,
                matchId = adopted.matchId,
                openingGeneration = adopted.openingGeneration,
                previousState = adopted.tableState,
                currentState = adopted.tableState,
                aiPlayerIds = adopted.aiPlayerIds,
                reasonId = applied.outcome.id,
                tenpaiPlayerIds = null,
                revealedHands = adopted.tableState.revealedHandSettlements,
                earlierWinSettlements = adopted.deferredWinSettlements,
                roundTotal = total,
            )
        }
    }

    /**
     * 建立排入這次結束本局的流局的統一回合結算呈現的動作。場次、開局世代、局與 AI 名單取自 [round]，不另外按場地讀取。
     *
     * @param round 補上流局摘要的寫入採用的對局。
     * @param previousState 結束前的桌況。
     * @param reason 流局原因，取自「本局已結束」階段。
     * @return 排入流局呈現的動作。
     */
    private fun concludedDrawPresentation(
        round: Game,
        previousState: TableState,
        reason: ExhaustiveDrawReason,
    ): () -> Unit {
        val gameId = round.id
        val currentState = round.tableState
        return presenting(gameId, CONCLUDED_DRAW_PRESENTATION_STEP) {
            exhaustiveDrawSettlementPresentationService.publish(
                gameId = gameId,
                matchId = round.matchId,
                openingGeneration = round.openingGeneration,
                previousState = previousState,
                currentState = currentState,
                aiPlayerIds = round.aiPlayerIds,
                reasonId = reason.id,
                tenpaiPlayerIds = null,
                // 公開名單與等待牌都取自產生流局時保存的第一次 resolver 結果；呈現階段不能重算。
                revealedHands = currentState.revealedHandSettlements,
                earlierWinSettlements = round.deferredWinSettlements,
                roundTotal = round.roundCompletion?.roundTotal,
            )
        }
    }

    /**
     * 包裝排入已提交結果的呈現的動作，由寫入在交易鎖釋放後執行。可隔離的失敗只交給 [diagnostics]，回報器本身可隔離的失敗略過；
     * 其他失敗原樣丟出，由權威狀態的提交後通知處理。
     *
     * @param gameId 對局識別碼。
     * @param name 步驟名稱。
     * @param publish 排入動作。
     * @return 包裝後的動作。
     */
    private fun presenting(gameId: Uuid, name: String, publish: () -> Unit): () -> Unit = {
        try {
            publish()
        } catch (failure: Throwable) {
            if (!failurePolicy.isIsolatableInSynchronousCall(failure)) throw failure
            try {
                diagnostics.onCleanupStepFailed(venueId = gameId, step = name, recipientId = null, failure = failure)
            } catch (reportFailure: Throwable) {
                if (!failurePolicy.isIsolatableInSynchronousCall(reportFailure)) throw reportFailure
            }
        }
    }

    /**
     * 本局以流局結束時的原因。
     *
     * @param state 本局已結束的桌況。
     * @return 流局原因。不是流局或本局未結束時為 null。
     */
    private fun drawReason(state: TableState): ExhaustiveDrawReason? = when (val conclusion = (state.turnPhase as? TurnPhase.RoundOver)?.conclusion) {
        is RoundConclusion.ExhaustiveDraw -> conclusion.reason
        is RoundConclusion.AbortiveDraw -> conclusion.reason
        is RoundConclusion.Win, RoundConclusion.ForcedEnd, null -> null
    }

    /** 呈現步驟名稱。 */
    private companion object {
        /** 一般流局結算後發布結算呈現的步驟。 */
        const val EXHAUSTIVE_DRAW_PRESENTATION_STEP = "exhaustive draw settlement presentation"

        /** 命令結束本局的流局發布結算呈現的步驟。 */
        const val CONCLUDED_DRAW_PRESENTATION_STEP = "concluded draw presentation"

        /** 發布胡牌呈現的步驟。 */
        const val WIN_PRESENTATION_STEP = "win presentation"

        /** 發布反應完成後特殊結果結算的步驟。 */
        const val SPECIAL_OUTCOME_PRESENTATION_STEP = "special outcome settlement presentation"
    }
}
