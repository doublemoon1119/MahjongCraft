package com.doublemoon1119.mahjongcraft.flow.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.InterruptedDecisionBase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.CommandWriteGuard
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.HeldVenueWrite
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VenueWorkSupersededException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.checkVenueScopes
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.getGameVersioned
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.holdingVenue
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedMatch
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.result.DepartedMatch
import com.doublemoon1119.mahjongcraft.flow.server.state.result.DepartedMatchListener
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.UnavailableVenueWrite
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndIncrement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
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
 * - 每筆計時作業持有場地的寫入（見 [GameRepository.writeVenue]）完成讀計時器、取時間、提交與換上，中間不會插入同一個場地的
 *   其他寫入；一個場地卡住時不影響其他場地。全部場地的作業逐場各自取得。
 * - 對局被移除或換成另一場的寫入採用時（見 [DepartedMatchListener]），立即移除離開的場次的計時器，不寫回。
 * - 計時器就存在 [samples] 裡，每次換上都以原子方式合併進樣本，各場地的換上互不覆蓋。內容沒有改變的場地沿用原本的版本；
 *   計時器全部移除的場地從樣本中移除。
 * - 每筆作業記下開始時的清除世代；[clearAll] 之後才完成的作業不換上計時器。
 *
 * @property gameRepository 權威遊戲狀態倉庫。
 * @property authorityResolver 解析目前需要計時的玩家與他們的決策。
 * @property timerFactory 依權威剩餘保留思考時間建立新的決策計時器。
 * @property clock 提供計算與結算使用的單調時間。實作由平台層提供，理由見 [MonotonicClock] KDoc。
 */
@OptIn(ExperimentalAtomicApi::class)
class GameDecisionTimerManager(
    private val gameRepository: GameRepository,
    private val authorityResolver: GameDecisionAuthorityResolver,
    private val timerFactory: PlayerDecisionTimerFactory,
    private val clock: MonotonicClock,
) : DecisionTimerSampleSource {
    /** 下一個配發給場地內容的版本。只增不減。 */
    private val nextVersion = AtomicLong(1L)

    /** 目前發布的計時樣本。 */
    private val mutableSamples = MutableStateFlow(DecisionTimerSamples(clearGeneration = 0L, venues = emptyMap(), removedVersions = emptyMap(), absentVersion = 0L))

    override val samples: StateFlow<DecisionTimerSamples> = mutableSamples.asStateFlow()

    init {
        gameRepository.addDepartedMatchListener(::retireDeparted)
    }

    /**
     * 暫停指定遊戲目前的決策計時器，並將剩餘時間寫回權威狀態。
     *
     * - 寫回所有計時器已用掉的保留思考時間（[PlayerDecisionPhase.RULE_DECISION] 除外）。
     * - 玩家仍在做計時器的那一個決策時（不看計時資格，例如開啟了自動操作），保存剩餘基本思考時間（覆寫），供之後同一個決策
     *   接續一次。決策已換掉的計時器不新增保存。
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
        return locked(gameId) { hold -> pause(hold) }
    }

    /**
     * 在呼叫端已持有的場地寫入內暫停，見 [pause]。
     *
     * @param held 持有中的場地寫入。
     * @return 同 [pause]。
     */
    internal suspend fun pause(held: HeldVenueWrite): Uuid? {
        checkOutsideCommand()
        return pause(heldBy(held))
    }

    /**
     * [pause] 的本體。
     *
     * @param hold 這個作業的持有資料。
     * @return 同 [pause]。
     */
    private suspend fun pause(hold: VenueHold): Uuid? {
        val gameId = hold.held.venueId
        val recordedTimers = hold.snapshot.timersOf(gameId)
        if (recordedTimers.isEmpty()) {
            val read = gameRepository.getGameVersioned(gameId)
            checkVenueScopes(read)
            return read.game?.matchId
        }
        val pausedAt = clock.now()
        return updateWithHandoff(gameId, hold, unavailableWrite = UnavailableVenueWrite.TIMER_WRITEBACK) { currentGame ->
            if (currentGame == null) return@updateWithHandoff Planned(game = null, result = null, index = emptyMap())
            Planned(game = paused(currentGame, recordedTimers, pausedAt), result = currentGame.matchId, index = emptyMap())
        }
    }

    /**
     * 依目前權威遊戲狀態調整決策計時器。
     *
     * - 玩家仍有計時資格、而且仍在做計時器的那一個決策時沿用，不重設基本思考時間。
     * - 決策換掉或失去計時資格時結算，寫回保留思考時間；只是失去計時資格、仍在做同一個決策時（例如開啟自動操作）另外保存剩餘
     *   基本思考時間，恢復資格時接續一次。場地換成另一場時直接丟棄舊場的計時器。
     * - 為目前需要計時、沒有沿用計時器的決策建立新的計時器，取得完整基本思考時間；有同一個決策的保存時改為接續保存的基本思考時間，
     *   並消耗這筆保存。
     * - 已不是玩家目前決策的保存一併清除；玩家只是暫時失去計時資格時保留。
     * - 交易內 [paused] 對交易讀到的對局回答 true 時改為照 [pause] 處理：計時器全部結算並保存，不建立新的計時器。
     *
     * @param gameId 欲調整計時器的遊戲識別碼。
     * @param paused 交易內最後一次確認交易讀到的對局目前須暫停計時，例如呈現剛開始。在 store 的交易臨界區內呼叫，只能讀已發布的
     *   狀態：須快、不可掛起、不得丟錯、不得查詢世界。
     * @return 調整完成後所有目前決策者的權威時間狀態。
     * @throws IllegalStateException 在命令的寫入範圍內呼叫時。
     */
    suspend fun reconcile(gameId: Uuid, paused: (Game) -> Boolean = { false }): Map<Uuid, ActivePlayerDecisionStatus> {
        checkOutsideCommand()
        return locked(gameId) { hold -> reconcile(hold, paused) }
    }

    /**
     * 在呼叫端已持有的場地寫入內校正，見 [reconcile]。
     *
     * @param held 持有中的場地寫入。
     * @param paused 同 [reconcile]。
     * @return 同 [reconcile]。
     */
    internal suspend fun reconcile(held: HeldVenueWrite, paused: (Game) -> Boolean): Map<Uuid, ActivePlayerDecisionStatus> {
        checkOutsideCommand()
        return reconcile(heldBy(held), paused)
    }

    /**
     * [reconcile] 的本體。
     *
     * @param hold 這個作業的持有資料。
     * @param paused 同 [reconcile]。
     * @return 同 [reconcile]。
     */
    private suspend fun reconcile(hold: VenueHold, paused: (Game) -> Boolean): Map<Uuid, ActivePlayerDecisionStatus> {
        val gameId = hold.held.venueId
        val snapshot = hold.snapshot
        val recordedTimers = snapshot.timersOf(gameId)
        val settledAt = clock.now()
        val nextTimers = updateWithHandoff(gameId, hold) { currentGame ->
            if (currentGame == null) return@updateWithHandoff Planned(game = null, result = emptyMap(), index = emptyMap())
            if (paused(currentGame)) {
                // 與 [pause] 相同：沒有計時器時不改變對局。
                val pausedGame = if (recordedTimers.isEmpty()) currentGame else paused(currentGame, recordedTimers, settledAt)
                return@updateWithHandoff Planned(game = pausedGame, result = emptyMap(), index = emptyMap())
            }
            val generation = gameRepository.loadGeneration()
            val previousTimers = recordedTimers.ofMatch(currentGame, generation)
            val targets = authorityResolver.resolve(currentGame)
            val keptTimers = previousTimers.filter { (playerId, activeTimer) -> targets[playerId] == activeTimer.decision }
            val remainingReserveByPlayerId = currentGame.remainingReserveByPlayerId.toMutableMap()
            val saved = currentDecisionsOnly(currentGame).toMutableMap()
            (previousTimers - keptTimers.keys).forEach { (playerId, activeTimer) ->
                val status = activeTimer.timer.statusAt(settledAt)
                if (activeTimer.decision.phase != PlayerDecisionPhase.RULE_DECISION) {
                    remainingReserveByPlayerId[playerId] = status.reserveRemaining
                }
                // 只是暫時失去計時資格、仍在做同一個決策時（例如開啟自動操作）保存，恢復資格時接續。
                if (isCurrentDecision(currentGame, playerId, activeTimer)) {
                    saved[playerId] = InterruptedDecisionBase(activeTimer.decision, status.baseRemaining)
                }
            }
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
        return statusesAt(nextTimers, clock.now())
    }

    /**
     * 丟掉對局已不存在的場地的計時器移除紀錄，見 [DecisionTimerSamples.removedVersions]。經權威寫入移除的對局在採用時已丟掉紀錄
     * （見 [DepartedMatchListener]）；這裡處理對局不經提交通知而消失的情形，例如載入，由定期的全域處理呼叫。丟掉紀錄時 [DecisionTimerSamples.absentVersion] 前進，這些場地的鍵因此仍不會重複。
     *
     * 只丟掉列出對局之前就已存在、之後也沒有改變的紀錄；同一個場地之後重新分配的紀錄保留。不取任何場地鎖。
     */
    suspend fun forgetRemovedVenues() {
        val before = mutableSamples.value.removedVersions
        if (before.isEmpty()) return
        val existing = gameRepository.getAllGameIds()
        val stale = before.filterKeys { it !in existing }
        if (stale.isEmpty()) return
        publish { sample ->
            val kept = sample.removedVersions.filter { (venueId, version) -> stale[venueId] != version }
            if (kept.size == sample.removedVersions.size) null else sample.copy(removedVersions = kept, absentVersion = nextVersion.fetchAndIncrement())
        }
    }

    /**
     * 在同一筆交易內結算並淘汰 [gameId] 目前所有的決策計時，並以 [retire] 改寫對局，讓之後的決策重新計時，例如移除續打等待。
     *
     * - 只在 [retire] 對交易讀到的對局回傳改寫後的對局時處理；回傳 null 時不改變對局與計時器。
     * - 寫回各計時器已用掉的保留思考時間（[PlayerDecisionPhase.RULE_DECISION] 除外，理由同 [reconcile]），
     *   丟棄所有保存的基本思考時間，並移除這一局的計時器。
     * - 之後的第一次 [reconcile] 給有決策權的玩家完整的基本思考時間。
     * - 場地不可用時被拒，不改變對局與計時器。
     *
     * @param gameId 欲淘汰計時的遊戲識別碼。
     * @param history 由改寫前後的對局建立這筆交易的事實。
     * @param afterReleased 寫入採用後，以採用的對局取得在交易鎖釋放後執行的動作，規則見 [GameRepository.updateGame]。
     * @param retire 由交易讀到、已淘汰計時的對局算出要寫入的對局。不處理時為 null。
     * @return 已淘汰時為 true。對局不存在或 [retire] 回傳 null 時為 false。
     * @throws IllegalStateException 在命令的寫入範圍內呼叫時。
     */
    suspend fun retireAll(
        gameId: Uuid,
        history: (before: Game, after: Game) -> List<HistoryEventDraft> = { _, _ -> emptyList() },
        afterReleased: (Game) -> (() -> Unit)? = { null },
        retire: (Game) -> Game?,
    ): Boolean {
        checkOutsideCommand()
        return locked(gameId) { hold ->
            val recordedTimers = hold.snapshot.timersOf(gameId)
            val settledAt = clock.now()
            updateWithHandoff(
                gameId = gameId,
                hold = hold,
                history = { before, after, retired -> if (retired && before != null && after != null) history(before, after) else emptyList() },
                afterReleased = { adopted, retired -> adopted?.takeIf { retired }?.let(afterReleased) },
            ) { currentGame ->
                if (currentGame == null) return@updateWithHandoff Planned(game = null, result = false, index = null)
                val remainingReserveByPlayerId = currentGame.remainingReserveByPlayerId.toMutableMap()
                recordedTimers.ofMatch(currentGame, gameRepository.loadGeneration()).forEach { (playerId, activeTimer) ->
                    if (activeTimer.decision.phase != PlayerDecisionPhase.RULE_DECISION) {
                        remainingReserveByPlayerId[playerId] = activeTimer.timer.statusAt(settledAt).reserveRemaining
                    }
                }
                val retired = retire(currentGame.copy(remainingReserveByPlayerId = remainingReserveByPlayerId, interruptedBaseByPlayerId = emptyMap()))
                    ?: return@updateWithHandoff Planned(game = currentGame, result = false, index = null)
                Planned(game = retired, result = true, index = emptyMap())
            }
        }
    }

    /**
     * 取得指定遊戲目前所有決策者的權威時間狀態。
     *
     * @param gameId 欲查詢的遊戲識別碼。
     * @return 以玩家識別碼索引的時間狀態。尚未建立計時器時為空 map。
     */
    fun getStatuses(gameId: Uuid): Map<Uuid, ActivePlayerDecisionStatus> = statusesAt(mutableSamples.value.timersOf(gameId), clock.now())

    /** 取得目前所有遊戲及決策者的權威時間狀態。 */
    fun getAllStatuses(): Map<Uuid, Map<Uuid, ActivePlayerDecisionStatus>> {
        val venues = mutableSamples.value.venues
        val now = clock.now()
        return venues.mapValues { (_, venue) -> statusesAt(venue.timers, now) }
    }

    /** 目前有計時器的場地。 */
    fun venueIds(): Set<Uuid> = mutableSamples.value.venues.keys

    /**
     * 認領目前所有完整逾時的決策：逐場各自取鎖，以 [claimTimedOutDecisions] 處理每一場。某一場失敗時例外照常丟出，已交出的場次不會再被認領。
     *
     * @param onClaimed 接收一場已採用的認領，規則見 [claimTimedOutDecisions]。
     * @return 本次交出的全部認領。
     * @throws IllegalStateException 在命令的寫入範圍內呼叫時。
     */
    suspend fun claimTimedOutDecisions(onClaimed: (gameId: Uuid, claimed: List<TimedOutPlayerDecision>) -> Unit): List<TimedOutPlayerDecision> {
        checkOutsideCommand()
        return mutableSamples.value.venues.keys.flatMap { gameId -> claimTimedOutDecisions(gameId, onClaimed = onClaimed) }
    }

    /**
     * 認領 [gameId] 目前完整逾時的決策，確保同一次逾時只交出一次。一筆交易。
     *
     * - 只認領玩家仍有計時資格、而且仍在做計時器那一個決策的逾時：同一筆交易耗盡保留思考時間（[PlayerDecisionPhase.RULE_DECISION]
     *   除外）並列入強制自動操作，移除對應的 runtime timer。後續決策由自動操作 driver 直接處理，不再建立新的思考計時器。
     * - 決策已換掉或失去計時資格的逾時計時器不認領，留給下一次 [reconcile] 結算。
     * - 交易讀到的對局正在等待續打的和牌呈現，或計時器屬於已被取代的場次時，不認領，也不改變對局與計時器。
     * - 場地已沒有對局時移除已逾時的計時器，不交出任何認領。
     * - 交易內 [canClaim] 對交易讀到的對局回答 false（例如呈現剛開始或所有真人剛離線）時不認領，也不改變對局與計時器。
     * - 交易被採用（含採用後才取消或丟錯）時，先換上計時器，再把認領交給 [onClaimed]。
     *
     * @param gameId 場地。
     * @param canClaim 交易內最後一次確認交易讀到的對局目前可以認領逾時。在 store 的交易臨界區內呼叫，只能讀已發布的狀態：
     *   須快、不可掛起、不得丟錯、不得查詢世界。
     * @param onClaimed 接收已採用的認領，只在認領不為空時呼叫。在持有這個場地的鎖時同步呼叫，須快、不可掛起、不得丟錯、
     *   不得重入本管理器。
     * @return 這一場交出的認領。
     * @throws IllegalStateException 在命令的寫入範圍內呼叫時。
     */
    suspend fun claimTimedOutDecisions(
        gameId: Uuid,
        canClaim: (Game) -> Boolean = { true },
        onClaimed: (gameId: Uuid, claimed: List<TimedOutPlayerDecision>) -> Unit,
    ): List<TimedOutPlayerDecision> {
        checkOutsideCommand()
        return locked(gameId) { hold ->
            val snapshot = hold.snapshot
            val now = clock.now()
            val claimed = mutableListOf<TimedOutPlayerDecision>()
            val timers = snapshot.timersOf(gameId)
            val timedOut = timers.filterValues { it.timer.statusAt(now).isTimedOut }
            if (timedOut.isEmpty()) return@locked claimed
            val deliver = { claims: List<TimedOutPlayerDecision> ->
                if (claims.isNotEmpty()) {
                    claimed += claims
                    onClaimed(gameId, claims)
                }
            }
            updateWithHandoff(gameId, hold, afterHandoff = deliver) { currentGame ->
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
                if (currentGame.pendingTransition is PendingGameTransition.AwaitContinuationPresentation || !canClaim(currentGame)) {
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
                    result = claimable.map { (playerId, activeTimer) -> TimedOutPlayerDecision(gameId, currentGame.matchId, playerId, activeTimer.decision.phase) },
                    index = timers - claimable.keys,
                )
            }
            claimed
        }
    }

    /**
     * 結算目前 session 的所有決策計時器並清除 runtime 索引。逐場各自取鎖、各自一筆交易，各自有時限：
     *
     * - 一場超過 [perVenueTimeout] 時要求取消，再等它最多 [cancellationGrace]；之後不論結束與否都換下一場，前面的場卡住不擋後面的場。
     * - 沒有在時限內正常完成的場（逾時、被取消或丟錯）列為未結算；逾時的場即使在取消寬限內才完成也算未結算。交易已被採用之後才
     *   取消或丟錯的那一場，計時器已清除；交易沒有被採用的場保留計時器，下次呼叫重試。
     * - 丟錯的場不中斷其他場；全部嘗試完才丟出第一個錯誤，其餘依序為它的 suppressed，這時沒有回傳未結算的場。只收在看到逾時
     *   之前就已結束並丟錯的場的錯誤：看到逾時之後才失敗的場只列為未結算，錯誤不收。
     * - 本身被取消時（包括外層收尾的時限到了），取消仍在進行的那一場並往外傳，不再開始下一場。
     * - 時限使用呼叫端的調度器，每一場的工作在 [venueContext] 上執行。關服時呼叫端的調度器須照現實時間計時、不是負責外層時限的
     *   執行緒；[venueContext] 須是另一組執行緒，卡住執行緒的場才不會讓時限無法接續。
     * - 卡住不放的場被留下後流程照常換下一場，但後面的場仍需要 [venueContext] 有空出的執行緒才能開始。
     *
     * 平台停止 server session 時的順序：
     *
     * 1. 停止新的遊戲命令。呼叫端先停止接受新工作，再用 [AppCoroutineScope.shutdown] 等現有工作自然跑完，
     *    不直接 `cancel()` 還在等鎖或執行到一半的協程。`shutdown` 本身不拒絕新工作，只有它回報工作全部結束時才繼續。
     * 2. 呼叫本方法。每場遊戲各自以一次 repository 交易寫回所有玩家的剩餘保留思考時間。
     * 3. 結束權威寫入：撤銷寫入、拆下存檔接線。
     *
     * 照這個順序，最後使用的保留思考時間才會進入平台已快取的權威存檔快照。
     *
     * 每個計時器的處理：
     *
     * - 寫回已用掉的保留思考時間（[PlayerDecisionPhase.RULE_DECISION] 除外）。
     * - 玩家仍有計時資格、而且仍在做計時器那一個決策時：已逾時就列入強制自動操作，不保存基本思考時間；否則保存剩餘基本思考時間。
     * - 決策已換掉或失去計時資格時只寫回保留思考時間，不列入強制自動操作；只是失去計時資格、仍在做同一個決策時另外保存剩餘基本
     *   思考時間。
     * - 對局正在等待續打的和牌呈現時只寫回保留思考時間：等待期間沒有任何玩家的決策，所有保存都清除，到期也不進入強制自動操作。
     * - 已不是玩家目前決策的保存一併清除。
     *
     * @param perVenueTimeout 每一場的結算時限。
     * @param cancellationGrace 一場逾時取消之後，等它結束的上限。
     * @param venueContext 每一場的工作使用的情境，通常是另一組執行緒的調度器。空情境時沿用呼叫端的調度器。不可含 [Job]：
     *   含的話會取代本方法自己的上層工作，最後的取消就傳不到那一場。
     * @return 未結算的場地；全部結算時為空集合。
     * @throws IllegalStateException 在命令的寫入範圍內呼叫時。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun settleAll(
        perVenueTimeout: Duration = SETTLE_VENUE_TIMEOUT,
        cancellationGrace: Duration = SETTLE_CANCELLATION_GRACE,
        venueContext: CoroutineContext = EmptyCoroutineContext,
    ): Set<Uuid> {
        require(venueContext[Job] == null) { "venueContext must not carry a Job" }
        checkOutsideCommand()
        // 所有場地以同一個時間點結算，前面的場地卡住時不會讓後面的場地多算時間。
        val settledAt = clock.now()
        // 每一場在不隸屬呼叫端的工作中執行，呼叫端才能在時限後放下它，不必等它結束。
        val detached = CoroutineScope(currentCoroutineContext().minusKey(Job) + SupervisorJob())
        val unsettled = mutableSetOf<Uuid>()
        var firstFailure: Throwable? = null
        try {
            mutableSamples.value.venues.keys.forEach { gameId ->
                currentCoroutineContext().ensureActive()
                val settling = detached.async(venueContext) { settleVenue(gameId, settledAt) }
                // 逾時在看到的當下記下：之後在取消寬限內才完成也不算結算。
                val timedOut = withTimeoutOrNull(perVenueTimeout) { settling.join() } == null
                if (timedOut) {
                    settling.cancel()
                    withTimeoutOrNull(cancellationGrace) { settling.join() }
                }
                // 逾時、仍在執行、被取消或丟錯都算未結算；只有丟錯的場留下要丟出的錯誤。
                val failure = if (timedOut || !settling.isCompleted) null else settling.getCompletionExceptionOrNull()
                if (timedOut || !settling.isCompleted || failure != null) unsettled += gameId
                if (failure != null && failure !is CancellationException) {
                    firstFailure?.addSuppressed(failure) ?: run { firstFailure = failure }
                }
            }
        } finally {
            detached.cancel()
        }
        firstFailure?.let { throw it }
        return unsettled
    }

    /**
     * 結算 [gameId] 這一場的計時器，見 [settleAll]。
     *
     * @param gameId 場地。
     * @param settledAt 所有場地共用的結算時間點。
     */
    private suspend fun settleVenue(gameId: Uuid, settledAt: Duration) {
        locked(gameId) { hold ->
            val snapshot = hold.snapshot
            val timers = snapshot.timersOf(gameId)
            if (timers.isEmpty()) return@locked
            updateWithHandoff(gameId, hold) { currentGame ->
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

                        // 只是失去計時資格時保存，理由同 reconcile。
                        targets[playerId] != activeTimer.decision -> if (isCurrentDecision(currentGame, playerId, activeTimer)) {
                            saved[playerId] = InterruptedDecisionBase(activeTimer.decision, status.baseRemaining)
                        }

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

    /**
     * 清除目前 session 的所有 runtime timer，不修改已保存的權威遊戲狀態。不取場地鎖；清除前開始、清除後才完成的作業不換上計時器。
     *
     * @throws IllegalStateException 在命令的寫入範圍內呼叫時。
     */
    suspend fun clearAll() {
        checkOutsideCommand()
        publish { sample -> DecisionTimerSamples(clearGeneration = sample.clearGeneration + 1, venues = emptyMap(), removedVersions = emptyMap(), absentVersion = 0L) }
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
     * 以一筆交易寫入 [gameId]，交易被採用或確認不需寫入時換上 [block] 算好的計時器。須在持有這個場地的寫入（[hold]）時呼叫。
     *
     * - 收到這筆交易的回執，或交易正常返回（含沒有改變對局）時視為成功；交易被拒或 [block] 丟錯時不換。
     * - 成功後即使返回之前被取消或丟出延後的錯誤，也在 `finally` 換上，舊的計時器不會留下來被重複結算。
     * - 換上之後把結果交給 [afterHandoff]。
     *
     * @param T 交易的結果型別。
     * @param gameId 場地。
     * @param hold 持有中的場地寫入。提交交給它的證明；換上時沿用它的樣本的清除世代。
     * @param unavailableWrite 場地不可用時仍可寫入的操作。null 時場地不可用就被拒。
     * @param afterHandoff 換上之後同步執行的動作。須快、不可掛起、不得丟錯。
     * @param history 同 [GameRepository.updateGame]。
     * @param afterReleased 同 [GameRepository.updateGame]。
     * @param block 由交易讀到的對局算出要寫入的對局、結果與之後的計時器。
     * @return 交易的結果。
     */
    private suspend fun <T> updateWithHandoff(
        gameId: Uuid,
        hold: VenueHold,
        unavailableWrite: UnavailableVenueWrite? = null,
        afterHandoff: (T) -> Unit = {},
        history: (Game?, Game?, T) -> List<HistoryEventDraft> = { _, _, _ -> emptyList() },
        afterReleased: (Game?, T) -> (() -> Unit)? = { _, _ -> null },
        block: (Game?) -> Planned<T>,
    ): T {
        var planned: Planned<T>? = null
        return hold.held.updateGame(
            unavailableWrite = unavailableWrite,
            history = history,
            afterReleased = afterReleased,
            onAdopted = {
                planned?.let { handedOff ->
                    handedOff.index?.let { index -> replaceTimers(gameId, hold.snapshot.clearGeneration, index, venueHasGame = handedOff.game != null) }
                    afterHandoff(handedOff.result)
                }
            },
        ) { currentGame ->
            val next = block(currentGame)
            planned = next
            next.game to next.result
        }
    }

    /**
     * 暫停 [game] 上 [recordedTimers] 之中屬於這一場的計時器，規則見 [pause]。
     *
     * @param game 交易讀到的對局。
     * @param recordedTimers 取得場地寫入時記下的計時器。
     * @param pausedAt 結算時間點。
     * @return 寫回保留思考時間並保存基本思考時間之後的對局。
     */
    private fun paused(game: Game, recordedTimers: Map<Uuid, ActiveDecisionTimer>, pausedAt: Duration): Game {
        val remainingReserveByPlayerId = game.remainingReserveByPlayerId.toMutableMap()
        val saved = currentDecisionsOnly(game).toMutableMap()
        recordedTimers.ofMatch(game, gameRepository.loadGeneration()).forEach { (playerId, activeTimer) ->
            val status = activeTimer.timer.statusAt(pausedAt)
            if (activeTimer.decision.phase != PlayerDecisionPhase.RULE_DECISION) {
                remainingReserveByPlayerId[playerId] = status.reserveRemaining
            }
            if (isCurrentDecision(game, playerId, activeTimer)) {
                saved[playerId] = InterruptedDecisionBase(activeTimer.decision, status.baseRemaining)
            }
        }
        return game.copy(remainingReserveByPlayerId = remainingReserveByPlayerId, interruptedBaseByPlayerId = saved)
    }

    /**
     * [playerId] 目前（不看計時資格）是否仍在做 [activeTimer] 的那一個決策。
     *
     * @param game 交易讀到的對局。
     * @param playerId 玩家。
     * @param activeTimer 玩家的計時器。
     * @return 仍是同一個決策時為 true。
     */
    private fun isCurrentDecision(game: Game, playerId: Uuid, activeTimer: ActiveDecisionTimer): Boolean = authorityResolver.currentDecision(game, playerId) == activeTimer.decision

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
     * 換上場地的計時器並以原子方式合併進樣本（見 [withTimers]）。須在持有這個場地的寫入時呼叫。樣本的清除世代已不是
     * [clearGeneration] 時不換上：這筆作業開始之後已清除全部計時器。
     *
     * @param gameId 場地。
     * @param clearGeneration 這筆作業開始時的清除世代。
     * @param timers 之後的計時器。空 map 代表移除這一場的計時器。
     * @param venueHasGame 場地之後是否仍有對局，見 [DecisionTimerSamples.removedVersions]。
     */
    private fun replaceTimers(gameId: Uuid, clearGeneration: Long, timers: Map<Uuid, ActiveDecisionTimer>, venueHasGame: Boolean) {
        publish { sample -> if (sample.clearGeneration != clearGeneration) null else sample.withTimers(gameId, timers, venueHasGame) }
    }

    /**
     * 移除離開場地的場次的計時器，不寫回，以一次原子更新反映整筆交易。見 [DepartedMatchListener]。
     *
     * @param departures 一筆權威交易中離開的場次。
     */
    private fun retireDeparted(departures: List<DepartedMatch>) {
        publish { sample ->
            val next = departures.fold(sample) { current, departure ->
                val remaining = current.timersOf(departure.venueId).filterValues { it.decision.matchId != departure.matchId }
                current.withTimers(departure.venueId, remaining, departure.venueHasGame) ?: current
            }
            next.takeIf { it !== sample }
        }
    }

    /**
     * 換上 [gameId] 的計時器之後的樣本。
     *
     * - 內容與目前相同時為 null。
     * - [timers] 為空時移除這一場的計時器：場地仍有對局時記下移除紀錄，沒有對局時丟掉紀錄並推進 [DecisionTimerSamples.absentVersion]。
     *
     * @param gameId 場地。
     * @param timers 之後的計時器。
     * @param venueHasGame 場地之後是否仍有對局，見 [DecisionTimerSamples.removedVersions]。
     * @return 新的樣本。沒有改變時為 null。
     */
    private fun DecisionTimerSamples.withTimers(gameId: Uuid, timers: Map<Uuid, ActiveDecisionTimer>, venueHasGame: Boolean): DecisionTimerSamples? {
        val published = venues[gameId]
        return when {
            timers.isNotEmpty() -> if (published != null && published.timers == timers) {
                null
            } else {
                copy(
                    venues = venues + (gameId to VenueDecisionTimers(version = nextVersion.fetchAndIncrement(), timers = timers)),
                    removedVersions = removedVersions - gameId,
                )
            }

            venueHasGame && published != null ->
                copy(venues = venues - gameId, removedVersions = removedVersions + (gameId to nextVersion.fetchAndIncrement()))

            !venueHasGame && (published != null || gameId in removedVersions) ->
                copy(venues = venues - gameId, removedVersions = removedVersions - gameId, absentVersion = nextVersion.fetchAndIncrement())

            else -> null
        }
    }

    /**
     * 以 [transform] 原子更新樣本。版本在每次嘗試時才配發，所以發布的版本一定大於先前樣本中的所有版本。
     *
     * @param transform 由目前的樣本算出新的樣本；null 代表不改變。可能重試多次，不得有其他副作用。
     */
    private inline fun publish(transform: (DecisionTimerSamples) -> DecisionTimerSamples?) {
        while (true) {
            val current = mutableSamples.value
            val next = transform(current) ?: return
            if (mutableSamples.compareAndSet(current, next)) return
        }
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
     * 持有一個場地的寫入時取得的資料。
     *
     * @property snapshot 開始這個計時作業時讀到的樣本。
     * @property held 持有中的場地寫入。
     */
    private class VenueHold(val snapshot: DecisionTimerSamples, val held: HeldVenueWrite)

    /**
     * 持有 [gameId] 的寫入（見 [GameRepository.writeVenue]），把取得時的樣本與寫入證明交給 [block]。持有期間同一個場地沒有其他寫入，
     * 所以讀計時器、取時間、提交與換上計時器之間不會插入其他寫入。
     *
     * @param T [block] 的結果型別。
     * @param gameId 場地。
     * @param block 持有寫入時執行的動作。
     * @return [block] 的結果。
     */
    private suspend fun <T> locked(gameId: Uuid, block: suspend (VenueHold) -> T): T = gameRepository.holdingVenue(gameId) { held -> block(heldBy(held)) }

    /**
     * 取得 [gameId] 的寫入一次，持有期間執行 [block]，見 [holdingVenue]。供把其他寫入與計時作業放在同一次持有內的服務使用，
     * 例如 [GameDecisionAvailabilityService]。
     *
     * @param T 結果型別。
     * @param gameId 場地。
     * @param block 持有寫入時執行的作業。
     * @return [block] 的結果。
     * @throws IllegalStateException 在命令的寫入範圍內呼叫時。
     */
    internal suspend fun <T> holdingVenue(gameId: Uuid, block: suspend (HeldVenueWrite) -> T): T {
        checkOutsideCommand()
        return gameRepository.holdingVenue(gameId, block)
    }

    /**
     * 在呼叫端已持有的場地寫入內開始一個計時作業，讀取這時的樣本。
     *
     * @param held 持有中的場地寫入。
     * @return 這個作業的持有資料。
     */
    private fun heldBy(held: HeldVenueWrite): VenueHold = VenueHold(snapshot = mutableSamples.value, held = held)

    /** [settleAll] 的時限所在的伴生物件。 */
    companion object {
        /** [settleAll] 每一場的預設結算時限。正常只是一筆交易。 */
        val SETTLE_VENUE_TIMEOUT: Duration = 1.seconds

        /** [settleAll] 一場逾時取消之後，等它結束的預設上限。 */
        val SETTLE_CANCELLATION_GRACE: Duration = 500.milliseconds
    }
}
