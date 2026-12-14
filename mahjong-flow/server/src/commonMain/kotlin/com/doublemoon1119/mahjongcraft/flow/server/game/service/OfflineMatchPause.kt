package com.doublemoon1119.mahjongcraft.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VenueWorkSupersededException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.checkVenueScopes
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.getGameVersioned
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedMatch
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.state.UnavailableVenueWrite
import com.doublemoon1119.mahjongcraft.flow.server.state.VenueLocks
import com.doublemoon1119.mahjongcraft.flow.server.state.allowingUnavailableVenue
import com.doublemoon1119.mahjongcraft.flow.server.state.collectingCommitReceipts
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
 * - 同一個場地的判斷依序進行：讀取對局、更新暫停時刻與累加時間之間，不會插入同一個場地的其他判斷。每個場地各自一把鎖
 *   （見 [VenueLocks]），一個場地卡住時不影響其他場地。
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
    /** 正在暫停的對局，以及暫停中的場次與上次累加暫停時間的時刻。整份以原子方式替換。 */
    private val marks = AtomicReference(emptyMap<Uuid, PauseMark>())

    /** 讓同一個場地每次 [update] 的讀取、時刻更新與累加依序完成。 */
    private val venueLocks = VenueLocks()

    /**
     * 判斷對局目前是否暫停，仍在暫停時累加經過的時間。
     *
     * 在預期場次範圍內（見 [withExpectedMatch]）或推進鏈內（見 [withProgressionChain]）判斷、而這份工作已被取代時，
     * 不動任何暫停時刻，丟出 [VenueWorkSupersededException]。
     *
     * @param gameId 欲判斷的遊戲識別碼。
     * @return 對局有真人座位、而且所有真人都離線時為 true。
     * @throws VenueWorkSupersededException 場地已沒有預期的那一場，或推進鏈已不能接續。
     */
    suspend fun update(gameId: Uuid): Boolean = venueLocks.withLock(gameId) {
        val read = gameRepository.getGameVersioned(gameId)
        checkVenueScopes(read)
        val game = read.game
        val humans = game?.humanPlayerIds.orEmpty()
        if (game == null || humans.isEmpty() || humans.any(presence::isOnline)) {
            val ended = marks.load()[gameId]
            if (game != null && ended != null && ended.matchId == game.matchId) {
                // 暫停結束：最後一段（上次判斷到現在）也算進暫停時間。
                addElapsed(gameId, game.matchId, clock.now() - ended.at) { removeMark(gameId) }
            } else {
                removeMark(gameId)
            }
            return@withLock false
        }
        val now = clock.now()
        val previous = marks.load()[gameId]
        // 同一張桌子的下一場沿用相同的對局識別碼，上一場留下的紀錄不算進這一場。
        if (previous == null || previous.matchId != game.matchId) {
            putMark(gameId, PauseMark(game.matchId, now))
            forgetRemovedGames()
            return@withLock true
        }
        addElapsed(gameId, game.matchId, now - previous.at) { putMark(gameId, PauseMark(game.matchId, now)) }
        true
    }

    /**
     * 把一段暫停時間累加到仍是同一場的對局，再依結果交接暫停時刻。
     *
     * - 寫入被採用（收到這一場的回執，包括之後通知失敗或取消），或時間不是正值而不需要寫入時，執行 [onConsumed]。
     * - 交易內發現場地已不是這一場而沒有寫入、寫入被場次範圍或推進鏈拒絕（例外照常往外丟），或在採用前取消時，不執行。
     *
     * @param gameId 對局識別碼。
     * @param matchId 這段暫停所屬的場次。
     * @param elapsed 這段暫停的時間。
     * @param onConsumed 這段時間已處理完時更新暫停時刻。
     */
    private suspend fun addElapsed(gameId: Uuid, matchId: Uuid, elapsed: Duration, onConsumed: () -> Unit) {
        if (!elapsed.isPositive()) {
            onConsumed()
            return
        }
        var adopted = false
        try {
            collectingCommitReceipts(onReceipt = { receipt -> if (receipt.venueId == gameId && receipt.after?.matchId == matchId) adopted = true }) {
                allowingUnavailableVenue(UnavailableVenueWrite.OFFLINE_PAUSE) {
                    gameRepository.updateGame(gameId) { game ->
                        val current = game?.takeIf { it.matchId == matchId } ?: return@updateGame game to Unit
                        current.copy(offlinePauseElapsed = current.offlinePauseElapsed + elapsed) to Unit
                    }
                }
            }
        } finally {
            if (adopted) onConsumed()
        }
    }

    /**
     * 查詢最近一次判斷時對局是否正在暫停，不累加時間。
     *
     * @param gameId 欲查詢的遊戲識別碼。
     * @return 最近一次 [update] 判斷為暫停時為 true。伺服器啟動後尚未判斷過的對局為 false。
     */
    fun isPaused(gameId: Uuid): Boolean = gameId in marks.load()

    /** 清除所有暫停中的時刻紀錄。伺服器工作階段結束時呼叫，下一個工作階段從第一次判斷重新計算。 */
    fun clear() {
        marks.store(emptyMap())
    }

    /**
     * 開始新的暫停時順便移除對局已不存在的紀錄，例如暫停中被中止的對局。只移除列出對局之前就讀到、之後沒有改變的紀錄，
     * 同一個場地之後新記下的暫停保留。
     */
    private suspend fun forgetRemovedGames() {
        val before = marks.load()
        val gameIds = gameRepository.getAllGameIds()
        val stale = before.filterKeys { it !in gameIds }
        if (stale.isEmpty()) return
        updateMarks { current -> current.filterNot { (venueId, mark) -> stale[venueId] === mark } }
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
     * @property at 上次累加暫停時間的時刻。
     */
    private data class PauseMark(val matchId: Uuid, val at: Duration)
}
