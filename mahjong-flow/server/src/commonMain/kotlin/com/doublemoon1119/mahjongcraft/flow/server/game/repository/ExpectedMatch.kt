package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.uuid.Uuid

/**
 * 宣告目前的工作只屬於 [gameId] 上的 [matchId] 這一場，見 [withExpectedMatch]。
 *
 * @property gameId 場地。
 * @property matchId 這份工作所屬的場次。
 */
internal class ExpectedMatchScope(val gameId: Uuid, val matchId: Uuid) : AbstractCoroutineContextElement(Key) {
    /**
     * 在權威交易內、執行修改區塊之前檢查這一局：場地沒有對局，或對局已是另一場時拒絕這筆寫入。
     *
     * @param current 交易讀到的對局。
     * @throws MatchReplacedException 場地已沒有這一場。
     */
    fun checkBeforeWrite(current: Game?) {
        if (current?.matchId != matchId) throw MatchReplacedException(gameId, matchId)
    }

    /** 在協程情境中查詢 [ExpectedMatchScope] 的鍵。 */
    companion object Key : CoroutineContext.Key<ExpectedMatchScope>
}

/**
 * 讀取、寫入或開始巢狀推進時發現這份工作已被取代，被拒絕的寫入沒有發生。由 [stoppingWhenSuperseded] 轉成呼叫端的停止結果，
 * 不是規則失敗，也不改送後備命令。
 *
 * @param message 說明。
 */
internal sealed class VenueWorkSupersededException(message: String) : RuntimeException(message)

/**
 * 讀取核對或寫入時發現場地已沒有預期的那一場，被拒絕的寫入沒有發生。
 *
 * @param gameId 場地。
 * @param matchId 預期的場次。
 */
internal class MatchReplacedException(gameId: Uuid, matchId: Uuid) : VenueWorkSupersededException("Game $gameId no longer hosts match $matchId")

/**
 * 在 [gameId] 只屬於 [matchId] 這一場的範圍內執行 [block]。
 *
 * - 範圍內經過 [GameRepository] 或直接寫入權威狀態的流程，寫入這個場地之前都在同一個交易內核對對局：場地沒有對局，或已換成另一場時，
 *   不執行修改區塊也不寫入，丟出 [MatchReplacedException]。
 * - 範圍內呼叫端以 [stoppingWhenSuperseded] 把拒絕轉成自己的停止結果。
 * - 其他場地的寫入不受影響。範圍可以重複宣告同一場；宣告另一個場地時取代外層。
 *
 * @param T 結果型別。
 * @param gameId 場地。
 * @param matchId 這份工作所屬的場次。
 * @param block 只屬於這一場的工作。
 * @return [block] 的結果。
 */
internal suspend fun <T> withExpectedMatch(gameId: Uuid, matchId: Uuid, block: suspend () -> T): T = withContext(ExpectedMatchScope(gameId, matchId)) { block() }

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
