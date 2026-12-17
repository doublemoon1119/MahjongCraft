package com.doublemoon1119.mahjongcraft.flow.server.game.presence

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.HeldVenueWrite
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VenueWorkSupersededException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.checkVenueScopes
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.getGameVersioned
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.holdingVenue
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedMatch
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.state.result.DepartedMatch
import com.doublemoon1119.mahjongcraft.flow.server.state.result.DepartedMatchListener
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.UnavailableVenueWrite
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 判斷對局是否因所有真人都離線而暫停，並累計暫停的時間。
 *
 * - 對局有真人座位、而且所有真人都離線時算暫停。只有 AI 的對局不受影響。
 * - 每次判斷到仍在暫停時，把距離上次判斷經過的時間累加到 [Game.offlinePauseElapsed]。第一次判斷到暫停時只記下時刻，
 *   暫停從這一刻開始計算。
 * - 判斷到有真人重新上線時，把距離上次判斷經過的時間也累加進去，再結束暫停。
 * - 以 [clock] 量測，伺服器停止期間不計入；重新啟動後從下一次判斷開始重新計算。
 * - 判斷只在持有同桌寫入時進行（見 [GameRepository.writeVenue]）：讀對局、判斷在線、累加時間與改暫停紀錄之間，
 *   同一個場地沒有其他寫入。暫停紀錄只在這時改變。
 * - 暫停紀錄帶場次與載入代數：場次離開場地的寫入一被採用就移除（見 [DepartedMatchListener]），重新載入之後舊代數的紀錄不算。
 * - 暫停時刻跟著累加的寫入交接：寫入已被採用（包括採用後通知失敗或取消）或不需要寫入時才換成新的時刻；寫入被拒或在採用前取消時
 *   維持原本的時刻，下一次判斷重新累加同一段時間，不會遺漏也不會重複。
 *
 * @property gameRepository 讀取對局的真人座位並寫回累計時間。
 * @property presence 回答真人玩家是否在線。
 * @property clock 量測暫停時間的單調時間。
 */
@OptIn(ExperimentalAtomicApi::class)
class OfflineMatchPause(
    private val gameRepository: GameRepository,
    private val presence: PlayerPresence,
    private val clock: MonotonicClock,
) {
    /** 正在暫停的對局，以及暫停中的場次、載入代數與上次累加暫停時間的時刻。整份以原子方式替換。 */
    private val marks = AtomicReference(emptyMap<Uuid, PauseMark>())

    init {
        gameRepository.addDepartedMatchListener(::retireDeparted)
    }

    /**
     * 取得同桌寫入一次，判斷對局目前是否暫停，仍在暫停時累加經過的時間。
     *
     * 在預期場次範圍內（見 [withExpectedMatch]）或推進鏈內（見 [withProgressionChain]）判斷、而這份工作已被取代時，
     * 不動任何暫停時刻，丟出 [VenueWorkSupersededException]。
     *
     * @param gameId 欲判斷的遊戲識別碼。
     * @return 對局有真人座位、而且所有真人都離線時為 true。
     * @throws VenueWorkSupersededException 場地已沒有預期的那一場，或推進鏈已不能接續。
     */
    suspend fun update(gameId: Uuid): Boolean = gameRepository.holdingVenue(gameId) { held -> update(held) }

    /**
     * 在呼叫端已持有的場地寫入內判斷，見 [update]。
     *
     * 第一次判斷到暫停時，先執行 [beforePause]（例如暫停計時並寫回剩餘時間），它正常返回之後才記下暫停時刻；它丟錯或被取消時
     * 不記下，下一次判斷重新開始。暫停期間因此不會有仍在走的計時。
     *
     * @param held 持有中的場地寫入。
     * @param beforePause 記下暫停之前要完成的動作。
     * @return 同 [update]。
     * @throws VenueWorkSupersededException 同 [update]。
     */
    internal suspend fun update(held: HeldVenueWrite, beforePause: suspend () -> Unit = {}): Boolean {
        val gameId = held.venueId
        val read = gameRepository.getGameVersioned(gameId)
        checkVenueScopes(read)
        val game = read.game
        val previous = game?.let(::markOf)
        if (game == null || !allHumansOffline(game)) {
            if (game != null && previous != null) {
                // 暫停結束：最後一段（上次判斷到現在）也算進暫停時間。
                addElapsed(held, game.matchId, clock.now() - previous.at) { removeMark(gameId) }
            } else {
                removeMark(gameId)
            }
            return false
        }
        val now = clock.now()
        val next = PauseMark(matchId = game.matchId, loadGeneration = gameRepository.loadGeneration(), at = now)
        if (previous == null) {
            beforePause()
            putMark(gameId, next)
            return true
        }
        addElapsed(held, game.matchId, now - previous.at) { putMark(gameId, next) }
        return true
    }

    /**
     * 對局是否有真人座位、而且所有真人目前都離線。以 [PlayerPresence] 回答，執行緒的要求跟隨它的實作（例如只在伺服器執行緒上
     * 讀取玩家表）；可在權威交易內呼叫。
     *
     * @param game 對局。
     * @return 所有真人都離線時為 true。沒有真人座位時為 false。
     */
    fun allHumansOffline(game: Game): Boolean {
        val humans = game.humanPlayerIds
        return humans.isNotEmpty() && humans.none(presence::isOnline)
    }

    /**
     * 把一段暫停時間累加到仍是同一場的對局，再依結果交接暫停時刻。
     *
     * - 寫入被採用（包括之後通知失敗或取消），或時間不是正值而不需要寫入時，執行 [onConsumed]。
     * - 寫入被場次範圍或推進鏈拒絕（例外照常往外丟），或在採用前取消時，不執行。
     *
     * @param held 持有中的場地寫入。
     * @param matchId 這段暫停所屬的場次。
     * @param elapsed 這段暫停的時間。
     * @param onConsumed 這段時間已處理完時更新暫停時刻。
     */
    private suspend fun addElapsed(held: HeldVenueWrite, matchId: Uuid, elapsed: Duration, onConsumed: () -> Unit) {
        if (!elapsed.isPositive()) {
            onConsumed()
            return
        }
        held.updateGame(unavailableWrite = UnavailableVenueWrite.OFFLINE_PAUSE, onAdopted = onConsumed) { game ->
            val current = game?.takeIf { it.matchId == matchId } ?: return@updateGame game to Unit
            current.copy(offlinePauseElapsed = current.offlinePauseElapsed + elapsed) to Unit
        }
    }

    /**
     * 查詢最近一次判斷時場地的對局是否正在暫停，不累加時間。
     *
     * @param gameId 欲查詢的遊戲識別碼。
     * @return 最近一次 [update] 判斷為暫停、而且之後場次沒有離開場地、也沒有重新載入時為 true。
     */
    fun isPaused(gameId: Uuid): Boolean = marks.load()[gameId]?.loadGeneration == gameRepository.loadGeneration()

    /**
     * 查詢 [game] 這一場是否正在暫停。只讀已發布的紀錄，可在權威交易內以交易讀到的對局呼叫。
     *
     * @param game 對局。
     * @return 這一場在目前的載入代數有暫停紀錄時為 true。
     */
    fun isPaused(game: Game): Boolean = markOf(game) != null

    /** 清除所有暫停中的時刻紀錄。伺服器工作階段結束或還原權威狀態時呼叫，之後從第一次判斷重新計算。 */
    fun clear() {
        marks.store(emptyMap())
    }

    /**
     * [game] 這一場在目前載入代數的暫停紀錄。
     *
     * @param game 對局。
     * @return 紀錄。沒有時為 null。
     */
    private fun markOf(game: Game): PauseMark? = marks.load()[game.id]?.takeIf { it.matchId == game.matchId && it.loadGeneration == gameRepository.loadGeneration() }

    /**
     * 移除離開場地的場次的暫停紀錄，見 [DepartedMatchListener]。
     *
     * @param departures 一筆權威交易中離開的場次。
     */
    private fun retireDeparted(departures: List<DepartedMatch>) {
        updateMarks { current ->
            current.filterNot { (venueId, mark) -> departures.any { it.venueId == venueId && it.matchId == mark.matchId } }
        }
    }

    /**
     * 記下 [gameId] 的暫停時刻。
     *
     * @param gameId 場地。
     * @param mark 暫停紀錄。
     */
    private fun putMark(gameId: Uuid, mark: PauseMark) = updateMarks { current -> current + (gameId to mark) }

    /**
     * 移除 [gameId] 的暫停時刻。
     *
     * @param gameId 場地。
     */
    private fun removeMark(gameId: Uuid) = updateMarks { current -> current - gameId }

    /**
     * 以 [transform] 原子更新暫停紀錄。
     *
     * @param transform 由目前的紀錄算出新的紀錄。可能重試多次，不得有其他副作用。
     */
    private inline fun updateMarks(transform: (Map<Uuid, PauseMark>) -> Map<Uuid, PauseMark>) {
        while (true) {
            val current = marks.load()
            if (marks.compareAndSet(current, transform(current))) return
        }
    }

    /**
     * 一場暫停中對局的紀錄。
     *
     * @property matchId 暫停中的場次。
     * @property loadGeneration 記下時的載入代數。
     * @property at 上次累加暫停時間的時刻。
     */
    private data class PauseMark(val matchId: Uuid, val loadGeneration: Long, val at: Duration)
}
