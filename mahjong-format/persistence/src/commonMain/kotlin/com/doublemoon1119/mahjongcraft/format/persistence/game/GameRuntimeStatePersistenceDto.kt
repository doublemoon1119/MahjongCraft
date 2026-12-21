package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.format.persistence.room.RoomAdmissionPersistenceDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * [Game] 中不屬於麻將規則桌況的可變 runtime 狀態。
 *
 * @property remainingReserveByPlayerId 以玩家 UUID 字串索引的剩餘保留思考時間。
 * @property forcedAutoPlayPlayerIds 已進入強制自動操作的玩家 UUID 字串集合。
 * @property enabledAutomaticControlIdsByPlayerId 以玩家 UUID 字串索引的本局自動操作控制 ID。
 * @property automaticControlRevision 本局自動操作集合的權威 revision。
 * @property isMatchOver 整場對局是否已結束，見 [Game.isMatchOver]。
 * @property pendingTransition 呈現結束後尚待完成的權威流程，見 [Game.pendingTransition]。
 * @property roundCompletion 最近一次本局結算的權威摘要。
 * @property deferredWinSettlements 本局的胡牌留到本局結束才列出的完整結算，見 [Game.deferredWinSettlements]。
 * @property roundAccounting 本局記下的分數變化，見 [Game.roundAccounting]。沒有時為 null。
 * @property concludedWinSettlement 以和牌結束本局、尚待判定本局要不要繼續的結算，見 [Game.concludedWinSettlement]。沒有時為 null。
 * @property matchEndReasonId 整場終局的完整 namespaced 原因。尚未終局時為 null。
 * @property matchResult 終局提交時固定的結果，見 [Game.matchResult]。尚未終局時為 null。
 * @property pendingRuleDecision 尚未完成的規則選擇流程。沒有時為 null。
 * @property ruleDecisionWin 規則選擇流程剛成立、尚待結束本局流程取用的和牌結果。沒有時為 null。
 * @property hostId 開局時的房主 UUID 字串，見 [Game.hostId]。
 * @property roomPlayerIds 開局前房間成員的固定顯示順序。
 * @property interruptedBaseByPlayerId 暫停時保存的決策與其尚未使用的基本思考時間，以玩家 UUID 字串索引，見 [Game.interruptedBaseByPlayerId]。
 * @property matchId 整場對局的穩定 UUID 字串。
 * @property aiPlayerStrategyKeys 以玩家 UUID 字串索引的 AI 策略 key，見 [Game.aiPlayerStrategyKeys]。
 * @property roomAdmission 開局前房間的加入限制及生命週期。
 * @property matchSeed 對局種子的十六進位字串，見 [Game.matchSeed]。只存在伺服器存檔。
 * @property activePlayerIds 這一局至少主動完成一次決策的玩家 UUID 字串，見 [Game.roundActivity]。
 * @property timedOutPlayerIds 這一局至少有一次逾時代打的玩家 UUID 字串，見 [Game.roundActivity]。
 * @property inactiveRoundStreak 連續無人主動操作的局數，見 [Game.inactiveRoundStreak]。
 * @property offlinePauseElapsed 所有真人離線而暫停的累計時間，見 [Game.offlinePauseElapsed]。
 * @property openingGeneration 同一場對局內的開局世代，見 [Game.openingGeneration]。
 * @property decisionRevision 同一場對局內決策依據的修訂，見 [Game.decisionRevision]。
 */
@Serializable
@SerialName("game_runtime_state")
data class GameRuntimeStatePersistenceDto(
    val remainingReserveByPlayerId: Map<String, Duration>,
    val forcedAutoPlayPlayerIds: Set<String>,
    val enabledAutomaticControlIdsByPlayerId: Map<String, Set<String>>,
    val automaticControlRevision: Long,
    val isMatchOver: Boolean,
    val pendingTransition: PendingGameTransitionPersistenceDto?,
    val roundCompletion: RoundCompletionSummaryPersistenceDto?,
    val deferredWinSettlements: List<DeferredWinSettlementPersistenceDto>,
    val roundAccounting: RoundAccountingPersistenceDto?,
    val concludedWinSettlement: DeferredWinSettlementPersistenceDto?,
    val matchEndReasonId: String?,
    val matchResult: MatchResultPersistenceDto?,
    val pendingRuleDecision: PendingRuleDecisionPersistenceDto?,
    val ruleDecisionWin: RuleDecisionWinOutcomePersistenceDto?,
    val hostId: String,
    val roomPlayerIds: List<String>,
    val interruptedBaseByPlayerId: Map<String, InterruptedDecisionBasePersistenceDto>,
    val matchId: String,
    val aiPlayerStrategyKeys: Map<String, String>,
    val roomAdmission: RoomAdmissionPersistenceDto,
    val matchSeed: String,
    val activePlayerIds: Set<String>,
    val timedOutPlayerIds: Set<String>,
    val inactiveRoundStreak: Int,
    val offlinePauseElapsed: Duration,
    val openingGeneration: Long,
    val decisionRevision: Long,
)
