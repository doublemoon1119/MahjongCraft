package com.doublemoon1119.mahjongcraft.flow.server.game.simulation

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionWriteSource
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ConcludingWrite
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VersionedGameReader
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.UnavailableVenueWrite
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteProof
import com.doublemoon1119.mahjongcraft.logic.table.MatchRoundPosition
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 一局的開局桌況與目前為止最後一次寫入的桌況。
 *
 * @property start 這一局第一次寫入的權威桌況，可作為重新推進的起點，不包含策略的亂數狀態。
 * @property final 這一局最後一次寫入的權威桌況。換局後即為這一局結束時的桌況。
 */
internal class RecordedRound(val start: TableState) {
    var final: TableState = start
        internal set
}

/**
 * 記錄每一局開局與最終桌況的 [GameRepository]。
 *
 * 每次寫入後比較局位、本場數與莊家：與目前這一局不同時視為新的一局開始，否則更新目前這一局的最終桌況。
 *
 * @property delegate 實際保存狀態的倉庫。
 * @property onGameWritten 每次寫入對局後收到寫入後的對局，例如用來檢查存檔來回轉換。
 */
internal class RoundRecordingGameRepository(
    private val delegate: FakeGameRepository = FakeGameRepository(),
    private val onGameWritten: (Game) -> Unit = {},
) : GameRepository by delegate,
    VersionedGameReader by delegate {
    /**
     * 區分不同局的鍵。
     *
     * @property position 局位。
     * @property comboCount 本場數。
     * @property dealerPlayerId 莊家。
     */
    private data class RoundKey(
        val position: MatchRoundPosition,
        val comboCount: Int,
        val dealerPlayerId: Uuid,
    )

    /** 每場對局依序記錄的局。 */
    private val roundsByGame = mutableMapOf<Uuid, MutableList<Pair<RoundKey, RecordedRound>>>()

    /** 目前為止寫入的歷史事件草稿，依寫入順序排列。 */
    val historyDrafts: List<HistoryEventDraft> get() = delegate.historyDrafts

    /** 目前為止每筆有事實的交易提交的前後對局與事實，依提交順序排列。 */
    val committedFacts: List<CommittedGameFacts> get() = delegate.committedFacts

    /**
     * [gameId] 目前為止記錄的所有局，依開局順序排列。
     *
     * @param gameId 對局識別碼。
     * @return 依開局順序記錄的局。
     */
    fun rounds(gameId: Uuid): List<RecordedRound> = roundsByGame[gameId].orEmpty().map { it.second }

    override suspend fun setTableState(state: TableState, held: VenueWriteProof?) {
        delegate.setTableState(state, held)
        observe(state.id)
    }

    /**
     * 寫入 [state] 並指定由 AI 操控的玩家。
     *
     * @param state 要寫入的權威桌況。
     * @param aiPlayerStrategyKeys 由 AI 操控的玩家與策略 key 對應。
     */
    suspend fun setTableState(state: TableState, aiPlayerStrategyKeys: Map<Uuid, String>) {
        delegate.setTableState(state, aiPlayerStrategyKeys)
        observe(state.id)
    }

    /**
     * 放入從存檔讀回的 [game]，之後從這個狀態接著推進。
     *
     * @param game 讀回的對局。
     */
    suspend fun restore(game: Game) {
        delegate.setGame(game)
        observe(game.id)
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
    ): ConcludingWrite<T> = delegate.updateGameConcluding(gameId, history, source, afterReleased, afterUnchanged, exhaustedWall, held, unavailableWrite, block).also { observe(gameId) }

    override suspend fun <T> updateConcluding(
        gameId: Uuid,
        history: (TableState?, TableState?, T) -> List<HistoryEventDraft>,
        afterReleased: (Game?, T) -> (() -> Unit)?,
        afterUnchanged: (Game?, T) -> (() -> Unit)?,
        held: VenueWriteProof?,
        block: suspend (TableState?) -> Pair<TableState?, T>,
    ): ConcludingWrite<T> = delegate.updateConcluding(gameId, history, afterReleased, afterUnchanged, held, block).also { observe(gameId) }

    /**
     * 依最新的桌況更新目前這一局，或記錄新的一局。
     *
     * @param gameId 要觀察的對局識別碼。
     */
    private suspend fun observe(gameId: Uuid) {
        delegate.getGame(gameId)?.let(onGameWritten)
        val state = delegate.getTableState(gameId) ?: return
        val key = RoundKey(position = state.roundPosition, comboCount = state.comboCount, dealerPlayerId = state.dealerPlayerId)
        val rounds = roundsByGame.getOrPut(gameId) { mutableListOf() }
        val current = rounds.lastOrNull()
        if (current == null || current.first != key) {
            rounds += key to RecordedRound(state)
        } else {
            current.second.final = state
        }
    }
}
