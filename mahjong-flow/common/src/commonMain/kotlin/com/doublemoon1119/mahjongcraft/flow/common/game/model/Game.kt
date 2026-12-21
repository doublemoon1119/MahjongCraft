package com.doublemoon1119.mahjongcraft.flow.common.game.model

import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.logic.module.internal.requireValidAutomaticControlIds
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.time.Duration
import kotlin.uuid.Uuid
/**
 * 進行中遊戲的 flow 層權威狀態。
 *
 * 此模型包含完整桌況與未公開資料，僅供伺服器內部的 repository 與 use case 使用，
 * 不得直接作為網路傳輸模型。對外資料必須先依讀取者身分投影為快照。
 *
 * @property tableState 麻將規則運算使用的完整桌況。
 * @property flowConfig 不影響麻將規則的流程與觀看設定。
 * @property remainingReserveByPlayerId 每位玩家在整場遊戲中尚未使用的保留思考時間。
 * @property forcedAutoPlayPlayerIds 已耗盡思考時間、目前這一次決策必須由伺服器自動操作的玩家。
 *   - 只鎖住逾時當下那一次決策，不會永久接管。
 *   - `com.doublemoon1119.mahjongcraft.flow.server.game.command.GameFlowCoordinator` 替這裡的玩家送出自動命令後立即移除。
 *   - 玩家的下一次決策仍會拿到完整的基本思考時間。
 * @property enabledAutomaticControlIdsByPlayerId 每位玩家在目前這一局啟用的自動操作控制 ID。沒有出現在
 *   map 中的玩家視為未啟用任何控制。本狀態與逾時用的 [forcedAutoPlayPlayerIds] 無關，並在換局時清空。
 * @property automaticControlRevision 本局自動操作集合的單調 revision。接受實際變更或進入下一局時遞增，
 *   供更新用例拒絕以舊快照為基礎的提交。
 * @property isMatchOver 整場對局是否已依規則的 `GameLength` 結束
 *   （見 `com.doublemoon1119.mahjongcraft.flow.server.game.round.AdvanceRoundUseCase`）。
 *   - 一旦成立，`tableState` 維持結束當下的樣子不再變動。
 *   - `AiTurnDriver`／`ForcedAutoPlayDriver` 都會檢查這個欄位並提前跳過，避免重複摸牌或重複觸發流局結算。
 * @property pendingTransition 呈現結束後尚待完成的權威流程。`null` 代表沒有待收斂的流程。
 * @property roundCompletion 最近一次本局結算的權威摘要。進入下一局後清除。
 * @property deferredWinSettlements 本局的胡牌留到本局結束才列出的完整結算，依胡牌先後排列，見
 *   [ContinuingWinSettlementDetail.DETAILS_AT_ROUND_END]。判定本局繼續的那筆寫入加入，本局結束的結算呈現取用，進入下一局後清除。
 * @property roundAccounting 本局從第一筆留到本局結束列出的胡牌起記下的分數變化，供整局合計使用。還沒有這種胡牌時為 null，
 *   進入下一局後清除。
 * @property concludedWinSettlement 以和牌結束本局的那一筆寫入建立的完整結算，等判定本局要不要繼續的寫入取用後清除。
 *   跟著權威狀態保存，判定前伺服器中斷時，恢復後的判定照樣能把它留到本局結束列出。沒有時為 null。
 * @property matchEndReasonId 整場終局的完整 namespaced 原因。尚未終局時為 null。
 * @property matchResult 終局提交時固定的結果，回房時交接到房間。尚未終局時為 null。
 * @property pendingRuleDecision 尚待完成的規則選擇視窗。開著時一般摸打、自動操作與換局都暫停。沒有視窗時為 null。
 * @property ruleDecisionWin 規則選擇流程剛成立、尚待結束本局流程取用的和牌結果。沒有時為 null。
 * @property hostId 開局時的房主 Uuid，取自原本的 `Room.hostId`。
 *   - `com.doublemoon1119.mahjongcraft.flow.server.game.start.StartGameUseCase` 把 Room 轉換成 Game 後，
 *     房主身分不再能從 `Room` 讀出。保留在這裡，讓對局結束轉回 Room（見 `ReturnToRoomUseCase`）時能還原同一位房主。
 *   - 預設值取第一位玩家，只供未指定房主的測試情境使用。
 *   - `tableState` 沒有任何玩家時（同樣只見於測試情境）退回隨機值，不受下方驗證約束。
 * @property roomPlayerIds 開局前房間成員的固定顯示順序。開局的座位洗牌不得覆寫此順序。
 * @property aiPlayerStrategyKeys 由 AI 操控的玩家 Uuid 對應到其 AI 策略 key。開局時取自房間，對局結束轉回房間時還原。
 *   不在其中的玩家由真人操控。
 * @property interruptedBaseByPlayerId 因 server session 結束或 blocking presentation 而暫停的那一次決策與其尚未使用的
 *   基本思考時間，以玩家 Uuid 索引。
 *   - `PlayerDecisionTimer.startedAt` 屬於 runtime 單調時間、不得持久化，因此只寫回剩餘量。
 *   - 只有之後同一個決策（見 [InterruptedDecisionBase.decision]）才接續；接續一次即清除，決策換掉時也清除。
 *   - 沒有可接續資料的玩家取得決策權時，重新取得完整基本思考時間。
 * @property matchId 整場對局的穩定識別碼。與場地本身的 [TableState.id] 分離，讓同一場地可承載多場對局歷史。
 * @property roomAdmission 開局前房間的加入限制，回房時原樣還原。
 * @property matchSeed 整場對局衍生座位、牌山與骰子的不公開種子。只存在伺服器，不得送給任何客戶端。每一局以
 *   [TableState.roundSerial] 為序號從種子衍生亂數，確保每一局都使用不同的亂數。
 * @property roundActivity 真人玩家在目前這一局怎麼完成決策，換局時清空。
 * @property inactiveRoundStreak 連續幾局所有真人都只有逾時代打、沒有主動操作，從 `0` 到 [TableState.MAX_ROUND_COUNT]。
 *   任何一局有人主動操作就歸零。
 * @property offlinePauseElapsed 這場因所有真人都離線而暫停的累計時間。伺服器停止期間不計入。
 * @property openingGeneration 同一場對局內的開局世代，新的一場從 `0` 起算。
 *   - 換局（含連莊與流局重來）沿用原值，局由 [TableState.roundSerial] 區分。
 *   - 同一場對局在原地換上另一個開局時加一，讓「哪一場、第幾局、第幾代」能識別一個開局。
 * @property decisionRevision 同一場對局內決策依據的修訂，新的一場從 `0` 起算，只增不減。
 *   - 由權威狀態的提交統一指定，寫入端帶來的值會被忽略。
 *   - 桌況、規則選擇視窗、待完成流程、整場是否結束、強制自動操作名單、AI 策略、本局結算摘要、
 *     規則選擇成立的和牌或 [openingGeneration] 改變時加一，一次提交最多加一。
 *   - 桌況只有各座位立牌的排列不同時視為沒有改變；剛摸的牌與副露照常比較。
 *   - 計時、離線暫停、本局活動、自動操作設定、房間准許、流程設定、房主與成員順序、終局原因的改變不影響。
 */
data class Game(
    val tableState: TableState,
    val flowConfig: GameFlowConfig,
    val remainingReserveByPlayerId: Map<Uuid, Duration> = tableState.players.associate {
        it.id to flowConfig.timeControl.reserve
    },
    val forcedAutoPlayPlayerIds: Set<Uuid> = emptySet(),
    val enabledAutomaticControlIdsByPlayerId: Map<Uuid, Set<String>> = emptyMap(),
    val automaticControlRevision: Long = 0L,
    val isMatchOver: Boolean = false,
    val pendingTransition: PendingGameTransition? = null,
    val roundCompletion: RoundCompletionSummary? = null,
    val deferredWinSettlements: List<WinSettlementPresentationRequest> = emptyList(),
    val roundAccounting: RoundAccounting? = null,
    val concludedWinSettlement: WinSettlementPresentationRequest? = null,
    val matchEndReasonId: String? = null,
    val matchResult: MatchResult? = null,
    val pendingRuleDecision: PendingRuleDecision? = null,
    val ruleDecisionWin: RuleDecisionWinOutcome? = null,
    val hostId: Uuid = tableState.players.firstOrNull()?.id ?: Uuid.random(),
    val roomPlayerIds: List<Uuid> = tableState.players.map { it.id },
    val aiPlayerStrategyKeys: Map<Uuid, String> = emptyMap(),
    val interruptedBaseByPlayerId: Map<Uuid, InterruptedDecisionBase> = emptyMap(),
    val matchId: Uuid = Uuid.random(),
    val roomAdmission: RoomAdmissionState = RoomAdmissionState(),
    val matchSeed: MatchSeed = MatchSeed.generate(),
    val roundActivity: RoundPlayerActivity = RoundPlayerActivity(),
    val inactiveRoundStreak: Int = 0,
    val offlinePauseElapsed: Duration = Duration.ZERO,
    val openingGeneration: Long = 0L,
    val decisionRevision: Long = 0L,
) {
    init {
        val playerIds = tableState.players.mapTo(mutableSetOf()) { it.id }
        require(remainingReserveByPlayerId.keys == playerIds) {
            "Remaining reserve time must contain exactly the game players"
        }
        require(remainingReserveByPlayerId.values.all { it.isFinite() && !it.isNegative() }) {
            "Remaining reserve time must be finite and not negative"
        }
        require(forcedAutoPlayPlayerIds.all { it in playerIds }) {
            "Forced auto-play players must belong to the game"
        }
        require(enabledAutomaticControlIdsByPlayerId.keys.all { it in playerIds }) {
            "Automatic control players must belong to the game"
        }
        enabledAutomaticControlIdsByPlayerId.values.forEach(::requireValidAutomaticControlIds)
        require(automaticControlRevision >= 0L) { "Automatic control revision must not be negative" }
        require(roundActivity.activePlayerIds.all { it in playerIds } && roundActivity.timedOutPlayerIds.all { it in playerIds }) {
            "Round activity must only contain game players"
        }
        require(inactiveRoundStreak in 0..TableState.MAX_ROUND_COUNT) { "Inactive round streak must be between 0 and ${TableState.MAX_ROUND_COUNT}" }
        require(offlinePauseElapsed.isFinite() && !offlinePauseElapsed.isNegative()) {
            "Offline pause time must be finite and not negative"
        }
        require(openingGeneration >= 0L) { "Opening generation must not be negative" }
        require(decisionRevision >= 0L) { "Decision revision must not be negative" }
        require(pendingRuleDecision?.participantPlayerIds?.all { it in playerIds } != false) {
            "Rule decision participants must belong to the game"
        }
        require(ruleDecisionWin?.let { win -> win.winnerPlayerIds.all { it in playerIds } && win.responsiblePlayerIds.all { it in playerIds } } != false) {
            "Rule decision win players must belong to the game"
        }
        require((pendingTransition as? PendingGameTransition.ConcludeRound)?.winBasis?.involvedPlayerIds?.all { it in playerIds } != false) {
            "Concluded win basis must only refer to game players"
        }
        require(playerIds.isEmpty() || hostId in playerIds) {
            "Host must belong to the game"
        }
        require(roomPlayerIds.size == playerIds.size && roomPlayerIds.toSet() == playerIds) {
            "Room player order must contain every game player exactly once"
        }
        require(aiPlayerStrategyKeys.keys.all { it in playerIds }) {
            "AI players must belong to the game"
        }
        require(aiPlayerStrategyKeys.values.all(String::isNotBlank)) {
            "AI strategy keys must not be blank"
        }
        require(roundCompletion?.settledScoresByPlayerId?.keys?.let { it == playerIds } != false) {
            "Round completion scores must contain exactly the game players"
        }
        require(interruptedBaseByPlayerId.keys.all { it in playerIds }) {
            "Interrupted base time must only contain game players"
        }
        require(interruptedBaseByPlayerId.values.all { it.decision.matchId == matchId }) {
            "Interrupted base time must belong to this match"
        }
        require(matchResult == null || isMatchOver && matchResult.matchId == matchId && matchResult.players.mapTo(mutableSetOf()) { it.playerId } == playerIds) {
            "Match result must belong to this ended match and its players"
        }
    }

    /** 與場地及 [TableState] 共用的穩定識別碼。 */
    val id: Uuid get() = tableState.id

    /** 由 AI 操控的玩家。 */
    val aiPlayerIds: Set<Uuid> get() = aiPlayerStrategyKeys.keys

    /** 由真人操控的玩家。 */
    val humanPlayerIds: Set<Uuid> get() = tableState.players.mapTo(mutableSetOf()) { it.id } - aiPlayerIds

    /**
     * [playerId] 是否由 AI 操控。
     *
     * @param playerId 欲查詢的玩家。
     * @return 此玩家由 AI 操控時為 `true`，否則為 `false`。
     */
    fun isAi(playerId: Uuid): Boolean = playerId in aiPlayerStrategyKeys

    /**
     * 下一個自動操作 revision。版號必須保持新舊順序，所以用完時不繞回也不停在最大值。
     *
     * @return 目前的 [automaticControlRevision] 加一。
     * @throws IllegalStateException 版號已是 [Long] 的最大值時，例如存檔被改成這個值。呼叫端不改變狀態並讓這次操作失敗。
     */
    fun nextAutomaticControlRevision(): Long {
        check(automaticControlRevision < Long.MAX_VALUE) { "Automatic control revision is exhausted" }
        return automaticControlRevision + 1L
    }

    /**
     * 下一筆改變決策依據的寫入會得到的 [decisionRevision]。修訂必須保持新舊順序，所以用完時不繞回也不停在最大值。
     *
     * @return 目前的 [decisionRevision] 加一。
     * @throws IllegalStateException 修訂已是 [Long] 的最大值時。呼叫端不改變狀態並讓這次寫入失敗。
     */
    fun nextDecisionRevision(): Long {
        check(decisionRevision < Long.MAX_VALUE) { "Decision revision is exhausted" }
        return decisionRevision + 1L
    }
}
