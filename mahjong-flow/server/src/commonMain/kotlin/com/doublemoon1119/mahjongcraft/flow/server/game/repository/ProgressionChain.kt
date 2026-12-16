package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueCommitReceipt
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.collectingCommitReceipts
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.uuid.Uuid

/**
 * 一次自動推進對 [gameId] 上 [matchId] 這一場的連續寫入，見 [withProgressionChain]。
 *
 * - 鏈尾是推進認定屬於自己的最新對局與版本。推進開始時是起點，之後每筆自己的提交把鏈尾移到交易後的對局。
 * - 推進的每筆寫入在交易內要求場地的版本仍是鏈尾（見 [checkVenueScopes]）。中間有其他工作的提交時版本不同，寫入被拒，
 *   推進停止。
 * - 只服務開鏈的那一個依序執行的工作，以及它以 `withContext` 進入的巢狀區塊。不支援在鏈內平行啟動、寫入權威狀態的子工作。
 * - 開鏈的區塊結束時關閉。關閉後收到的回執忽略，經過它的檢查一律拒絕，逸出的工作因此不能以這條鏈寫入。
 * - 讀到的對局符合 [stopsWhen] 時（例如所有真人離線而暫停）同樣記下過期並拒絕，推進停止。
 *
 * @property gameId 場地。
 * @property matchId 推進所屬的場次。
 * @param start 推進開始時讀到的對局與版本。
 * @property stopsWhen 讀到的對局不能再推進的條件。在交易內呼叫：須快、不可掛起、不得丟錯，只讀已發布的狀態。
 */
internal class ProgressionChain(
    val gameId: Uuid,
    val matchId: Uuid,
    start: VersionedGame,
    private val stopsWhen: (Game) -> Boolean = { false },
) : AbstractCoroutineContextElement(Key) {
    /** 推進認定屬於自己的最新對局與版本。只在交易鎖內的回執回呼中改變。 */
    @Volatile
    var tip: VersionedGame = start
        private set

    /** 推進開始時讀到的權威狀態的載入代數。鏈的版本核對已涵蓋載入代數，這裡供預期場次範圍使用。 */
    val loadGeneration: Long = start.version.loadGeneration

    /** 開鏈的區塊已結束。 */
    @Volatile
    var closed: Boolean = false
        private set

    /** 收到不接續鏈尾的自己的提交。之後的檢查一律拒絕。 */
    @Volatile
    var broken: Boolean = false
        private set

    /**
     * 這一輪的工作已知過期，之後經過這條鏈的讀取核對與寫入一律拒絕。來源：
     * - 讀取或寫入時發現推進鏈之外的提交或換場；
     * - 在鏈內開始同場地另一場的推進；
     * - 鏈內的中止沒有被採用，見 [markStale]。
     */
    @Volatile
    var stale: Boolean = false
        private set

    /** 鏈已接受的決策進展回執數，見 [isDecisionProgress]。 */
    @Volatile
    var progressCount: Int = 0
        private set

    /** 鏈最後接受的決策進展回執。沒有時為 null。 */
    @Volatile
    var lastProgress: VenueCommitReceipt? = null
        private set

    /** 鏈已接受的回執數，含純校正。 */
    @Volatile
    var receiptCount: Int = 0
        private set

    /** 鏈仍開啟、沒有斷，也沒有已知的過期。 */
    val isIntact: Boolean get() = !closed && !broken && !stale

    /**
     * 在交易內（或讀到對局之後）確認 [current] 仍是鏈尾、而且可以推進。不是時記下過期並拒絕。
     *
     * @param current 讀到的場地對局與版本。
     * @throws ProgressionChainBrokenException 鏈已關閉、已斷、已知過期，[current] 不是鏈尾，或符合 [stopsWhen]。
     */
    fun check(current: VersionedGame) {
        if (!isIntact) throw ProgressionChainBrokenException(gameId)
        if (current.version != tip.version || current.game?.let(stopsWhen) == true) {
            stale = true
            throw ProgressionChainBrokenException(gameId)
        }
    }

    /**
     * 記下這一輪的工作已過期，之後的讀取核對與寫入一律拒絕。用於版本核對看不出來的情況，例如以鏈內較早的依據中止、
     * 而鏈之後已由自己的寫入前進，中止沒有被採用。
     */
    fun markStale() {
        stale = true
    }

    /**
     * 接收本協程情境提交的回執，在交易鎖內同步呼叫。
     *
     * @param receipt 回執。其他場地的回執不理。
     */
    fun onCommitted(receipt: VenueCommitReceipt) {
        if (closed || broken || receipt.venueId != gameId) return
        if (receipt.beforeVersion != tip.version) {
            broken = true
            return
        }
        tip = receipt.afterImage
        receiptCount++
        if (receipt.isDecisionProgress()) {
            progressCount++
            lastProgress = receipt
        }
    }

    /** 關閉鏈。 */
    fun close() {
        closed = true
    }

    /** 在協程情境中查詢 [ProgressionChain] 的鍵。 */
    companion object Key : CoroutineContext.Key<ProgressionChain>
}

/**
 * 推進鏈已不能接續：讀到或寫入時的版本不是鏈尾、鏈已關閉、已斷或已知過期，或在鏈內開始另一場的推進。被拒絕的寫入沒有發生。
 * 由 [stoppingWhenSuperseded] 轉成呼叫端的停止結果。
 *
 * @param gameId 場地。
 */
internal class ProgressionChainBrokenException(gameId: Uuid) : VenueWorkSupersededException("Automated progression at game $gameId was superseded")

/**
 * 回執是否是決策進展：對局出現或移除、換成另一場，或決策修訂改變（見 [com.doublemoon1119.mahjongcraft.flow.common.game.model.Game.decisionRevision]）。
 * 其餘是純校正，例如計時、離線暫停、活動紀錄或立牌排列。
 *
 * @return 是決策進展時為 true。
 */
internal fun VenueCommitReceipt.isDecisionProgress(): Boolean {
    val previous = before ?: return true
    val next = after ?: return true
    return previous.matchId != next.matchId || previous.decisionRevision != next.decisionRevision
}

/**
 * 目前協程中 [gameId] 的推進鏈。沒有時為 null。
 *
 * @param gameId 場地。
 * @return 推進鏈。
 */
internal suspend fun progressionChainFor(gameId: Uuid): ProgressionChain? = currentCoroutineContext()[ProgressionChain]?.takeIf { it.gameId == gameId }

/**
 * 在 [start] 起算的推進鏈內執行 [block]，見 [ProgressionChain]。
 *
 * - 已在同場地、同場次的鏈內時沿用外層的鏈，不另開，也不關閉它。
 * - 已在同場地另一場的鏈內時，外層的鏈記下過期並丟出 [ProgressionChainBrokenException]。
 * - 不能在另一個場地的鏈內開鏈。
 * - [start] 不是 [matchId] 這一場時不開鏈，回傳 null。
 *
 * @param T 結果型別。
 * @param start 推進開始時讀到的對局與版本。已在同場次的鏈內時不使用。
 * @param matchId 推進所屬的場次。
 * @param stopsWhen 新開的鏈的停止條件，見 [ProgressionChain.stopsWhen]。沿用外層的鏈時不使用。
 * @param block 鏈內的推進。
 * @return [block] 的結果。[start] 不是這一場時為 null。
 * @throws ProgressionChainBrokenException 已在同場地另一場的鏈內。
 */
internal suspend fun <T> withProgressionChain(
    start: VersionedGame,
    matchId: Uuid,
    stopsWhen: (Game) -> Boolean = { false },
    block: suspend (ProgressionChain) -> T,
): T? {
    val outer = currentCoroutineContext()[ProgressionChain]
    if (outer != null) {
        require(outer.gameId == start.venueId) { "A progression chain cannot open inside another venue's chain" }
        if (outer.matchId != matchId) {
            outer.markStale()
            throw ProgressionChainBrokenException(start.venueId)
        }
        return block(outer)
    }
    if (start.game?.matchId != matchId) return null
    val chain = ProgressionChain(start.venueId, matchId, start, stopsWhen)
    return try {
        withContext(chain) { collectingCommitReceipts(onReceipt = chain::onCommitted) { block(chain) } }
    } finally {
        chain.close()
    }
}

/**
 * 以目前協程的遊戲推進守門（[GameplayAdmissionGuard]）、場次範圍（[withExpectedMatch]）與推進鏈（[withProgressionChain]）檢查這一局。
 * 用於權威交易內、執行修改區塊之前，以及流程讀到作為依據的對局之後。
 *
 * @param current 交易內或讀取時讀到的場地對局與版本。
 * @throws GameplayHeldException 不准許遊戲推進。
 * @throws MatchReplacedException 場地已沒有預期的那一場。
 * @throws ProgressionChainBrokenException 推進鏈已不能接續。
 */
internal suspend fun checkVenueScopes(current: VersionedGame) {
    checkGameplayAdmission()
    val chain = progressionChainFor(current.venueId)
    try {
        expectedMatchScopeFor(current.venueId)?.checkBeforeWrite(current)
    } catch (replaced: MatchReplacedException) {
        chain?.markStale()
        throw replaced
    }
    chain?.check(current)
}
