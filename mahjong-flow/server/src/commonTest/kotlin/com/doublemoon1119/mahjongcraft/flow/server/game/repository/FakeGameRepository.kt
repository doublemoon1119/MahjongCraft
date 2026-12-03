package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionRegistration
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionWriteSource
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.currentRoundConclusionClaimScope
import com.doublemoon1119.mahjongcraft.flow.server.state.CommitFailureDeferral
import com.doublemoon1119.mahjongcraft.flow.server.state.assignGameIdentity
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import kotlinx.coroutines.currentCoroutineContext
import kotlin.uuid.Uuid

/**
 * 供測試使用的 [GameRepository] 簡易實作。
 *
 * 權威寫入與正式實作一樣遵守 [GameRepository.withExpectedGame] 的範圍，以 [RoundConclusionRegistration] 登記本局收尾的待完成流程，
 * 並與正式 store 一樣以 [assignGameIdentity] 指定對局身分。[setGame] 是測試直接設定狀態用，不受範圍限制，也不指定身分。
 * 此實作沒有鎖定或並行交易隔離，僅適用於由測試控制呼叫順序的情境。
 */
class FakeGameRepository : GameRepository {
    /** 依遊戲識別碼保存測試狀態。不提供並行存取保護。 */
    private val games = mutableMapOf<Uuid, Game>()

    /** 權威寫入（[updateGame]、[update]、[setTableState]、[removeTableState]、[clearAll]）的累計次數。[setGame] 不計入。 */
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

    /** 每次 [updateGame] 寫入後執行，供測試在寫入完成、命令返回前插入其他寫入。 */
    var afterUpdateGame: (suspend () -> Unit)? = null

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

    override suspend fun getAllGameIds(): Set<Uuid> = games.keys.toSet()

    /**
     * 直接寫入包含流程設定的 [Game]，不計入權威寫入次數。
     *
     * @param game 要建立或取代的測試遊戲。
     */
    fun setGame(game: Game) {
        games[game.id] = game
    }

    /** 累計 [getTableState] 被呼叫的次數，供驗證迴圈是否提前跳出（而非跑到迭代上限）等測試使用。 */
    var getTableStateCallCount: Int = 0
        private set

    override suspend fun getTableState(gameId: Uuid): TableState? {
        getTableStateCallCount++
        return games[gameId]?.tableState
    }
    override suspend fun setTableState(state: TableState) {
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
        val previous = games[state.id]
        expectedGameScopeFor(state.id)?.checkBeforeWrite(previous)
        writeCount++
        val written = previous?.let { RoundConclusionRegistration.replaceTableState(it, state) } ?: Game(state, GameFlowConfig(), matchSeed = testMatchSeed(0))
        val candidate = aiPlayerStrategyKeys?.let { written.copy(aiPlayerStrategyKeys = it) } ?: written
        games[state.id] = assignGameIdentity(previous, candidate)
    }
    override suspend fun removeTableState(gameId: Uuid) {
        expectedGameScopeFor(gameId)?.checkBeforeWrite(games[gameId])
        writeCount++
        games.remove(gameId)
    }
    override suspend fun clearAll() {
        currentCoroutineContext()[ExpectedGameScope]?.let { scope -> scope.checkBeforeWrite(games[scope.gameId]) }
        writeCount++
        games.clear()
    }

    override suspend fun <T> updateGameConcluding(
        gameId: Uuid,
        history: (Game?, Game?, T) -> List<HistoryEventDraft>,
        source: RoundConclusionWriteSource,
        block: suspend (Game?) -> Pair<Game?, T>,
    ): ConcludingWrite<T> {
        val previous = games[gameId]
        expectedGameScopeFor(gameId)?.checkBeforeWrite(previous)
        commandWriteGuardFor(gameId)?.checkBeforeWrite(previous)
        writeCount++
        val (candidate, result) = block(previous)
        val unregistered = if (candidate != null && previous != null && candidate.decisionRevision != previous.decisionRevision) {
            candidate.copy(decisionRevision = previous.decisionRevision)
        } else {
            candidate
        }
        val registration = if (unregistered != previous) RoundConclusionRegistration.register(previous, unregistered, source) else null
        val next = (registration?.game ?: unregistered)?.let { assignGameIdentity(previous, it) }
        if (next == null) games.remove(gameId) else games[gameId] = next
        val credential = registration?.credential
        credential?.let { currentRoundConclusionClaimScope(gameId)?.accept(it) }
        val drafts = history(previous, next, result)
        historyDrafts += drafts
        if (drafts.isNotEmpty() && (previous != null || next != null)) {
            committedFacts += CommittedGameFacts(gameId, previous, next, drafts)
            committedFactsFailure?.let { failure ->
                committedFactsFailure = null
                currentCoroutineContext()[CommitFailureDeferral]?.record(failure) ?: throw failure
            }
        }
        afterUpdateGame?.invoke()
        return ConcludingWrite(result, credential)
    }

    override suspend fun <T> updateConcluding(
        gameId: Uuid,
        history: (TableState?, TableState?, T) -> List<HistoryEventDraft>,
        block: suspend (TableState?) -> Pair<TableState?, T>,
    ): ConcludingWrite<T> = updateGameConcluding(gameId = gameId, history = { previous, next, result ->
        history(previous?.tableState, next?.tableState, result)
    }) { current ->
        val (nextTableState, result) = block(current?.tableState)
        val nextGame = when {
            nextTableState == null -> null
            current == null -> Game(nextTableState, GameFlowConfig(), matchSeed = testMatchSeed(0))
            else -> current.copy(tableState = nextTableState)
        }
        nextGame to result
    }

    override suspend fun <T> withExpectedGame(gameId: Uuid, expectedGame: Game, command: suspend () -> T): ExpectedGameResult<T> = runWithExpectedGame(gameId = gameId, expectedGame = expectedGame, currentGame = { getGame(gameId) }, command = command)
}
