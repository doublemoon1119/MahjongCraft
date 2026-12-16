package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.ExhaustedWallRecording
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionCredential
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionRegistration
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionWriteSource
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.currentRoundConclusionClaimScope
import com.doublemoon1119.mahjongcraft.flow.server.game.rulecall.ruleStep
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.result.DepartedMatchListener
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.RawAuthoritativeWrite
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.UnavailableVenueWrite
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteProof
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import com.doublemoon1119.mahjongcraft.logic.component.platform.AuthoritativeComponentValidator
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 透過權威交易讀寫對局，並在對局實際改變時建立本次交易的事實。是否寫入歷史由 [store] 依記錄政策決定。
 *
 * @property store 共用狀態、記錄資格與歷史提交的交易邊界。
 * @property componentValidator 在任何候選桌況寫入前驗證其完整組件。
 */
class GameRepositoryImpl(
    private val store: AuthoritativeStateStore,
    private val componentValidator: AuthoritativeComponentValidator,
) : GameRepository {
    /** 取得場地的寫入。每筆場地寫入在持有中提交，並把證明交給 [store]。 */
    private val access = store.venueWrites

    @RawAuthoritativeWrite
    override suspend fun <T> writeVenue(venueId: Uuid, block: suspend (VenueWriteProof) -> T): T = access.write(venueId, block)

    override fun addDepartedMatchListener(listener: DepartedMatchListener) = store.addDepartedMatchListener(listener)

    override suspend fun getGame(gameId: Uuid) = store.getGame(gameId)

    /**
     * 同一刻讀取場地的完整權威對局與它的版本，見 [getGameVersioned]。
     *
     * @param gameId 場地。
     * @return 對局與版本。
     */
    internal suspend fun readVersioned(gameId: Uuid): VersionedGame = store.getGameVersioned(gameId)

    /**
     * 同一刻讀取場地的權威對局，作為之後條件式操作的讀取點，見 [GameReading]。
     *
     * @param gameId 場地。
     * @return 讀取點。場地沒有對局時為 null。
     */
    suspend fun readGame(gameId: Uuid): GameReading? = readVersioned(gameId).let { read -> read.game?.let { GameReading(it, read.version) } }

    override suspend fun getAllGameIds(): Set<Uuid> = store.snapshot().games.keys

    override fun loadGeneration(): Long = store.published.value.loadGeneration

    override suspend fun getTableState(gameId: Uuid): TableState? = store.getGame(gameId)?.tableState

    @RawAuthoritativeWrite
    override suspend fun setTableState(state: TableState, held: VenueWriteProof?) = access.write(state.id, held) { proof ->
        expectedWrite(expectedGameScopeFor(state.id)) {
            holdingWhenUnavailable { setTableStateWithin(state, proof) }
        }
    }

    /**
     * [setTableState] 的交易。
     *
     * @param state 要寫入的桌況。
     * @param proof 持有中的寫入證明。
     */
    private suspend fun setTableStateWithin(state: TableState, proof: VenueWriteProof) {
        store.updateVersioned { current, versions ->
            checkCommandLatch()
            val input = versions.versioned(current, state.id)
            checkVenueScopes(input)
            expectedGameScopeFor(state.id)?.checkBeforeWrite(input)
            val guard = commandWriteGuardFor(state.id)
            guard?.checkBeforeWrite(input.game)
            checkPresentationIdle(state.id, input.game)
            val completed = ruleStep(input) {
                validateComponents(state)
                val replaced = current.games[state.id]?.let { RoundConclusionRegistration.replaceTableState(it, state) } ?: Game(state, GameFlowConfig())
                guard?.complete(input.game, replaced) ?: CompletedCandidate(replaced, onAdopted = null)
            }
            val game = checkNotNull(completed.game)
            AuthoritativeStateUpdate(
                state = current.copy(games = current.games + (state.id to game)),
                result = Unit,
                afterAdopted = completed.onAdopted,
                writeProof = proof,
            )
        }
    }

    @RawAuthoritativeWrite
    override suspend fun removeTableState(gameId: Uuid, held: VenueWriteProof?) = access.write(gameId, held) { proof ->
        expectedWrite(expectedGameScopeFor(gameId)) {
            holdingWhenUnavailable { removeTableStateWithin(gameId, proof) }
        }
    }

    /**
     * [removeTableState] 的交易。
     *
     * @param gameId 要移除的場地。
     * @param proof 持有中的寫入證明。
     */
    private suspend fun removeTableStateWithin(gameId: Uuid, proof: VenueWriteProof) {
        store.updateVersioned { state, versions ->
            checkCommandLatch()
            checkVenueScopes(versions.versioned(state, gameId))
            expectedGameScopeFor(gameId)?.checkBeforeWrite(versions.versioned(state, gameId))
            commandWriteGuardFor(gameId)?.checkBeforeWrite(state.games[gameId])
            checkPresentationIdle(gameId, state.games[gameId])
            AuthoritativeStateUpdate(state.copy(games = state.games - gameId), Unit, writeProof = proof)
        }
    }

    /**
     * 執行一筆受 [scope] 限制的寫入，正常完成時告訴 [scope]，見 [ExpectedGameScope.onWriteCompleted]。
     *
     * @param T 寫入的結果型別。
     * @param scope 限制這筆寫入的範圍。沒有時為 null。
     * @param write 寫入。
     * @return [write] 的結果。
     */
    private inline fun <T> expectedWrite(scope: ExpectedGameScope?, write: () -> T): T = write().also { scope?.onWriteCompleted() }

    @RawAuthoritativeWrite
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
    ): ConcludingWrite<T> = access.write(gameId, held) { proof ->
        val claimScope = currentRoundConclusionClaimScope(gameId)
        var credential: RoundConclusionCredential? = null
        var written: Game? = null
        val matchRecordingBlock: suspend (Game?) -> Pair<Game?, T> = { current ->
            block(current).also { (next, _) -> written = next ?: current }
        }
        val result = updateRegistered(gameId, history, source, afterReleased, afterUnchanged, exhaustedWall, proof, unavailableWrite, matchRecordingBlock) { registered ->
            {
                credential = registered
                claimScope?.accept(registered)
            }
        }
        ConcludingWrite(result, credential, written?.matchId, written?.openingGeneration)
    }

    /**
     * [updateGameConcluding] 的交易本體。
     *
     * @param T 呼叫端自訂的回傳型別。
     * @param gameId 欲更新的遊戲。
     * @param history 建立事實。
     * @param source 這筆寫入的來源，決定登記時的摘要檢查。
     * @param afterReleased 寫入採用時取得鎖釋放後執行的動作，見 [GameRepository.updateGame]。
     * @param afterUnchanged 寫入沒有改變狀態時取得鎖釋放後執行的動作，見 [GameRepository.updateGameConcluding]。
     * @param exhaustedWall 取出 [block] 回報的牌山已摸完，見 [GameRepository.updateGameConcluding]。
     * @param proof 持有中的寫入證明。
     * @param unavailableWrite 場地不可用時仍可寫入的操作，見 [GameRepository.updateGame]。
     * @param block 計算候選。
     * @param onAdopted 寫入新掛上帶實例的待完成流程時，以憑據與交易讀到的桌況取得採用後在交易鎖內執行的動作。
     * @return [block] 的結果。
     */
    private suspend fun <T> updateRegistered(
        gameId: Uuid,
        history: (Game?, Game?, T) -> List<HistoryEventDraft>,
        source: RoundConclusionWriteSource,
        afterReleased: (Game?, T) -> (() -> Unit)?,
        afterUnchanged: (Game?, T) -> (() -> Unit)?,
        exhaustedWall: (T) -> GameError.WallExhausted?,
        proof: VenueWriteProof,
        unavailableWrite: UnavailableVenueWrite?,
        block: suspend (Game?) -> Pair<Game?, T>,
        onAdopted: (RoundConclusionCredential) -> () -> Unit,
    ): T = expectedWrite(expectedGameScopeFor(gameId)) {
        holdingWhenUnavailable { updateRegisteredWithin(gameId, history, source, afterReleased, afterUnchanged, exhaustedWall, proof, unavailableWrite, block, onAdopted) }
    }

    /**
     * [updateRegistered] 的交易。參數與結果見 [updateRegistered]。
     *
     * @param T 呼叫端自訂的回傳型別。
     * @param gameId 欲更新的遊戲。
     * @param history 建立事實。
     * @param source 這筆寫入的來源。
     * @param afterReleased 寫入採用時取得鎖釋放後執行的動作。
     * @param afterUnchanged 寫入沒有改變狀態時取得鎖釋放後執行的動作。
     * @param exhaustedWall 取出 [block] 回報的牌山已摸完。
     * @param proof 持有中的寫入證明。
     * @param unavailableWrite 場地不可用時仍可寫入的操作。
     * @param block 計算候選。
     * @param onAdopted 採用後在交易鎖內執行的動作。
     * @return [block] 的結果。
     */
    private suspend fun <T> updateRegisteredWithin(
        gameId: Uuid,
        history: (Game?, Game?, T) -> List<HistoryEventDraft>,
        source: RoundConclusionWriteSource,
        afterReleased: (Game?, T) -> (() -> Unit)?,
        afterUnchanged: (Game?, T) -> (() -> Unit)?,
        exhaustedWall: (T) -> GameError.WallExhausted?,
        proof: VenueWriteProof,
        unavailableWrite: UnavailableVenueWrite?,
        block: suspend (Game?) -> Pair<Game?, T>,
        onAdopted: (RoundConclusionCredential) -> () -> Unit,
    ): T = store.updateVersioned { state, versions ->
        checkCommandLatch()
        val input = versions.versioned(state, gameId)
        val previous = input.game
        checkVenueScopes(input)
        expectedGameScopeFor(gameId)?.checkBeforeWrite(input)
        val guard = commandWriteGuardFor(gameId)
        guard?.checkBeforeWrite(previous)
        checkPresentationIdle(gameId, previous)
        // 守門之後才是規則：候選計算、本局收尾登記與組件驗證的失敗附上交易讀到的對局與版本。
        val (computed, adoption) = ruleStep(input) {
            val (proposed, result) = block(previous)
            // 決策修訂由權威狀態指定，候選只差這個值時視為沒有改變。
            val normalized = if (proposed != null && previous != null && proposed.decisionRevision != previous.decisionRevision) {
                proposed.copy(decisionRevision = previous.decisionRevision)
            } else {
                proposed
            }
            // 只記錄牌山已摸完的寫入不採用命令的決策，不套用完成標記。
            val recorded = ExhaustedWallRecording.recorded(previous, normalized, exhaustedWall(result))
            val completed = when {
                recorded != null -> CompletedCandidate(recorded, onAdopted = null)
                else -> guard?.complete(previous, normalized) ?: CompletedCandidate(normalized, onAdopted = null)
            }
            val unregistered = completed.game
            val registration = when {
                // 有記錄時交易讀到的對局一定存在。
                recorded != null -> RoundConclusionRegistration.registerExhaustedWall(checkNotNull(previous), recorded, input.version.loadGeneration)
                unregistered != previous -> RoundConclusionRegistration.register(previous, unregistered, input.version.loadGeneration, source)
                else -> null
            }
            val next = registration?.game ?: unregistered
            if (next != previous && next != null) validateComponents(next.tableState)
            Triple(next, result, recorded != null) to (registration to completed.onAdopted)
        }
        val (next, result, recordsExhaustedWall) = computed
        val (registration, completionAdopted) = adoption
        val registrationAdopted = registration?.credential?.let(onAdopted)
        val games = when {
            next == null -> state.games - gameId
            else -> state.games + (gameId to next)
        }
        val recording = if ((next ?: previous) != null && next != previous) {
            runCatching { history(previous, next, result) }
        } else {
            Result.success(emptyList())
        }
        val drafts = recording.getOrDefault(emptyList())
        AuthoritativeStateUpdate(
            state = state.copy(games = games),
            result = result,
            historyDraftsByVenueId = if (drafts.isEmpty()) emptyMap() else mapOf(gameId to drafts),
            historyRecordingFailures = recording.exceptionOrNull()?.let { mapOf(gameId to it) }.orEmpty(),
            afterAdopted = afterAdoptedOf(completionAdopted, registrationAdopted),
            afterReleased = { adopted -> afterReleased(adopted.games[gameId], result) },
            afterUnchanged = { current -> afterUnchanged(current.games[gameId], result) },
            exhaustedWallVenueIds = if (recordsExhaustedWall) setOf(gameId) else emptySet(),
            writeProof = proof,
            unavailableVenueWrite = unavailableWrite,
        )
    }

    @RawAuthoritativeWrite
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
        held = held,
    ) { currentGame ->
        val (nextTableState, result) = block(currentGame?.tableState)
        val nextGame = when {
            nextTableState == null -> null
            currentGame == null -> Game(nextTableState, GameFlowConfig())
            else -> currentGame.copy(tableState = nextTableState)
        }
        nextGame to result
    }

    /**
     * 將候選桌況的組件驗證失敗回報為規則契約錯誤，不提交部分資料。
     *
     * @param state 欲寫入的完整桌況。
     */
    private fun validateComponents(state: TableState) {
        try {
            componentValidator.validate(state)
        } catch (failure: IllegalArgumentException) {
            throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.RULE_EXECUTION_FAILED,
                diagnostic = "Invalid authoritative components for game ${state.id}: ${failure.message}",
                cause = failure,
            )
        }
    }

    @RawAuthoritativeWrite
    override suspend fun <T> withExpectedGame(gameId: Uuid, expectedGame: Game, command: suspend () -> T): ExpectedGameResult<T> = runWithExpectation(
        gameId = gameId,
        expectation = GameExpectation.SameGame(expectedGame),
        stillMatches = { getGame(gameId) == expectedGame },
        command = command,
    )

    /**
     * 同 [VersionedGameReader.withExpectedDecision]。
     *
     * @param T [command] 的回傳型別。
     * @param reading 決策時的讀取點。
     * @param command 至多寫入這一局一次的命令。
     * @return [command] 的結果，或過期。
     */
    internal suspend fun <T> withExpectedDecisionOf(reading: GameReading, command: suspend () -> T): ExpectedGameResult<T> = runWithExpectation(
        gameId = reading.game.id,
        expectation = GameExpectation.SameDecision(reading),
        stillMatches = { GameExpectation.SameDecision(reading).matches(readVersioned(reading.game.id)) },
        command = command,
    )
}

/**
 * 依序執行 [actions] 中不為 null 的採用後動作。
 *
 * @param actions 採用後動作。
 * @return 合併後的動作；全部為 null 時為 null。
 */
private fun afterAdoptedOf(vararg actions: (() -> Unit)?): (() -> Unit)? {
    val present = actions.filterNotNull()
    return if (present.isEmpty()) null else ({ present.forEach { it() } })
}
