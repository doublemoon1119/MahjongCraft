package com.doublemoon1119.mahjongcraft.flow.server.game.command

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionCredential
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.PresentationBusyDeferredException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.attributeToRule
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.checkVenueScopes
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.getGameVersioned
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.progressionChainFor
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.stoppingWhenSuperseded
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.whenPresentationIdle
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedMatch
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.game.round.AdvanceRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.RoundConclusionFollowUp
import com.doublemoon1119.mahjongcraft.flow.server.game.round.toResumeOutcome
import com.doublemoon1119.mahjongcraft.flow.server.game.start.ReturnToRoomHold
import com.doublemoon1119.mahjongcraft.flow.server.game.start.ReturnToRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.state.deferringCommitFailures
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueLocks
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import kotlin.uuid.Uuid
/**
 * 收斂權威狀態中排定的待完成流程，見 [GameFlowCoordinator.resumePendingGameTransition]。
 *
 * - 玩家命令、自動推進與恢復心跳可能同時要收斂同一張桌的待完成流程，所以每張桌的收斂各自以一把鎖排隊。
 * - 收斂呼叫的本局收尾、換局與回房用例各自寫入場地，之間還有呈現發布與回房前的等待點，所以整段收斂不在一次場地寫入的持有內，
 *   要由這把鎖避免重複執行。
 *
 * @property gameRepository 權威對局數據倉庫。
 * @property commands 收斂的規則失敗保護與讀取核對。
 * @property roundConclusionFollowUp 本局結束的後續處理。
 * @property advanceRoundUseCase 連莊／過莊／開下一局用例。
 * @property returnToRoomUseCase 對局結束後把場地轉回房間用例。
 * @property decisionAvailabilityService 判斷所有真人離線時的暫停。
 * @property presentationBusyGate 只在呈現閒置時收斂。
 * @property claims 一般流程登記的本局收尾；恢復不接手登記中的待完成流程。
 * @property returnToRoomHold 收斂回房流程時、呼叫 [returnToRoomUseCase] 之前的等待點。
 */
internal class PendingTransitionRecovery(
    private val gameRepository: GameRepository,
    private val commands: GameCommandChain,
    private val roundConclusionFollowUp: RoundConclusionFollowUp,
    private val advanceRoundUseCase: AdvanceRoundUseCase,
    private val returnToRoomUseCase: ReturnToRoomUseCase,
    private val decisionAvailabilityService: GameDecisionAvailabilityService,
    private val presentationBusyGate: GamePresentationBusyGate,
    private val claims: RoundConclusionClaims,
    private val returnToRoomHold: ReturnToRoomHold,
) {
    /** 避免玩家命令與恢復心跳同時重複執行同一個待完成流程。每張桌各自一把，一張桌的恢復卡住時不影響其他桌。 */
    private val pendingTransitionLocks = VenueLocks()

    /**
     * 目前等待或持有 [gameId] 恢復鎖的呼叫數。
     *
     * @param gameId 對局。
     * @return 呼叫數。沒有呼叫時為 0。
     */
    internal fun recoveryLockUsers(gameId: Uuid): Int = pendingTransitionLocks.usersOf(gameId)

    /**
     * 在 [matchId] 這一場的推進鏈內執行 [block]。已在這個場地的推進鏈內時沿用它，見 [withProgressionChain]。
     *
     * @param T 結果型別。
     * @param gameId 場地。
     * @param matchId 推進所屬的場次。
     * @param firstRead 新推進鏈的起點，例如呼叫端選出 [matchId] 的那一次讀取。沒有時重新讀取。已在推進鏈內時不用。
     * @param block 鏈內的推進。
     * @return [block] 的結果。場地已沒有這一場時為 null。
     */
    internal suspend fun <T> progressing(gameId: Uuid, matchId: Uuid, firstRead: VersionedGame? = null, block: suspend (ProgressionChain) -> T): T? {
        val start = progressionChainFor(gameId)?.tip ?: firstRead ?: gameRepository.getGameVersioned(gameId)
        return withProgressionChain(start, matchId, stopsWhen = decisionAvailabilityService::isOfflinePaused, block = block)
    }

    /**
     * 收斂 [matchId] 這一場的待完成流程，見 [GameFlowCoordinator.resumePendingGameTransition]。交易提交後才發生的嚴重錯誤在收尾完成後丟出。
     *
     * 整段在 [matchId] 的預期場次範圍與推進鏈內執行（已在這一場的推進鏈內時沿用）：場地已沒有對局、已換成另一場，或推進鏈之外有其他寫入時為
     * [ResumeResult.STOPPED]，不寫入。呈現忙碌的確認有兩次，忙碌時都是 [ResumeResult.NONE]：
     *
     * - 讀取時的確認在推進鏈核對之前。
     * - 收斂第一次改變對局之前，每一筆寫入在交易內再確認一次，排在場次與推進鏈的核對之後：同時已換場或推進鏈已斷時以
     *   [ResumeResult.STOPPED] 為準。
     *
     * @param gameId 欲收斂待完成流程的對局。
     * @param matchId 只收斂這一場的待完成流程。
     * @param firstRead 呼叫端選出 [matchId] 的那一次讀取，作為推進鏈的起點。沒有時重新讀取，見 [progressing]。
     * @return 收斂的結果。
     */
    internal suspend fun resumePending(gameId: Uuid, matchId: Uuid, firstRead: VersionedGame? = null): ResumeResult = deferringCommitFailures {
        stoppingWhenSuperseded(onSuperseded = { ResumeResult.STOPPED }) {
            progressing(gameId, matchId, firstRead) { chain ->
                withExpectedMatch(gameId, matchId, chain.loadGeneration) { resumePendingGameTransitionWithin(gameId, matchId) }
            } ?: ResumeResult.STOPPED
        }
    }

    /**
     * [resumePending] 的本體。
     *
     * @param gameId 欲收斂待完成流程的對局。
     * @param matchId 只收斂這一場的待完成流程。
     * @return 收斂的結果。
     */
    private suspend fun resumePendingGameTransitionWithin(gameId: Uuid, matchId: Uuid): ResumeResult {
        endUnclaimedContinuationWait(gameId, matchId)?.let { return it }
        if (presentationBusyGate.isBusy(gameId)) return ResumeResult.NONE
        // 中途胡牌的呈現不一定阻塞其他玩家繼續摸打（因此 driveAutomatedPlayers 刻意不查這一項），但本局要等
        // 它結束才真的換局，否則尚未呈現完的結算會被新一局的開局呈現取代。
        if (presentationBusyGate.isPresentingContinuingWin(gameId)) return ResumeResult.NONE
        return pendingTransitionLocks.withLock(gameId) { resumeLocked(gameId, matchId) }
    }

    /**
     * 持有這張桌的恢復鎖收斂一次待完成流程，見 [resumePendingGameTransitionWithin]。
     *
     * @param gameId 欲收斂待完成流程的對局。
     * @param matchId 只收斂這一場的待完成流程。
     * @return 收斂的結果。
     */
    private suspend fun resumeLocked(gameId: Uuid, matchId: Uuid): ResumeResult {
        val input = gameRepository.getGameVersioned(gameId)
        val basis = input.game?.takeIf { it.matchId == matchId } ?: return ResumeResult.STOPPED
        // 等鎖或讀取期間，其他工作可能已預備結算呈現並提交結算；讀到對局後再確認一次，呈現排入前不接續。
        if (presentationBusyGate.isBusy(gameId) || presentationBusyGate.isPresentingContinuingWin(gameId)) return ResumeResult.NONE
        // 收斂以這份對局為依據；等鎖期間推進鏈之外有寫入時停止。
        checkVenueScopes(input)
        val transition = basis.pendingTransition ?: return ResumeResult.NONE
        // 排定的流程要等規則選擇視窗關閉後才接續。
        // 要先移動和牌張的續打等待例外：開著的續打選擇要等它移除後才處理。
        val movesWonTile = (transition as? PendingGameTransition.AwaitContinuationPresentation)?.wonTile != null
        if (basis.pendingRuleDecision != null && !movesWonTile) return ResumeResult.NONE
        // 提交它的一般流程正在接續，恢復不搶先。
        if (claims.isClaimed(input)) return ResumeResult.NONE
        // 第一次改變對局之前的每一筆寫入都在交易內再確認呈現閒置；剛開始的呈現讓這次收斂延後，對局與待完成流程原樣保留。
        val resumed = try {
            whenPresentationIdle(gameId, isBusy = { current, owned -> presentationBusyGate.isProgressionBusyFor(gameId, current.matchId, owned) }) {
                resumeTransition(gameId, matchId, input, basis, transition)
            }
        } catch (_: PresentationBusyDeferredException) {
            return ResumeResult.NONE
        }
        return resumed.toResumeResult()
    }

    /**
     * 收斂 [transition] 一次，見 [resumeLocked]。
     *
     * @param gameId 欲收斂待完成流程的對局。
     * @param matchId 只收斂這一場的待完成流程。
     * @param input 收斂依據的對局與版本。
     * @param basis [input] 的對局。
     * @param transition [basis] 的待完成流程。
     * @return 收斂的結果。
     */
    private suspend fun resumeTransition(
        gameId: Uuid,
        matchId: Uuid,
        input: VersionedGame,
        basis: Game,
        transition: PendingGameTransition,
    ): Outcome<Unit, GameError>? = commands.guardProgress(input) {
        val result = when (transition) {
            is PendingGameTransition.ResolveExhaustedWall ->
                roundConclusionFollowUp.resolveExhaustedWall(RoundConclusionCredential.of(basis, input.version.loadGeneration)).toResumeOutcome()

            PendingGameTransition.SettleExhaustiveDraw -> roundConclusionFollowUp.settleExhaustiveDraw(basis, input.version.loadGeneration).toResumeOutcome()

            is PendingGameTransition.ConcludeRound -> roundConclusionFollowUp.concludeRound(basis, transition, input.version.loadGeneration).toResumeOutcome()

            is PendingGameTransition.BeginRoundEndDecision -> roundConclusionFollowUp.beginRoundEndDecision(basis, transition, input.version.loadGeneration).toResumeOutcome()

            is PendingGameTransition.AwaitContinuationPresentation ->
                roundConclusionFollowUp.endContinuationPresentationWait(basis, transition, input.version.loadGeneration).toResumeOutcome()

            PendingGameTransition.AdvanceRound -> {
                when (val result = advanceRoundUseCase(basis)) {
                    is Outcome.Success -> Outcome.Success(Unit)
                    is Outcome.Error -> result
                }
            }

            PendingGameTransition.ReturnToRoom -> {
                returnToRoomHold.beforeReturn(gameId, matchId)
                when (val result = returnToRoomUseCase(gameId, pendingOnly = true)) {
                    is Outcome.Success -> Outcome.Success(Unit)
                    is Outcome.Error -> result
                }
            }
        }
        // 結算、補摘要、開窗或換局時規則違反契約，用例已以讀到的對局中止這一場（或這一場已被替換而沒有中止）；不再按場次中止一次。
        if (result is Outcome.Error && result.error !is GameError.GameNotFound && result.error !is GameError.MatchAborted) {
            throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.INVALID_PROGRESSION,
                diagnostic = "Pending transition ${transition::class.simpleName} was rejected: ${result.error::class.simpleName}",
            ).also { it.attributeToRule(input) }
        }
        result
    }

    /**
     * 把收斂一次待完成流程的結果換成 [ResumeResult]。過期與中止（包括已採用的中止）都要求停止。
     *
     * @return 成功時為 [ResumeResult.CONTINUED]，其餘為 [ResumeResult.STOPPED]。
     */
    private fun Outcome<Unit, GameError>?.toResumeResult(): ResumeResult = if (this is Outcome.Success) ResumeResult.CONTINUED else ResumeResult.STOPPED

    /**
     * 移除沒有工作接續的續打等待（[PendingGameTransition.AwaitContinuationPresentation]），例如接續的工作中途失敗或伺服器重啟後。
     *
     * - 在一般呈現忙碌與規則選擇視窗的檢查之前處理：移除只讓續打開始，之後的摸打與選擇仍各自等呈現閒置。
     * - 有要移動的和牌張（[PendingGameTransition.AwaitContinuationPresentation.wonTile]）時不處理，改由 [resumeLocked] 等呈現閒置後接手。
     * - 提交它的工作仍在接續（登記中）時不搶先。
     * - 以讀到的那一局與那一次等待條件式移除；失敗依原場次處理，不每拍重試同一個矛盾。
     *
     * @param gameId 場地識別碼。
     * @param matchId 只移除這一場的等待。
     * @return 移除的結果，提交它的工作仍在接續時為 [ResumeResult.NONE]。場地已沒有 [matchId] 這一場時為 [ResumeResult.STOPPED]，
     *   不再查詢呈現。沒有等待，或等待要移動和牌張時為 null。
     */
    private suspend fun endUnclaimedContinuationWait(gameId: Uuid, matchId: Uuid): ResumeResult? {
        val input = commands.readChecked(gameId)
        val basis = input.game?.takeIf { it.matchId == matchId } ?: return ResumeResult.STOPPED
        val wait = basis.pendingTransition as? PendingGameTransition.AwaitContinuationPresentation ?: return null
        if (wait.wonTile != null) return null
        if (claims.isClaimed(input)) return ResumeResult.NONE
        return commands.guardProgress(input) { roundConclusionFollowUp.endContinuationPresentationWait(basis, wait, input.version.loadGeneration).toResumeOutcome() }.toResumeResult()
    }
}

/** 收斂一次待完成流程的結果。 */
internal enum class ResumeResult {
    /** 沒有可收斂的待完成流程，或還不能收斂（呈現忙碌、規則選擇開著、提交它的工作仍在接續）。 */
    NONE,

    /** 已收斂，這一步可以繼續。 */
    CONTINUED,

    /** 偵測到待完成流程，但收斂過期、中止，或場地已換成另一場，這一步停止。 */
    STOPPED,
}
