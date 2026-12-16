package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.ExhaustedWallRecording
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionRegistration
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionWriteSource
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.currentRoundConclusionClaimScope
import com.doublemoon1119.mahjongcraft.flow.server.game.rulecall.ruleStep
import com.doublemoon1119.mahjongcraft.flow.server.state.CommitFailureDeferral
import com.doublemoon1119.mahjongcraft.flow.server.state.assignGameIdentity
import com.doublemoon1119.mahjongcraft.flow.server.state.result.DepartedMatch
import com.doublemoon1119.mahjongcraft.flow.server.state.result.DepartedMatchListener
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.CommitReceiptSink
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.UnavailableVenueWrite
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueCommitReceipt
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueGameVersion
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteKind
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteLease
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteProof
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.requireNoHeldVenueWrite
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.uuid.Uuid

/**
 * 供測試使用的 [GameRepository] 簡易實作。
 *
 * 權威寫入與正式實作一樣遵守 [GameRepository.withExpectedGame] 的範圍，以 [RoundConclusionRegistration] 登記本局收尾的待完成流程，
 * 並與正式 store 一樣以 [assignGameIdentity] 指定對局身分、拒絕重用已離開的場次。[setGame] 與 [removeGame] 是測試直接設定狀態用，
 * 不受範圍限制，不指定身分，也不檢查或登記場次。
 * 對局版本與交易回執比照正式 store：對局實際改變時換新版本，權威寫入把回執交給協程情境的 [CommitReceiptSink]，[setGame] 只換版本。
 * 修改區塊、收尾登記與桌況替換和正式實作一樣附上規則失敗的依據。
 * 命令的完成標記也和正式實作一樣，在決策修訂還原之後、收尾登記之前套用，提交後才算已套用，見 [CommandWriteGuard.complete]。
 * 權威寫入讓場次離開場地時，比照正式 store 通知 [addDepartedMatchListener] 登記的接收者；[setGame] 與 [removeGame] 不通知。
 * [writeVenue] 依場地依序執行；其他寫入沒有鎖定或並行交易隔離，僅適用於由測試控制呼叫順序的情境。
 */
internal class FakeGameRepository :
    GameRepository,
    VersionedGameReader {
    /** 依遊戲識別碼保存測試狀態。不提供並行存取保護。 */
    private val games = mutableMapOf<Uuid, Game>()

    /** 比照正式 store 的載入代數，[reload] 時加一；版本與憑據都帶它。測試也可直接改寫。 */
    var currentLoadGeneration = 0L

    override fun loadGeneration(): Long = currentLoadGeneration

    /** 依場地排序 [writeVenue] 的鎖。 */
    private val venueWriteLocks = mutableMapOf<Uuid, Mutex>()

    /** [writeVenue] 的累計次數。 */
    var venueWriteCount: Int = 0
        private set

    /** 離開場地的場次的接收者。 */
    private val departedMatchListeners = mutableListOf<DepartedMatchListener>()

    override fun addDepartedMatchListener(listener: DepartedMatchListener) {
        departedMatchListeners += listener
    }

    override suspend fun <T> writeVenue(venueId: Uuid, block: suspend (VenueWriteProof) -> T): T {
        // 比照正式的場地寫入：已持有場地寫入時不得再取得。
        requireNoHeldVenueWrite()
        venueWriteCount++
        return venueWriteLocks.getOrPut(venueId) { Mutex() }.withLock { block(VenueWriteProof(VenueWriteLease(), venueId)) }
    }

    /** 依場地保存的版本序號。 */
    private val versions = mutableMapOf<Uuid, Long>()

    /** 權威寫入讓它離開的場次，比照正式 store 不得再出現。[setGame] 與 [removeGame] 不檢查也不登記。 */
    private val retiredMatchIds = mutableSetOf<Uuid>()

    /** 權威寫入（[updateGame]、[update]、[setTableState]、[removeTableState]）的累計次數。[setGame] 不計入。 */
    var writeCount: Int = 0
        private set

    /** 測試中由交易 callback 產生的歷史草稿。 */
    val historyDrafts: MutableList<HistoryEventDraft> = mutableListOf()

    /** 比照正式 store，每筆有事實的交易提交的前後對局與事實。 */
    val committedFacts: MutableList<CommittedGameFacts> = mutableListOf()

    /**
     * 下一筆有事實的交易提交後，模擬提交通知接收者丟出的不可隔離錯誤。丟出一次後清除。
     *
     * 與權威狀態儲存相同：協程情境中有 [CommitFailureDeferral] 時記下錯誤、照常回傳，沒有時立刻丟出。
     */
    var committedFactsFailure: Throwable? = null

    /** 累計 [getGame] 被呼叫的次數，供驗證某段流程不讀權威狀態。 */
    var getGameCallCount: Int = 0
        private set

    /** 每次 [getGame] 讀到結果後執行，供測試在兩次讀取之間插入其他寫入。 */
    var afterGetGame: (suspend () -> Unit)? = null

    /** 每筆權威寫入（[updateGame]、[update]、[setTableState]、[removeTableState]）開始時、讀取對局之前執行，供測試在寫入之前插入其他寫入。 */
    var beforeWrite: (suspend () -> Unit)? = null

    /** 比照正式 store 回報而不往外丟的 `afterReleased` 動作失敗（包括取消），依發生順序排列。 */
    val afterReleasedFailures: MutableList<Exception> = mutableListOf()

    /** [updateGameConcluding] 的交易是否正在進行（讀到寫入前的對局之後、寫入完成之前）。交易內的回呼不能插入其他寫入。 */
    var isWriting: Boolean = false
        private set

    /** 每次 [updateGame] 寫入後執行，供測試在寫入完成、命令返回前插入其他寫入。 */
    var afterUpdateGame: (suspend () -> Unit)? = null

    /** 和 [getGame] 一樣計入讀取次數並觸發 [afterGetGame]。 */
    override suspend fun getGameVersioned(gameId: Uuid): VersionedGame {
        getGameCallCount++
        val read = versionedNow(gameId)
        afterGetGame?.invoke()
        return read
    }

    /**
     * 寫入內部使用的版本讀取，不計次數也不觸發 [afterGetGame]。
     *
     * @param gameId 場地。
     * @return 對局與版本。
     */
    private fun versionedNow(gameId: Uuid): VersionedGame = VersionedGame(games[gameId], versionOf(gameId))

    /**
     * 場地目前的版本。
     *
     * @param gameId 場地。
     * @return 版本。
     */
    private fun versionOf(gameId: Uuid): VenueGameVersion = VenueGameVersion(store = this, epoch = currentLoadGeneration, venueId = gameId, value = versions[gameId] ?: 0)

    /**
     * 比照正式 store 以同樣內容重新載入：對局不變，之前配發的版本全部失效，已離開的場次可以再出現。
     */
    fun reload() {
        currentLoadGeneration++
        versions.clear()
        retiredMatchIds.clear()
    }

    /**
     * 寫入或移除場地的對局。對局實際改變時換新版本，[receipt] 為 true 時把回執交給協程情境的 [CommitReceiptSink]。
     *
     * @param gameId 場地。
     * @param next 新的對局。null 代表移除。
     * @param receipt 是否交出回執。
     * @param kind 回執的寫入種類。
     */
    private suspend fun put(gameId: Uuid, next: Game?, receipt: Boolean = true, kind: VenueWriteKind = VenueWriteKind.REGULAR) {
        val previous = games[gameId]
        if (next != null && previous?.matchId != next.matchId) {
            check(next.matchId !in retiredMatchIds && games.none { (id, game) -> id != gameId && game.matchId == next.matchId }) { "Match ${next.matchId} was already used" }
        }
        if (next == null) games.remove(gameId) else games[gameId] = next
        if (previous != null && previous.matchId != next?.matchId) {
            retiredMatchIds += previous.matchId
            val departures = listOf(DepartedMatch(venueId = gameId, matchId = previous.matchId, venueHasGame = next != null))
            departedMatchListeners.forEach { listener -> listener.onDeparted(departures) }
        }
        if (previous == next) return
        val before = versionOf(gameId)
        versions[gameId] = (versions[gameId] ?: 0) + 1
        if (receipt) currentCoroutineContext()[CommitReceiptSink]?.onCommitted(VenueCommitReceipt(gameId, previous, next, before, versionOf(gameId), kind))
    }

    override suspend fun getGame(gameId: Uuid): Game? {
        getGameCallCount++
        val game = games[gameId]
        afterGetGame?.invoke()
        return game
    }

    /**
     * 不經 [getGame] 直接查看目前的遊戲，不計次數也不觸發 [afterGetGame]。
     *
     * @param gameId 遊戲識別碼。
     * @return 目前的遊戲。
     */
    fun peekGame(gameId: Uuid): Game? = games[gameId]

    /** 每次 [getAllGameIds] 列出對局之後、回傳之前執行，供測試在列出之後插入其他寫入。 */
    var afterGetAllGameIds: (suspend () -> Unit)? = null

    override suspend fun getAllGameIds(): Set<Uuid> = games.keys.toSet().also { afterGetAllGameIds?.invoke() }

    /**
     * 直接寫入包含流程設定的 [Game]，不計入權威寫入次數。
     *
     * @param game 要建立或取代的測試遊戲。
     */
    fun setGame(game: Game) {
        if (games[game.id] != game) versions[game.id] = (versions[game.id] ?: 0) + 1
        games[game.id] = game
    }

    /**
     * 直接移除場地的對局，不計入權威寫入次數，也不交出回執。
     *
     * @param gameId 場地。
     */
    fun removeGame(gameId: Uuid) {
        if (games.remove(gameId) != null) versions[gameId] = (versions[gameId] ?: 0) + 1
    }

    /** 累計 [getTableState] 被呼叫的次數，供驗證迴圈是否提前跳出（而非跑到迭代上限）等測試使用。 */
    var getTableStateCallCount: Int = 0
        private set

    override suspend fun getTableState(gameId: Uuid): TableState? {
        getTableStateCallCount++
        return games[gameId]?.tableState
    }
    override suspend fun setTableState(state: TableState, held: VenueWriteProof?) {
        writeTableState(state, aiPlayerStrategyKeys = null)
    }

    /**
     * 在同一次權威寫入中寫入桌況並設定 AI 座位。
     *
     * @param state 要寫入的桌況。
     * @param aiPlayerStrategyKeys AI 玩家識別碼與策略識別碼的對照。
     */
    suspend fun setTableState(state: TableState, aiPlayerStrategyKeys: Map<Uuid, String>) {
        writeTableState(state, aiPlayerStrategyKeys)
    }

    /**
     * 寫入桌況，並視需要一併改寫 AI 座位。
     *
     * @param state 要寫入的桌況。
     * @param aiPlayerStrategyKeys 要設定的 AI 座位。為 null 時保留原值。
     */
    private suspend fun writeTableState(state: TableState, aiPlayerStrategyKeys: Map<Uuid, String>?) {
        beforeWrite?.invoke()
        checkCommandLatch()
        val previous = games[state.id]
        checkVenueScopes(versionedNow(state.id))
        val scope = expectedGameScopeFor(state.id)
        scope?.checkBeforeWrite(versionedNow(state.id))
        val guard = commandWriteGuardFor(state.id)
        guard?.checkBeforeWrite(previous)
        checkPresentationIdle(state.id, previous)
        writeCount++
        val completed = ruleStep(versionedNow(state.id)) {
            val written = previous?.let { RoundConclusionRegistration.replaceTableState(it, state) } ?: Game(state, GameFlowConfig(), matchSeed = testMatchSeed(0))
            val candidate = aiPlayerStrategyKeys?.let { written.copy(aiPlayerStrategyKeys = it) } ?: written
            guard?.complete(previous, candidate) ?: CompletedCandidate(candidate, onAdopted = null)
        }
        val next = assignGameIdentity(previous, checkNotNull(completed.game))
        put(state.id, next)
        if (next != previous) completed.onAdopted?.invoke()
        scope?.onWriteCompleted()
    }
    override suspend fun removeTableState(gameId: Uuid, held: VenueWriteProof?) {
        beforeWrite?.invoke()
        checkCommandLatch()
        checkVenueScopes(versionedNow(gameId))
        val scope = expectedGameScopeFor(gameId)
        scope?.checkBeforeWrite(versionedNow(gameId))
        commandWriteGuardFor(gameId)?.checkBeforeWrite(games[gameId])
        checkPresentationIdle(gameId, games[gameId])
        writeCount++
        put(gameId, null)
        scope?.onWriteCompleted()
    }
    override suspend fun <T> updateGameConcluding(
        gameId: Uuid,
        history: (Game?, Game?, T) -> List<HistoryEventDraft>,
        source: RoundConclusionWriteSource,
        afterReleased: (Game?, T) -> (() -> Unit)?,
        afterUnchanged: (Game?, T) -> (() -> Unit)?,
        exhaustedWall: (T) -> GameError.WallExhausted?,
        held: VenueWriteProof?,
        unavailableWrite: UnavailableVenueWrite?,
        block: suspend (Game?) -> Pair<Game?, T>,
    ): ConcludingWrite<T> {
        beforeWrite?.invoke()
        isWriting = true
        val previous = games[gameId]
        val (scope, written) = try {
            writeGameConcluding(gameId, history, source, exhaustedWall, block)
        } finally {
            isWriting = false
        }
        val next = games[gameId]
        try {
            if (next != previous) afterReleased(next, written.result)?.invoke() else afterUnchanged(next, written.result)?.invoke()
        } catch (failure: Exception) {
            afterReleasedFailures += failure
        }
        scope?.onWriteCompleted()
        afterUpdateGame?.invoke()
        return written
    }

    /**
     * [updateGameConcluding] 的交易本體。
     *
     * @param T 呼叫端自訂的回傳型別。
     * @param gameId 欲更新的遊戲。
     * @param history 同 [updateGameConcluding]。
     * @param source 同 [updateGameConcluding]。
     * @param exhaustedWall 同 [updateGameConcluding]。
     * @param block 同 [updateGameConcluding]。
     * @return 這筆寫入的條件範圍與結果。
     */
    private suspend fun <T> writeGameConcluding(
        gameId: Uuid,
        history: (Game?, Game?, T) -> List<HistoryEventDraft>,
        source: RoundConclusionWriteSource,
        exhaustedWall: (T) -> GameError.WallExhausted?,
        block: suspend (Game?) -> Pair<Game?, T>,
    ): Pair<ExpectedGameScope?, ConcludingWrite<T>> {
        checkCommandLatch()
        var recordsExhaustedWall = false
        val previous = games[gameId]
        checkVenueScopes(versionedNow(gameId))
        val scope = expectedGameScopeFor(gameId)
        scope?.checkBeforeWrite(versionedNow(gameId))
        val guard = commandWriteGuardFor(gameId)
        guard?.checkBeforeWrite(previous)
        checkPresentationIdle(gameId, previous)
        writeCount++
        val (completed, result, registration) = ruleStep(versionedNow(gameId)) {
            val (candidate, result) = block(previous)
            val normalized = if (candidate != null && previous != null && candidate.decisionRevision != previous.decisionRevision) {
                candidate.copy(decisionRevision = previous.decisionRevision)
            } else {
                candidate
            }
            val recorded = ExhaustedWallRecording.recorded(previous, normalized, exhaustedWall(result))
            recordsExhaustedWall = recorded != null
            val completed = when {
                recorded != null -> CompletedCandidate(recorded, onAdopted = null)
                else -> guard?.complete(previous, normalized) ?: CompletedCandidate(normalized, onAdopted = null)
            }
            val unregistered = completed.game
            val registration = when {
                recorded != null -> RoundConclusionRegistration.registerExhaustedWall(checkNotNull(previous), recorded, currentLoadGeneration)
                unregistered != previous -> RoundConclusionRegistration.register(previous, unregistered, currentLoadGeneration, source)
                else -> null
            }
            Triple(completed, result, registration)
        }
        val next = (registration?.game ?: completed.game)?.let { assignGameIdentity(previous, it) }
        put(gameId, next, kind = if (recordsExhaustedWall) VenueWriteKind.EXHAUSTED_WALL else VenueWriteKind.REGULAR)
        if (next != previous) completed.onAdopted?.invoke()
        val credential = registration?.credential
        if (credential != null && previous != null) currentRoundConclusionClaimScope(gameId)?.accept(credential)
        val drafts = if (next != previous) history(previous, next, result) else emptyList()
        historyDrafts += drafts
        if (drafts.isNotEmpty() && (previous != null || next != null)) {
            committedFacts += CommittedGameFacts(gameId, previous, next, drafts)
            committedFactsFailure?.let { failure ->
                committedFactsFailure = null
                currentCoroutineContext()[CommitFailureDeferral]?.record(failure) ?: throw failure
            }
        }
        return scope to ConcludingWrite(
            result = result,
            credential = credential,
            matchId = (next ?: previous)?.matchId,
            openingGeneration = (next ?: previous)?.openingGeneration,
        )
    }

    override suspend fun <T> updateConcluding(
        gameId: Uuid,
        history: (TableState?, TableState?, T) -> List<HistoryEventDraft>,
        afterReleased: (Game?, T) -> (() -> Unit)?,
        afterUnchanged: (Game?, T) -> (() -> Unit)?,
        held: VenueWriteProof?,
        block: suspend (TableState?) -> Pair<TableState?, T>,
    ): ConcludingWrite<T> = updateGameConcluding(
        gameId = gameId,
        history = { previous, next, result -> history(previous?.tableState, next?.tableState, result) },
        afterReleased = afterReleased,
        afterUnchanged = afterUnchanged,
    ) { current ->
        val (nextTableState, result) = block(current?.tableState)
        val nextGame = when {
            nextTableState == null -> null
            current == null -> Game(nextTableState, GameFlowConfig(), matchSeed = testMatchSeed(0))
            else -> current.copy(tableState = nextTableState)
        }
        nextGame to result
    }

    override suspend fun <T> withExpectedGame(gameId: Uuid, expectedGame: Game, command: suspend () -> T): ExpectedGameResult<T> = runWithExpectation(
        gameId = gameId,
        expectation = GameExpectation.SameGame(expectedGame),
        stillMatches = { getGame(gameId) == expectedGame },
        command = command,
    )

    override suspend fun <T> withExpectedDecision(reading: GameReading, command: suspend () -> T): ExpectedGameResult<T> = runWithExpectation(
        gameId = reading.game.id,
        expectation = GameExpectation.SameDecision(reading),
        stillMatches = { GameExpectation.SameDecision(reading).matches(versionedNow(reading.game.id)) },
        command = command,
    )
}
