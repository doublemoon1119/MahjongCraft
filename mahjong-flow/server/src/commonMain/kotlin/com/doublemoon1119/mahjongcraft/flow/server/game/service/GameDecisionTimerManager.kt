package com.doublemoon1119.mahjongcraft.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.InterruptedDecisionBase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.CommandWriteGuard
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VenueWorkSupersededException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.checkVenueScopes
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.getGameVersioned
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedMatch
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.collectingCommitReceipts
import com.doublemoon1119.mahjongcraft.flow.server.state.requireNoHeldVenueWrite
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 管理目前 server session 中所有遊戲的玩家決策計時器。
 *
 * - 每個計時器屬於玩家的一個決策（[PlayerDecisionIdentity]）。校正時只有玩家仍有計時資格、而且仍在做同一個決策才沿用；
 *   否則結算，為目前需要計時的決策建立新的計時器。
 * - 同一場內結算時把已用掉的保留思考時間寫回 [GameRepository]；場地換成另一場時直接丟棄舊場的計時器，不寫回新的一場。
 * - [PlayerDecisionPhase.RULE_DECISION] 不寫回保留思考時間：這個階段從不動用共用保留思考時間池（見 [PlayerDecisionTimerFactory.create]
 *   KDoc），它的計時器保留時間為零，結算不得覆蓋玩家共用的保留思考時間。
 * - 暫停保存的基本思考時間（[Game.interruptedBaseByPlayerId]）只接續同一個決策；玩家目前的決策（不看計時資格）已不是保存的
 *   那一個時，在下一筆計時寫入時清除。
 * - 每筆計時寫入在交易內算好之後的計時器；交易被採用（含採用後才取消或丟錯）或確認不需寫入時才換上，交易被拒時保留原本的計時器。
 * - 計時寫入不在命令的寫入範圍內執行：協程情境有 [CommandWriteGuard] 時，每個入口在寫入任何場地之前丟出 [IllegalStateException]。
 * - runtime timer 不寫入 persistence。以 [AuthoritativeStateStore.load] 換上權威狀態之前，須先停止舊 session 的計時工作並以
 *   [clearAll] 清除，避免舊計時器被套用到載入後的狀態。每個計時器另記建立它的交易讀到的載入代數；每筆計時交易只沿用、結算或
 *   寫回同一代數的計時器，順序有誤時舊計時器也不會影響載入後的狀態。
 * - 每次換上計時器後在同一把鎖內發布 [samples]。內容沒有改變的場地沿用原本的版本；計時器全部移除的場地從樣本中移除。
 *
 * @property gameRepository 權威遊戲狀態倉庫。
 * @property authorityResolver 解析目前需要計時的玩家與他們的決策。
 * @property timerFactory 依權威剩餘保留思考時間建立新的決策計時器。
 * @property clock 提供計算與結算使用的單調時間。實作由平台層提供，理由見 [MonotonicClock] KDoc。
 */
class GameDecisionTimerManager(
    private val gameRepository: GameRepository,
    private val authorityResolver: GameDecisionAuthorityResolver,
    private val timerFactory: PlayerDecisionTimerFactory,
    private val clock: MonotonicClock,
) : DecisionTimerSampleSource {
    /** 保護 runtime timer 索引及 repository 結算順序的互斥鎖。 */
    private val mutex = Mutex()

    /** 以遊戲及玩家識別碼索引目前進行中的決策計時器。 */
    private val activeTimers = mutableMapOf<Uuid, Map<Uuid, ActiveDecisionTimer>>()

    /** 下一個配發給場地內容的版本。清除世代內只增不減。 */
    private var nextVersion = 1L

    /** 目前發布的計時樣本。 */
    private val mutableSamples = MutableStateFlow(DecisionTimerSamples(clearGeneration = 0L, venues = emptyMap(), removedVersions = emptyMap(), absentVersion = 0L))

    override val samples: StateFlow<DecisionTimerSamples> = mutableSamples.asStateFlow()

    /**
     * 暫停指定遊戲目前的決策計時器，並將剩餘時間寫回權威狀態。
     *
     * - 寫回所有計時器已用掉的保留思考時間（[PlayerDecisionPhase.RULE_DECISION] 除外）。
     * - 玩家仍有計時資格、而且仍在做計時器的那一個決策時，保存剩餘基本思考時間（覆寫），供之後同一個決策接續一次。
     *   其他計時器不新增保存。
     * - 已不是玩家目前決策的保存一併清除。
     * - 沒有 runtime timer 時不寫入，不改寫既有保存。
     * - 在預期場次範圍內（見 [withExpectedMatch]）或推進鏈內（見 [withProgressionChain]）暫停，而這份工作已被取代時，丟出
     *   [VenueWorkSupersededException]，不回傳另一場的場次。沒有 runtime timer 而不寫入時也一樣。
     *
     * @param gameId 欲暫停計時器的遊戲識別碼。
     * @return 暫停時讀到的場次。場地沒有對局時為 null。
     * @throws VenueWorkSupersededException 場地已沒有預期的那一場，或推進鏈已不能接續。
     * @throws IllegalStateException 在命令的寫入範圍內呼叫時。
     */
    suspend fun pause(gameId: Uuid): Uuid? {
        checkOutsideCommand()
        return locked {
            val recordedTimers = activeTimers[gameId].orEmpty()
            if (recordedTimers.isEmpty()) {
                val read = gameRepository.getGameVersioned(gameId)
                checkVenueScopes(read)
                return@locked read.game?.matchId
            }
            val pausedAt = clock.now()
            updateWithHandoff(gameId) { currentGame ->
                if (currentGame == null) return@updateWithHandoff Planned(game = null, result = null, index = emptyMap())
                val targets = authorityResolver.resolve(currentGame)
                val remainingReserveByPlayerId = currentGame.remainingReserveByPlayerId.toMutableMap()
                val saved = currentDecisionsOnly(currentGame).toMutableMap()
                recordedTimers.ofMatch(currentGame, gameRepository.loadGeneration()).forEach { (playerId, activeTimer) ->
                    val status = activeTimer.timer.statusAt(pausedAt)
                    if (activeTimer.decision.phase != PlayerDecisionPhase.RULE_DECISION) {
                        remainingReserveByPlayerId[playerId] = status.reserveRemaining
                    }
                    if (targets[playerId] == activeTimer.decision) {
                        saved[playerId] = InterruptedDecisionBase(activeTimer.decision, status.baseRemaining)
                    }
                }
                Planned(
                    game = currentGame.copy(remainingReserveByPlayerId = remainingReserveByPlayerId, interruptedBaseByPlayerId = saved),
                    result = currentGame.matchId,
                    index = emptyMap(),
                )
            }
        }
    }

    /**
     * 依目前權威遊戲狀態調整決策計時器。
     *
     * - 玩家仍有計時資格、而且仍在做計時器的那一個決策時沿用，不重設基本思考時間。
     * - 決策換掉或失去計時資格時結算，寫回保留思考時間；場地換成另一場時直接丟棄舊場的計時器。
     * - 為目前需要計時、沒有沿用計時器的決策建立新的計時器，取得完整基本思考時間；有同一個決策的保存時改為接續保存的基本思考時間，
     *   並消耗這筆保存。
     * - 已不是玩家目前決策的保存一併清除；玩家只是暫時失去計時資格時保留。
     *
     * @param gameId 欲調整計時器的遊戲識別碼。
     * @return 調整完成後所有目前決策者的權威時間狀態。
     * @throws IllegalStateException 在命令的寫入範圍內呼叫時。
     */
    suspend fun reconcile(gameId: Uuid): Map<Uuid, ActivePlayerDecisionStatus> {
        checkOutsideCommand()
        return locked {
            val recordedTimers = activeTimers[gameId].orEmpty()
            val settledAt = clock.now()
            val nextTimers = updateWithHandoff(gameId) { currentGame ->
                if (currentGame == null) return@updateWithHandoff Planned(game = null, result = emptyMap(), index = emptyMap())
                val generation = gameRepository.loadGeneration()
                val previousTimers = recordedTimers.ofMatch(currentGame, generation)
                val targets = authorityResolver.resolve(currentGame)
                val keptTimers = previousTimers.filter { (playerId, activeTimer) -> targets[playerId] == activeTimer.decision }
                val remainingReserveByPlayerId = currentGame.remainingReserveByPlayerId.toMutableMap()
                (previousTimers - keptTimers.keys).forEach { (playerId, activeTimer) ->
                    if (activeTimer.decision.phase == PlayerDecisionPhase.RULE_DECISION) return@forEach
                    remainingReserveByPlayerId[playerId] = activeTimer.timer.statusAt(settledAt).reserveRemaining
                }
                val saved = currentDecisionsOnly(currentGame)
                val resumed = saved.filter { (playerId, base) -> playerId !in keptTimers && targets[playerId] == base.decision }
                // 仍在進行的計時器已涵蓋同一個決策，不再保留它的舊保存。
                val updatedGame = currentGame.copy(
                    remainingReserveByPlayerId = remainingReserveByPlayerId,
                    interruptedBaseByPlayerId = saved - resumed.keys - keptTimers.keys,
                )
                val nextTimers = targets.mapValues { (playerId, decision) ->
                    keptTimers[playerId] ?: ActiveDecisionTimer(
                        decision = decision,
                        timer = timerFactory.create(
                            game = updatedGame,
                            playerId = playerId,
                            phase = decision.phase,
                            resumedBase = resumed[playerId]?.base,
                        ),
                        loadGeneration = generation,
                    )
                }
                Planned(game = updatedGame, result = nextTimers, index = nextTimers)
            }
            statusesAt(nextTimers, clock.now())
        }
    }

    /**
     * 丟棄 [gameId] 上屬於 [matchId] 的計時器，不寫入權威狀態。用於那一場已從權威狀態移除之後，例如中止。其他場次的計時器不受影響。
     *
     * @param gameId 場地。
     * @param matchId 已移除的場次。
     * @throws IllegalStateException 在命令的寫入範圍內呼叫時。
     */
    suspend fun discardMatch(gameId: Uuid, matchId: Uuid) {
        checkOutsideCommand()
        locked {
            val remaining = activeTimers[gameId].orEmpty().filterValues { it.decision.matchId != matchId }
            replaceTimers(gameId, remaining, venueHasGame = gameRepository.getGame(gameId) != null)
        }
    }

    /**
     * 丟掉對局已不存在的場地的計時器移除紀錄，見 [DecisionTimerSamples.removedVersions]。對局可能在本管理器之外被移除（例如拆掉
     * 暫停中的桌子），由定期的全域處理呼叫。丟掉紀錄時 [DecisionTimerSamples.absentVersion] 前進，這些場地的鍵因此仍不會重複。
     */
    suspend fun forgetRemovedVenues() {
        locked {
            if (mutableSamples.value.removedVersions.isEmpty()) return@locked
            val existing = gameRepository.getAllGameIds()
            val sample = mutableSamples.value
            val kept = sample.removedVersions.filterKeys { it in existing }
            if (kept.size == sample.removedVersions.size) return@locked
            mutableSamples.value = sample.copy(removedVersions = kept, absentVersion = nextVersion++)
        }
    }

    /**
     * 結算並淘汰 [gameId] 目前所有的決策計時，讓之後的決策重新計時，例如移除續打等待之前。
     *
     * - 只在交易讀到的對局符合 [condition] 時處理；否則不改變對局與計時器。
     * - 寫回各計時器已用掉的保留思考時間（[PlayerDecisionPhase.RULE_DECISION] 除外，理由同 [reconcile]），
     *   丟棄所有保存的基本思考時間，並移除這一局的計時器。
     * - 之後的第一次 [reconcile] 給有決策權的玩家完整的基本思考時間。
     *
     * @param gameId 欲淘汰計時的遊戲識別碼。
     * @param condition 交易讀到的對局須符合的條件。
     * @return 已淘汰時為 true。對局不存在或不符合 [condition] 時為 false。
     * @throws IllegalStateException 在命令的寫入範圍內呼叫時。
     */
    suspend fun retireAll(gameId: Uuid, condition: (Game) -> Boolean): Boolean {
        checkOutsideCommand()
        return locked {
            val recordedTimers = activeTimers[gameId].orEmpty()
            val settledAt = clock.now()
            updateWithHandoff(gameId) { currentGame ->
                if (currentGame == null || !condition(currentGame)) return@updateWithHandoff Planned(game = currentGame, result = false, index = null)
                val remainingReserveByPlayerId = currentGame.remainingReserveByPlayerId.toMutableMap()
                recordedTimers.ofMatch(currentGame, gameRepository.loadGeneration()).forEach { (playerId, activeTimer) ->
                    if (activeTimer.decision.phase != PlayerDecisionPhase.RULE_DECISION) {
                        remainingReserveByPlayerId[playerId] = activeTimer.timer.statusAt(settledAt).reserveRemaining
                    }
                }
                Planned(
                    game = currentGame.copy(remainingReserveByPlayerId = remainingReserveByPlayerId, interruptedBaseByPlayerId = emptyMap()),
                    result = true,
                    index = emptyMap(),
                )
            }
        }
    }

    /**
     * 取得指定遊戲目前所有決策者的權威時間狀態。
     *
     * @param gameId 欲查詢的遊戲識別碼。
     * @return 以玩家識別碼索引的時間狀態。尚未建立計時器時為空 map。
     */
    suspend fun getStatuses(gameId: Uuid): Map<Uuid, ActivePlayerDecisionStatus> = locked {
        statusesAt(activeTimers[gameId].orEmpty(), clock.now())
    }

    /** 取得目前所有遊戲及決策者的權威時間狀態。 */
    suspend fun getAllStatuses(): Map<Uuid, Map<Uuid, ActivePlayerDecisionStatus>> = locked {
        val now = clock.now()
        activeTimers.mapValues { (_, timers) -> statusesAt(timers, now) }
    }

    /**
     * 認領目前所有完整逾時的決策，確保同一次逾時只交出一次。逐場各自一筆交易。
     *
     * - 只認領玩家仍有計時資格、而且仍在做計時器那一個決策的逾時：同一筆交易耗盡保留思考時間（[PlayerDecisionPhase.RULE_DECISION]
     *   除外）並列入強制自動操作，移除對應的 runtime timer。後續決策由自動操作 driver 直接處理，不再建立新的思考計時器。
     * - 決策已換掉或失去計時資格的逾時計時器不認領，留給下一次 [reconcile] 結算。
     * - 交易讀到的對局正在等待續打的和牌呈現，或計時器屬於已被取代的場次時，不認領這一場，也不改變對局與計時器。
     * - 場地已沒有對局時移除這一場已逾時的計時器，不交出任何認領。
     * - 某一場的交易被採用（含採用後才取消或丟錯）時，先換上這一場的計時器，再把這一場的認領交給 [onClaimed]；之後的場次失敗時
     *   例外照常丟出，已交出的場次不會再被認領。
     *
     * @param onClaimed 接收一場已採用的認領，只在認領不為空時呼叫。在持有本管理器的鎖時同步呼叫，須快、不可掛起、不得丟錯、
     *   不得重入本管理器。
     * @return 本次交出的全部認領。
     * @throws IllegalStateException 在命令的寫入範圍內呼叫時。
     */
    suspend fun claimTimedOutDecisions(onClaimed: (gameId: Uuid, claimed: List<TimedOutPlayerDecision>) -> Unit): List<TimedOutPlayerDecision> {
        checkOutsideCommand()
        return locked {
            val now = clock.now()
            val claimed = mutableListOf<TimedOutPlayerDecision>()
            activeTimers.toMap().forEach { (gameId, timers) ->
                val timedOut = timers.filterValues { it.timer.statusAt(now).isTimedOut }
                if (timedOut.isEmpty()) return@forEach
                val deliver = { claims: List<TimedOutPlayerDecision> ->
                    if (claims.isNotEmpty()) {
                        claimed += claims
                        onClaimed(gameId, claims)
                    }
                }
                updateWithHandoff(gameId, afterHandoff = deliver) { currentGame ->
                    if (currentGame == null) return@updateWithHandoff Planned(game = null, result = emptyList(), index = timers - timedOut.keys)
                    // 載入前建立的計時器不屬於目前的狀態，直接丟棄，也不認領它們的逾時。
                    val generation = gameRepository.loadGeneration()
                    if (timers.values.any { it.loadGeneration != generation }) {
                        return@updateWithHandoff Planned(
                            game = currentGame,
                            result = emptyList(),
                            index = timers.filterValues { it.loadGeneration == generation },
                        )
                    }
                    // 屬於已被取代的場次的計時器不替目前的場次認領逾時。
                    if (timedOut.values.any { it.decision.matchId != currentGame.matchId }) {
                        return@updateWithHandoff Planned(game = currentGame, result = emptyList(), index = null)
                    }
                    if (currentGame.pendingTransition is PendingGameTransition.AwaitContinuationPresentation) {
                        return@updateWithHandoff Planned(game = currentGame, result = emptyList(), index = null)
                    }
                    val targets = authorityResolver.resolve(currentGame)
                    val claimable = timedOut.filter { (playerId, activeTimer) -> targets[playerId] == activeTimer.decision }
                    if (claimable.isEmpty()) return@updateWithHandoff Planned(game = currentGame, result = emptyList(), index = null)
                    val remainingReserveByPlayerId = currentGame.remainingReserveByPlayerId.toMutableMap()
                    claimable.forEach { (playerId, activeTimer) ->
                        // RULE_DECISION 逾時本來就沒有動用共用保留思考時間池（理由同 reconcile），
                        // 不能在這裡清空，否則會誤把玩家在其他階段存下的保留時間也一起歸零。
                        if (activeTimer.decision.phase != PlayerDecisionPhase.RULE_DECISION) {
                            remainingReserveByPlayerId[playerId] = Duration.ZERO
                        }
                    }
                    Planned(
                        game = currentGame.copy(
                            remainingReserveByPlayerId = remainingReserveByPlayerId,
                            forcedAutoPlayPlayerIds = currentGame.forcedAutoPlayPlayerIds + claimable.keys,
                        ),
                        result = claimable.map { (playerId, activeTimer) -> TimedOutPlayerDecision(gameId, playerId, activeTimer.decision.phase) },
                        index = timers - claimable.keys,
                    )
                }
            }
            claimed
        }
    }

    /**
     * 結算目前 session 的所有決策計時器並清除 runtime 索引。逐場各自一筆交易；某一場失敗時例外照常丟出：
     *
     * - 已處理的場次，以及交易已被採用之後才取消或丟錯的那一場，計時器已清除。
     * - 交易沒有被採用的那一場與之後的場次保留計時器，下次呼叫重試。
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
     * 每個計時器的處理：
     *
     * - 寫回已用掉的保留思考時間（[PlayerDecisionPhase.RULE_DECISION] 除外）。
     * - 玩家仍有計時資格、而且仍在做計時器那一個決策時：已逾時就列入強制自動操作，不保存基本思考時間；否則保存剩餘基本思考時間。
     * - 決策已換掉或失去計時資格時只寫回保留思考時間，不列入強制自動操作，也不新增保存。
     * - 對局正在等待續打的和牌呈現時只寫回保留思考時間：等待期間沒有任何玩家的決策，所有保存都清除，到期也不進入強制自動操作。
     * - 已不是玩家目前決策的保存一併清除。
     *
     * @throws IllegalStateException 在命令的寫入範圍內呼叫時。
     */
    suspend fun settleAll() {
        checkOutsideCommand()
        locked {
            val settledAt = clock.now()
            activeTimers.toMap().forEach { (gameId, timers) ->
                updateWithHandoff(gameId) { currentGame ->
                    if (currentGame == null) return@updateWithHandoff Planned(game = null, result = Unit, index = emptyMap())
                    val waiting = currentGame.pendingTransition is PendingGameTransition.AwaitContinuationPresentation
                    val targets = authorityResolver.resolve(currentGame)
                    val remainingReserveByPlayerId = currentGame.remainingReserveByPlayerId.toMutableMap()
                    val saved = currentDecisionsOnly(currentGame).toMutableMap()
                    val exhaustedPlayerIds = mutableSetOf<Uuid>()
                    timers.ofMatch(currentGame, gameRepository.loadGeneration()).forEach { (playerId, activeTimer) ->
                        val status = activeTimer.timer.statusAt(settledAt)
                        // RULE_DECISION 從不動用共用保留思考時間池，理由同 reconcile。
                        if (activeTimer.decision.phase != PlayerDecisionPhase.RULE_DECISION) {
                            remainingReserveByPlayerId[playerId] = status.reserveRemaining
                        }
                        when {
                            // 等待時沒有任何玩家的決策，保存已在上面清除。
                            waiting -> Unit

                            targets[playerId] != activeTimer.decision -> Unit

                            // 已耗盡全部思考時間卻還沒被認領的決策，直接比照 claimTimedOutDecisions 進入強制自動操作。
                            status.isTimedOut -> {
                                exhaustedPlayerIds += playerId
                                saved -= playerId
                            }

                            else -> saved[playerId] = InterruptedDecisionBase(activeTimer.decision, status.baseRemaining)
                        }
                    }
                    Planned(
                        game = currentGame.copy(
                            remainingReserveByPlayerId = remainingReserveByPlayerId,
                            forcedAutoPlayPlayerIds = currentGame.forcedAutoPlayPlayerIds + exhaustedPlayerIds,
                            interruptedBaseByPlayerId = saved,
                        ),
                        result = Unit,
                        index = emptyMap(),
                    )
                }
            }
        }
    }

    /**
     * 清除目前 session 的所有 runtime timer，不修改已保存的權威遊戲狀態。
     *
     * @throws IllegalStateException 在命令的寫入範圍內呼叫時。
     */
    suspend fun clearAll() {
        checkOutsideCommand()
        locked {
            activeTimers.clear()
            nextVersion = 1L
            mutableSamples.value = DecisionTimerSamples(clearGeneration = mutableSamples.value.clearGeneration + 1, venues = emptyMap(), removedVersions = emptyMap(), absentVersion = 0L)
        }
    }

    /**
     * 確認不在命令的寫入範圍內：計時寫入的回執不得算成命令的寫入。
     *
     * @throws IllegalStateException 協程情境有 [CommandWriteGuard] 時。
     */
    private suspend fun checkOutsideCommand() {
        check(currentCoroutineContext()[CommandWriteGuard] == null) { "Decision timers must not be written inside a command" }
    }

    /**
     * 以一筆交易寫入 [gameId]，交易被採用或確認不需寫入時換上 [block] 算好的計時器。須在持有 [mutex] 時呼叫。
     *
     * - 收到這筆交易的回執，或交易正常返回（含沒有改變對局）時視為成功；交易被拒或 [block] 丟錯時不換。
     * - 成功後即使返回之前被取消或丟出延後的錯誤，也在 `finally` 換上，舊的計時器不會留下來被重複結算。
     * - 換上之後把結果交給 [afterHandoff]。
     *
     * @param T 交易的結果型別。
     * @param gameId 場地。
     * @param afterHandoff 換上之後同步執行的動作。須快、不可掛起、不得丟錯。
     * @param block 由交易讀到的對局算出要寫入的對局、結果與之後的計時器。
     * @return 交易的結果。
     */
    private suspend fun <T> updateWithHandoff(gameId: Uuid, afterHandoff: (T) -> Unit = {}, block: (Game?) -> Planned<T>): T {
        var planned: Planned<T>? = null
        var adopted = false
        try {
            return collectingCommitReceipts(onReceipt = { receipt -> if (receipt.venueId == gameId) adopted = true }) {
                gameRepository.updateGame(gameId) { currentGame ->
                    val next = block(currentGame)
                    planned = next
                    next.game to next.result
                }.also { adopted = true }
            }
        } finally {
            val handedOff = planned
            if (adopted && handedOff != null) {
                handedOff.index?.let { index -> replaceTimers(gameId, index, venueHasGame = handedOff.game != null) }
                afterHandoff(handedOff.result)
            }
        }
    }

    /**
     * 只留下仍是玩家目前決策（不看計時資格）的保存。
     *
     * @param game 交易讀到的對局。
     * @return 仍可能接續的保存。
     */
    private fun currentDecisionsOnly(game: Game): Map<Uuid, InterruptedDecisionBase> = game.interruptedBaseByPlayerId.filter { (playerId, saved) ->
        authorityResolver.currentDecision(game, playerId) == saved.decision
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
            phase = activeTimer.decision.phase,
            time = status,
        )
    }

    /**
     * 只留下屬於 [game] 這一場的計時器。場地換成另一場之後，舊場次的計時器不結算到新的一場，也不沿用。
     *
     * @param game 交易讀到的對局。
     * @param generation 交易讀到的載入代數。
     * @return 同一場、同一代數的計時器。
     */
    private fun Map<Uuid, ActiveDecisionTimer>.ofMatch(game: Game, generation: Long): Map<Uuid, ActiveDecisionTimer> = filterValues {
        it.decision.matchId == game.matchId && it.loadGeneration == generation
    }

    /**
     * 換上場地的計時器並發布樣本。須在持有 [mutex] 時呼叫。內容與目前相同時不改變樣本。
     *
     * @param gameId 場地。
     * @param timers 之後的計時器。空 map 代表移除這一場的計時器。
     * @param venueHasGame 場地之後是否仍有對局，見 [DecisionTimerSamples.removedVersions]。
     */
    private fun replaceTimers(gameId: Uuid, timers: Map<Uuid, ActiveDecisionTimer>, venueHasGame: Boolean) {
        if (timers.isEmpty()) activeTimers.remove(gameId) else activeTimers[gameId] = timers
        val sample = mutableSamples.value
        val published = sample.venues[gameId]
        if (timers.isEmpty()) {
            when {
                venueHasGame && published != null ->
                    mutableSamples.value = sample.copy(venues = sample.venues - gameId, removedVersions = sample.removedVersions + (gameId to nextVersion++))

                !venueHasGame && (published != null || gameId in sample.removedVersions) ->
                    mutableSamples.value = sample.copy(
                        venues = sample.venues - gameId,
                        removedVersions = sample.removedVersions - gameId,
                        absentVersion = nextVersion++,
                    )
            }
            return
        }
        if (published != null && published.timers == timers) return
        mutableSamples.value = sample.copy(
            venues = sample.venues + (gameId to VenueDecisionTimers(version = nextVersion++, timers = timers)),
            removedVersions = sample.removedVersions - gameId,
        )
    }

    /**
     * 一筆計時交易算好的結果。
     *
     * @param T 交易的結果型別。
     * @property game 要寫入的對局。
     * @property result 交易的結果。
     * @property index 交易成功後的計時器。空 map 代表移除這一場的計時器；null 代表維持原樣。
     */
    private class Planned<T>(val game: Game?, val result: T, val index: Map<Uuid, ActiveDecisionTimer>?)

    /**
     * 確認沒有持有場地寫入後取得 [mutex] 執行 [block]，見 [requireNoHeldVenueWrite]。
     *
     * @param T [block] 的結果型別。
     * @param block 持有鎖時執行的動作。
     * @return [block] 的結果。
     */
    private suspend inline fun <T> locked(block: () -> T): T {
        requireNoHeldVenueWrite()
        return mutex.withLock(action = block)
    }
}
