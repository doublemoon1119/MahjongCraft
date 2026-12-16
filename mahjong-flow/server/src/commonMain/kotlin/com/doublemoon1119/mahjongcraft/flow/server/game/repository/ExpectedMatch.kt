package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueGameVersion
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.uuid.Uuid

/**
 * 宣告目前的工作只屬於 [gameId] 上、[loadGeneration] 這次載入的 [matchId] 這一場，見 [withExpectedMatch]。
 *
 * @property gameId 場地。
 * @property matchId 這份工作所屬的場次。
 * @property loadGeneration 這份工作讀到的權威狀態的載入代數，見 [VenueGameVersion.loadGeneration]。
 */
internal class ExpectedMatchScope(val gameId: Uuid, val matchId: Uuid, val loadGeneration: Long) : AbstractCoroutineContextElement(Key) {
    /**
     * 在權威交易內、執行修改區塊之前檢查這一局：場地沒有對局、對局已是另一場，或權威狀態已重新載入時拒絕這筆寫入。
     *
     * @param current 交易讀到的對局與版本。
     * @throws MatchReplacedException 場地已沒有這一次載入的這一場。
     */
    fun checkBeforeWrite(current: VersionedGame) {
        if (current.game?.matchId != matchId || current.version.loadGeneration != loadGeneration) throw MatchReplacedException(gameId, matchId)
    }

    /** 在協程情境中查詢 [ExpectedMatchScope] 的鍵。 */
    companion object Key : CoroutineContext.Key<ExpectedMatchScope>
}

/**
 * 讀取、寫入或開始巢狀推進時發現這份工作已被取代，被拒絕的寫入沒有發生。由 [stoppingWhenSuperseded] 轉成呼叫端的停止結果，
 * 不是規則失敗，也不改送後備命令。
 *
 * @param message 說明。
 * @param cause 造成拒絕的例外。沒有時為 null。
 */
internal sealed class VenueWorkSupersededException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/**
 * 讀取核對或寫入時發現場地已沒有預期的那一場（包括權威狀態已重新載入），被拒絕的寫入沒有發生。
 *
 * @param gameId 場地。
 * @param matchId 預期的場次。
 */
internal class MatchReplacedException(gameId: Uuid, matchId: Uuid) : VenueWorkSupersededException("Game $gameId no longer hosts match $matchId")

/**
 * 在 [gameId] 只屬於 [loadGeneration] 這次載入的 [matchId] 這一場的範圍內執行 [block]。
 *
 * - 範圍內經過 [GameRepository] 或直接寫入權威狀態的流程，寫入這個場地之前都在同一個交易內核對對局：場地沒有對局、已換成另一場，
 *   或權威狀態已重新載入時，不執行修改區塊也不寫入，丟出 [MatchReplacedException]。
 * - 範圍內呼叫端以 [stoppingWhenSuperseded] 把拒絕轉成自己的停止結果。
 * - [loadGeneration] 取自呼叫端判斷這一場的那次含版本讀取。
 * - 其他場地的寫入不受影響。外層已是同一個場地的同一場時沿用外層（包括外層的載入代數）；宣告另一個場地或另一場時取代外層。
 *
 * @param T 結果型別。
 * @param gameId 場地。
 * @param matchId 這份工作所屬的場次。
 * @param loadGeneration 這份工作讀到的權威狀態的載入代數。
 * @param block 只屬於這一場的工作。
 * @return [block] 的結果。
 */
internal suspend fun <T> withExpectedMatch(gameId: Uuid, matchId: Uuid, loadGeneration: Long, block: suspend () -> T): T {
    val outer = currentCoroutineContext()[ExpectedMatchScope]
    if (outer != null && outer.gameId == gameId && outer.matchId == matchId) return block()
    return withContext(ExpectedMatchScope(gameId, matchId, loadGeneration)) { block() }
}

/**
 * 目前協程中限制 [gameId] 的預期場次。沒有時為 null。
 *
 * @param gameId 即將寫入的場地。
 * @return 限制這個場地的範圍。
 */
internal suspend fun expectedMatchScopeFor(gameId: Uuid): ExpectedMatchScope? = currentCoroutineContext()[ExpectedMatchScope]?.takeIf { it.gameId == gameId }

/**
 * 執行 [block]；範圍內的讀取核對、寫入或巢狀推進因工作已被取代而被拒絕時，改回傳 [onSuperseded] 的結果。被取代是指場地已沒有預期的
 * 那一場（見 [withExpectedMatch]），或推進鏈已不能接續（見 [withProgressionChain]）。
 *
 * @param T 結果型別。
 * @param onSuperseded 工作已被取代時的結果。
 * @param block 可能被拒絕的工作。
 * @return [block] 的結果，或 [onSuperseded] 的結果。
 */
internal inline fun <T> stoppingWhenSuperseded(onSuperseded: () -> T, block: () -> T): T = try {
    block()
} catch (_: VenueWorkSupersededException) {
    onSuperseded()
}
