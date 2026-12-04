package com.doublemoon1119.mahjongcraft.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.PlayerDecisionTimer
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.MatchReplacedException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.expectedMatchScopeFor
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedMatch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 管理目前 server session 中所有遊戲的玩家決策計時器。
 *
 * runtime timer 不會寫入 persistence。每次 [reconcile] 會保留仍處於相同決策階段的計時器，並將已完成、
 * 階段改變或失去決策權的計時器所消耗的保留思考時間原子寫回 [GameRepository]——[PlayerDecisionPhase.RULE_DECISION]
 * 是唯一例外，這個階段從不動用共用保留思考時間池（見 [PlayerDecisionTimerFactory.create] KDoc），
 * 結算時也不寫回，避免拿這個階段自己「假裝 0 保留」算出的結果覆蓋掉玩家真正存下的保留思考時間。
 *
 * @property gameRepository 權威遊戲狀態倉庫。
 * @property authorityResolver 解析目前具有決策權的玩家與階段。
 * @property timerFactory 依權威剩餘保留思考時間建立新的決策計時器。
 * @property clock 提供計算與結算使用的單調時間。實作由平台層提供，理由見 [MonotonicClock] KDoc。
 */
class GameDecisionTimerManager(
    private val gameRepository: GameRepository,
    private val authorityResolver: GameDecisionAuthorityResolver,
    private val timerFactory: PlayerDecisionTimerFactory,
    private val clock: MonotonicClock,
) {
    /** 保護 runtime timer 索引及 repository 結算順序的互斥鎖。 */
    private val mutex = Mutex()

    /** 以遊戲及玩家識別碼索引目前進行中的決策計時器。 */
    private val activeTimers = mutableMapOf<Uuid, Map<Uuid, ActiveDecisionTimer>>()

    /**
     * 暫停指定遊戲目前仍有效的決策計時器，並將剩餘基本與保留時間寫回權威狀態。
     *
     * - [completedPlayerId] 已完成的舊決策不會留下可恢復基本時間。
     * - 階段已改變或失去決策權的 timer 也只會結算保留時間。
     * - 只有目前仍維持相同決策階段的 timer 會寫入 `interruptedBaseByPlayerId`，供下一次 [reconcile] 接續一次。
     * - 重複暫停沒有 runtime timer 時不會改寫既有中斷資料。
     * - 在預期場次範圍內（見 [withExpectedMatch]）暫停，而場地已沒有那一場時，丟出 [MatchReplacedException]，不回傳另一場的場次。
     *   沒有 runtime timer 而不寫入時也一樣。
     *
     * @param gameId 欲暫停計時器的遊戲識別碼。
     * @param completedPlayerId 在造成暫停的命令中剛完成決策的玩家。純呈現狀態變化時為 null。
     * @return 暫停時讀到的場次。場地沒有對局時為 null。
     * @throws MatchReplacedException 場地已沒有預期的那一場。
     */
    suspend fun pause(gameId: Uuid, completedPlayerId: Uuid? = null): Uuid? = mutex.withLock {
        val recordedTimers = activeTimers[gameId].orEmpty()
        if (recordedTimers.isEmpty()) {
            val game = gameRepository.getGame(gameId)
            expectedMatchScopeFor(gameId)?.checkBeforeWrite(game)
            return@withLock game?.matchId
        }
        val pausedAt = clock.now()
        val matchId = gameRepository.updateGame(gameId) { currentGame ->
            if (currentGame == null) return@updateGame null to null
            val previousTimers = recordedTimers.ofMatch(currentGame)

            val targets = authorityResolver.resolve(currentGame)
            val remainingReserveByPlayerId = currentGame.remainingReserveByPlayerId.toMutableMap()
            val interruptedBaseByPlayerId = currentGame.interruptedBaseByPlayerId.toMutableMap()
            previousTimers.forEach { (playerId, activeTimer) ->
                val status = activeTimer.timer.statusAt(pausedAt)
                if (activeTimer.phase != PlayerDecisionPhase.RULE_DECISION) {
                    remainingReserveByPlayerId[playerId] = status.reserveRemaining
                }
                val remainsSameDecision = playerId != completedPlayerId && targets[playerId] == activeTimer.phase
                if (remainsSameDecision) {
                    interruptedBaseByPlayerId[playerId] = status.baseRemaining
                } else {
                    interruptedBaseByPlayerId -= playerId
                }
            }
            currentGame.copy(
                remainingReserveByPlayerId = remainingReserveByPlayerId,
                interruptedBaseByPlayerId = interruptedBaseByPlayerId,
            ) to currentGame.matchId
        }
        activeTimers.remove(gameId)
        matchId
    }

    /**
     * 依目前權威遊戲狀態調整決策計時器。
     *
     * [completedPlayerId] 的既有計時器必定先結算。若狀態轉移後該玩家再次取得決策權，會以結算後的
     * 保留思考時間
     * 建立新計時器並重新取得基本思考時間。其他仍處於相同 decision phase 的玩家不會重設。
     *
     * @param gameId 欲調整計時器的遊戲識別碼。
     * @param completedPlayerId 剛完成一次決策的玩家。純狀態恢復或首次建立時為 null。
     * @return 調整完成後所有目前決策者的權威時間狀態。
     */
    suspend fun reconcile(gameId: Uuid, completedPlayerId: Uuid? = null): Map<Uuid, ActivePlayerDecisionStatus> = reconcileMatch(gameId, completedPlayerId).statuses

    /**
     * 同 [reconcile]，另外回傳這些狀態屬於哪一場。
     *
     * @param gameId 欲調整計時器的遊戲識別碼。
     * @param completedPlayerId 剛完成一次決策的玩家。
     * @return 調整完成後的狀態與它們所屬的場次。
     */
    internal suspend fun reconcileMatch(gameId: Uuid, completedPlayerId: Uuid? = null): MatchDecisionStatuses = mutex.withLock {
        val recordedTimers = activeTimers[gameId].orEmpty()
        val settledAt = clock.now()
        val reconciliation = gameRepository.updateGame(gameId) { currentGame ->
            if (currentGame == null) return@updateGame null to null
            val previousTimers = recordedTimers.ofMatch(currentGame)

            val targets = authorityResolver.resolve(currentGame)
            val timersToSettle = previousTimers.filter { (playerId, activeTimer) ->
                playerId == completedPlayerId || targets[playerId] != activeTimer.phase
            }
            val remainingReserveByPlayerId = currentGame.remainingReserveByPlayerId.toMutableMap()
            timersToSettle.forEach { (playerId, activeTimer) ->
                // RULE_DECISION 從不動用共用保留思考時間池（見 PlayerDecisionTimerFactory.create KDoc），
                // 結算時也不寫回，避免用這個階段自己「假裝 0 保留」算出的結果覆蓋掉玩家真正存下的保留時間。
                if (activeTimer.phase == PlayerDecisionPhase.RULE_DECISION) return@forEach
                remainingReserveByPlayerId[playerId] = activeTimer.timer
                    .statusAt(settledAt)
                    .reserveRemaining
            }
            // 保留上一個 session 中斷的基本思考時間供下方建立計時器使用，但權威狀態本身直接消耗掉：
            // 已結算的決策不再接續，而重建過的計時器也只能接續一次，否則下一次 reconcile 會重複套用。
            val keptPlayerIds = previousTimers.filterKeys { playerId ->
                playerId != completedPlayerId && targets[playerId] == previousTimers.getValue(playerId).phase
            }.keys
            val resumeBaseByPlayerId = currentGame.interruptedBaseByPlayerId
                .filterKeys { it in targets.keys && it !in keptPlayerIds }
            val updatedGame = currentGame.copy(
                remainingReserveByPlayerId = remainingReserveByPlayerId,
                interruptedBaseByPlayerId = currentGame.interruptedBaseByPlayerId -
                    resumeBaseByPlayerId.keys - timersToSettle.keys,
            )
            updatedGame to Reconciliation(updatedGame, targets, resumeBaseByPlayerId, previousTimers)
        }

        if (reconciliation == null) {
            activeTimers.remove(gameId)
            return@withLock MatchDecisionStatuses(matchId = null, statuses = emptyMap())
        }

        val nextTimers = reconciliation.targets.mapValues { (playerId, phase) ->
            reconciliation.previousTimers[playerId]
                ?.takeIf { playerId != completedPlayerId && it.phase == phase }
                ?: ActiveDecisionTimer(
                    matchId = reconciliation.game.matchId,
                    phase = phase,
                    timer = timerFactory.create(
                        game = reconciliation.game,
                        playerId = playerId,
                        phase = phase,
                        resumedBase = reconciliation.resumeBaseByPlayerId[playerId],
                    ),
                )
        }
        if (nextTimers.isEmpty()) {
            activeTimers.remove(gameId)
        } else {
            activeTimers[gameId] = nextTimers
        }
        MatchDecisionStatuses(matchId = reconciliation.game.matchId, statuses = statusesAt(nextTimers, clock.now()))
    }

    /**
     * 丟棄 [gameId] 上屬於 [matchId] 的計時器，不寫入權威狀態。用於那一場已從權威狀態移除之後，例如中止。其他場次的計時器不受影響。
     *
     * @param gameId 場地。
     * @param matchId 已移除的場次。
     */
    suspend fun discardMatch(gameId: Uuid, matchId: Uuid) = mutex.withLock {
        val remaining = activeTimers[gameId].orEmpty().filterValues { it.matchId != matchId }
        if (remaining.isEmpty()) activeTimers.remove(gameId) else activeTimers[gameId] = remaining
    }

    /**
     * 結算並淘汰 [gameId] 目前所有的決策計時，讓之後的決策重新計時，例如移除續打等待之前。
     *
     * - 只在交易讀到的對局符合 [condition] 時處理；否則不改變對局與計時器。
     * - 寫回各計時器已用掉的保留思考時間（[PlayerDecisionPhase.RULE_DECISION] 除外，理由同 [reconcile]），
     *   丟棄所有中斷時保存的基本思考時間，並移除這一局的計時器。
     * - 之後的第一次 [reconcile] 給有決策權的玩家完整的基本思考時間。
     *
     * @param gameId 欲淘汰計時的遊戲識別碼。
     * @param condition 交易讀到的對局須符合的條件。
     * @return 已淘汰時為 true。對局不存在或不符合 [condition] 時為 false。
     */
    suspend fun retireAll(gameId: Uuid, condition: (Game) -> Boolean): Boolean = mutex.withLock {
        val recordedTimers = activeTimers[gameId].orEmpty()
        val settledAt = clock.now()
        val retired = gameRepository.updateGame(gameId) { currentGame ->
            if (currentGame == null || !condition(currentGame)) return@updateGame currentGame to false
            val timers = recordedTimers.ofMatch(currentGame)
            val remainingReserveByPlayerId = currentGame.remainingReserveByPlayerId.toMutableMap()
            timers.forEach { (playerId, activeTimer) ->
                if (activeTimer.phase != PlayerDecisionPhase.RULE_DECISION) {
                    remainingReserveByPlayerId[playerId] = activeTimer.timer.statusAt(settledAt).reserveRemaining
                }
            }
            currentGame.copy(
                remainingReserveByPlayerId = remainingReserveByPlayerId,
                interruptedBaseByPlayerId = emptyMap(),
            ) to true
        }
        if (retired) activeTimers.remove(gameId)
        retired
    }

    /**
     * 取得指定遊戲目前所有決策者的權威時間狀態。
     *
     * @param gameId 欲查詢的遊戲識別碼。
     * @return 以玩家識別碼索引的時間狀態。尚未建立計時器時為空 map。
     */
    suspend fun getStatuses(gameId: Uuid): Map<Uuid, ActivePlayerDecisionStatus> = mutex.withLock {
        statusesAt(activeTimers[gameId].orEmpty(), clock.now())
    }

    /** 取得目前所有遊戲及決策者的權威時間狀態。 */
    suspend fun getAllStatuses(): Map<Uuid, Map<Uuid, ActivePlayerDecisionStatus>> = mutex.withLock {
        val now = clock.now()
        activeTimers.mapValues { (_, timers) -> statusesAt(timers, now) }
    }

    /**
     * 同 [getStatuses]，另外標出計時器屬於哪一場。
     *
     * @param gameId 場地。
     * @return 狀態與場次。沒有計時器時場次為 null。
     */
    internal suspend fun getMatchStatuses(gameId: Uuid): MatchDecisionStatuses = mutex.withLock {
        val timers = activeTimers[gameId].orEmpty()
        MatchDecisionStatuses(matchId = timers.values.firstOrNull()?.matchId, statuses = statusesAt(timers, clock.now()))
    }

    /**
     * 取得並標記目前所有完整逾時的玩家，確保同一次逾時只交給 scheduler 處理一次。
     *
     * 玩家會在同一個 repository 交易中耗盡保留思考時間並進入強制自動操作。對應 runtime timer
     * 隨即移除，後續決策由自動操作 driver 直接處理，不再建立新的思考計時器。
     *
     * 交易讀到的對局正在等待續打的和牌呈現時，不認領這一局的逾時，也不改變對局與計時器；等待期間沒有作答權，
     * 計時器由之後的校正依當時的決策重建。
     *
     * @return 本次取得處理權的完整逾時決策。
     */
    suspend fun claimTimedOutDecisions(): List<TimedOutPlayerDecision> = mutex.withLock {
        val now = clock.now()
        val claimed = mutableListOf<TimedOutPlayerDecision>()
        activeTimers.toMap().forEach { (gameId, timers) ->
            val timedOut = timers.filterValues { it.timer.statusAt(now).isTimedOut }
            if (timedOut.isEmpty()) return@forEach

            val waiting = gameRepository.updateGame(gameId) { currentGame ->
                if (currentGame == null) return@updateGame null to false
                // 屬於已被取代的場次的計時器不替目前的場次認領逾時。
                if (timedOut.values.any { it.matchId != currentGame.matchId }) return@updateGame currentGame to true
                if (currentGame.pendingTransition is PendingGameTransition.AwaitContinuationPresentation) return@updateGame currentGame to true
                val timedOutPlayerIds = timedOut.keys.intersect(currentGame.remainingReserveByPlayerId.keys)
                val remainingReserveByPlayerId = currentGame.remainingReserveByPlayerId.toMutableMap()
                timedOutPlayerIds.forEach { playerId ->
                    // RULE_DECISION 逾時本來就沒有動用共用保留思考時間池（理由同 reconcile），
                    // 不能在這裡清空，否則會誤把玩家在其他階段存下的保留時間也一起歸零。
                    if (timedOut.getValue(playerId).phase != PlayerDecisionPhase.RULE_DECISION) {
                        remainingReserveByPlayerId[playerId] = Duration.ZERO
                    }
                }
                currentGame.copy(
                    remainingReserveByPlayerId = remainingReserveByPlayerId,
                    forcedAutoPlayPlayerIds = currentGame.forcedAutoPlayPlayerIds + timedOutPlayerIds,
                ) to false
            }
            if (waiting) return@forEach

            claimed += timedOut.map { (playerId, activeTimer) ->
                TimedOutPlayerDecision(gameId, playerId, activeTimer.phase)
            }
            val remainingTimers = timers - timedOut.keys
            if (remainingTimers.isEmpty()) activeTimers.remove(gameId) else activeTimers[gameId] = remainingTimers
        }
        claimed
    }

    /**
     * 結算目前 session 的所有決策計時器並清除 runtime 索引。
     *
     * 平台停止 server session 時的順序：
     *
     * 1. 停止新的遊戲命令。呼叫端用 [AppCoroutineScope.shutdown] 停止接受新工作、等現有工作自然跑完，
     *    不直接 `cancel()` 還在等鎖或執行到一半的協程。
     * 2. 呼叫本方法。每場遊戲各自以一次 repository 交易寫回所有玩家的剩餘保留思考時間。
     * 3. 解除 persistence dirty listener。
     *
     * 照這個順序，最後使用的保留思考時間才會進入平台已快取的權威存檔快照。
     *
     * 對局正在等待續打的和牌呈現時只寫回保留思考時間：等待之前的決策已不再接續，不替這些計時器保存基本思考時間，到期也
     * 不進入強制自動操作。之前已保存的基本思考時間留在存檔，移除等待時由 [retireAll] 一併清除。
     */
    suspend fun settleAll() = mutex.withLock {
        val settledAt = clock.now()
        activeTimers.forEach { (gameId, timers) ->
            gameRepository.updateGame(gameId) { currentGame ->
                if (currentGame == null) return@updateGame null to Unit
                val remainingReserveByPlayerId = currentGame.remainingReserveByPlayerId.toMutableMap()
                val interruptedBaseByPlayerId = currentGame.interruptedBaseByPlayerId.toMutableMap()
                val exhaustedPlayerIds = mutableSetOf<Uuid>()
                val waiting = currentGame.pendingTransition is PendingGameTransition.AwaitContinuationPresentation
                timers.ofMatch(currentGame).forEach { (playerId, activeTimer) ->
                    val status = activeTimer.timer.statusAt(settledAt)
                    // RULE_DECISION 從不動用共用保留思考時間池，理由同 reconcile。
                    if (activeTimer.phase != PlayerDecisionPhase.RULE_DECISION) {
                        remainingReserveByPlayerId[playerId] = status.reserveRemaining
                    }
                    if (waiting) {
                        interruptedBaseByPlayerId -= playerId
                    } else if (status.isTimedOut) {
                        // 已耗盡全部思考時間卻還沒被 scheduler 取走的決策，直接比照 claimTimedOutDecisions
                        // 進入強制自動操作；不寫入中斷的基本思考時間，下一個 session 也不會再為它建計時器。
                        exhaustedPlayerIds += playerId
                        interruptedBaseByPlayerId -= playerId
                    } else {
                        interruptedBaseByPlayerId[playerId] = status.baseRemaining
                    }
                }
                currentGame.copy(
                    remainingReserveByPlayerId = remainingReserveByPlayerId,
                    forcedAutoPlayPlayerIds = currentGame.forcedAutoPlayPlayerIds + exhaustedPlayerIds,
                    interruptedBaseByPlayerId = interruptedBaseByPlayerId,
                ) to Unit
            }
        }
        activeTimers.clear()
    }

    /** 清除目前 session 的所有 runtime timer，不修改已保存的權威遊戲狀態。 */
    suspend fun clearAll() = mutex.withLock {
        activeTimers.clear()
    }

    /**
     * 將指定時間點的 runtime timers 轉成對外 read model。
     *
     * @param timers 欲轉換的玩家計時器。
     * @param now 計算剩餘時間時使用的單調時間點。
     * @return 以玩家識別碼索引的時間狀態。
     */
    private fun statusesAt(
        timers: Map<Uuid, ActiveDecisionTimer>,
        now: Duration,
    ): Map<Uuid, ActivePlayerDecisionStatus> = timers.mapValues { (playerId, activeTimer) ->
        val status = activeTimer.timer.statusAt(now)
        ActivePlayerDecisionStatus(
            playerId = playerId,
            phase = activeTimer.phase,
            time = status,
        )
    }

    /**
     * 一次 repository reconciliation 取得的更新後遊戲與決策目標。
     *
     * @property game 已結算失效 timer 所消耗保留思考時間的權威遊戲狀態。
     * @property targets 目前仍需要計時的玩家與階段。
     * @property resumeBaseByPlayerId 本次重建計時器時該接續的剩餘基本思考時間。已從 [game] 消耗。
     * @property previousTimers 交易讀到的場次原有的計時器。
     */
    private data class Reconciliation(
        val game: Game,
        val targets: Map<Uuid, PlayerDecisionPhase>,
        val resumeBaseByPlayerId: Map<Uuid, Duration>,
        val previousTimers: Map<Uuid, ActiveDecisionTimer>,
    )

    /**
     * 只留下屬於 [game] 這一場的計時器。場地換成另一場之後，舊場次的計時器不結算到新的一場，也不沿用。
     *
     * @param game 交易讀到的對局。
     * @return 同一場的計時器。
     */
    private fun Map<Uuid, ActiveDecisionTimer>.ofMatch(game: Game): Map<Uuid, ActiveDecisionTimer> = filterValues { it.matchId == game.matchId }

    /**
     * runtime 中單一玩家目前的決策階段與計時器。
     *
     * @property matchId 建立計時器時的場次。場地換成另一場之後，交易內不再採用這個計時器。
     * @property phase 玩家目前所處的決策階段。
     * @property timer 該次決策的基本思考時間與保留思考時間計時器。
     */
    private data class ActiveDecisionTimer(
        val matchId: Uuid,
        val phase: PlayerDecisionPhase,
        val timer: PlayerDecisionTimer,
    )
}

/**
 * 一個場地的決策時間狀態，以及它們屬於哪一場。
 *
 * @property matchId 計算這些狀態時讀到的場次。場地沒有對局時為 null。
 * @property statuses 以玩家索引的時間狀態。
 */
internal data class MatchDecisionStatuses(val matchId: Uuid?, val statuses: Map<Uuid, ActivePlayerDecisionStatus>)
