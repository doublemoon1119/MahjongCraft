package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.uuid.Uuid

/** 寫入前發現權威遊戲已不是預期的遊戲。只在 [runWithExpectedGame] 內傳遞，不外流。 */
private class StaleExpectedGameException : RuntimeException("The authoritative game is no longer the expected game")

/**
 * 一次 [GameRepository.withExpectedGame] 的範圍：預期的遊戲，以及範圍內是否已寫入、判定過期或違反單次寫入契約。
 *
 * 只在單一協程內依序使用。
 *
 * @property gameId 受條件限制的遊戲。
 * @property expectedGame 預期的權威遊戲。
 */
internal class ExpectedGameScope(
    val gameId: Uuid,
    private val expectedGame: Game,
) : AbstractCoroutineContextElement(Key) {
    /** 範圍內是否已判定過期。判定後這一局的寫入一律拒絕。 */
    var stale = false
        private set

    /** 範圍內是否已在交易內比對過這一局。比對通過與否都算。 */
    var checked = false
        private set

    /** 範圍內是否曾第二次寫入這一局。一旦違反就不會清除，即使命令攔下了例外。 */
    var violated = false
        private set

    /**
     * 在權威交易內、執行修改區塊之前檢查這次寫入。
     *
     * @param current 交易中目前的權威遊戲。
     * @throws ExpectedGameWrittenTwiceException 範圍內已寫入過這一局。
     */
    fun checkBeforeWrite(current: Game?) {
        if (stale) throw StaleExpectedGameException()
        if (checked) {
            violated = true
            throw ExpectedGameWrittenTwiceException(gameId)
        }
        checked = true
        if (current != expectedGame) {
            stale = true
            throw StaleExpectedGameException()
        }
    }

    /** 在協程情境中查詢 [ExpectedGameScope] 的 key。 */
    companion object Key : CoroutineContext.Key<ExpectedGameScope>
}

/**
 * 目前協程中限制 [gameId] 的範圍。沒有時為 null。
 *
 * @param gameId 即將寫入的遊戲。
 * @return 限制該局的條件式寫入範圍。沒有時為 null。
 */
internal suspend fun expectedGameScopeFor(gameId: Uuid): ExpectedGameScope? = currentCoroutineContext()[ExpectedGameScope]?.takeIf { it.gameId == gameId }

/**
 * [GameRepository.withExpectedGame] 的共用實作：在帶有 [ExpectedGameScope] 的協程情境中執行 [command]。
 *
 * 結果依序判定：
 * - 範圍內曾第二次寫入這一局：丟出 [ExpectedGameWrittenTwiceException]，即使命令攔下了例外。
 * - 範圍已判定過期：[ExpectedGameResult.Stale]，即使命令攔下了過期的例外。
 * - 已在交易內比對通過：[ExpectedGameResult.Applied]，之後的外部寫入不影響結果。
 * - 命令沒有經過交易內比對就正常返回：以 [currentGame] 讀取權威遊戲，不是 [expectedGame] 時為 [ExpectedGameResult.Stale]。
 *
 * @param T 命令的回傳型別。
 * @param gameId 受條件限制的遊戲。
 * @param expectedGame 命令決策時依據的權威遊戲。
 * @param currentGame 讀取這一局目前的權威遊戲。
 * @param command 在條件式寫入範圍內執行的命令。
 * @return 命令已套用的結果，或權威遊戲已改變的過期結果。
 * @throws ExpectedGameWrittenTwiceException 範圍內對同一局嘗試第二次寫入。
 */
internal suspend fun <T> runWithExpectedGame(
    gameId: Uuid,
    expectedGame: Game,
    currentGame: suspend () -> Game?,
    command: suspend () -> T,
): ExpectedGameResult<T> {
    require(currentCoroutineContext()[ExpectedGameScope] == null) { "Expected game scopes cannot be nested" }
    val scope = ExpectedGameScope(gameId, expectedGame)
    val result = try {
        val value = withContext(scope) { command() }
        when {
            scope.stale -> ExpectedGameResult.Stale
            scope.checked || currentGame() == expectedGame -> ExpectedGameResult.Applied(value)
            else -> ExpectedGameResult.Stale
        }
    } catch (_: StaleExpectedGameException) {
        ExpectedGameResult.Stale
    }
    if (scope.violated) throw ExpectedGameWrittenTwiceException(gameId)
    return result
}
