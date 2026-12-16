package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueCommitReceipt
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.collectingCommitReceipts
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.uuid.Uuid

/** 寫入前發現權威遊戲已不符合預期條件。只在 [runWithExpectation] 內傳遞，不外流。 */
private class StaleExpectedGameException : RuntimeException("The authoritative game no longer meets the expectation")

/**
 * 一次條件式寫入的範圍（見 [runWithExpectation]）：預期條件，以及範圍內是否已寫入、判定過期或違反單次寫入契約。
 *
 * 只在單一協程內依序使用。
 *
 * @property gameId 受條件限制的遊戲。
 * @property expectation 權威遊戲必須符合的條件。
 */
internal class ExpectedGameScope(
    val gameId: Uuid,
    private val expectation: GameExpectation,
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

    /** 違反時第一次寫入留下的中止依據，見 [ExpectedGameWrittenTwiceException.basis]。 */
    var violationBasis: VersionedGame? = null
        private set

    /** 第一次寫入比對通過時，交易讀到的對局與版本。 */
    private var firstInput: VersionedGame? = null

    /** 第一次寫入改變這一局時的交易回執。 */
    private var firstReceipt: VenueCommitReceipt? = null

    /** 第一次寫入的交易是否正常完成。 */
    private var firstCompleted = false

    /**
     * 在權威交易內、執行修改區塊之前檢查這次寫入。
     *
     * @param current 交易中目前的權威遊戲與版本。
     * @throws ExpectedGameWrittenTwiceException 範圍內已寫入過這一局。帶著第一次寫入留下的依據。
     */
    fun checkBeforeWrite(current: VersionedGame) {
        if (stale) throw StaleExpectedGameException()
        if (checked) {
            if (!violated) violationBasis = firstReceipt?.afterImage ?: firstInput?.takeIf { firstCompleted }
            violated = true
            throw ExpectedGameWrittenTwiceException(gameId, violationBasis)
        }
        checked = true
        if (!expectation.matches(current)) {
            stale = true
            throw StaleExpectedGameException()
        }
        firstInput = current
    }

    /**
     * 接收範圍內提交的交易回執，記下第一次寫入改變這一局的那一筆。
     *
     * @param receipt 回執。
     */
    fun onCommitted(receipt: VenueCommitReceipt) {
        if (receipt.venueId == gameId && firstInput != null && firstReceipt == null && !violated) firstReceipt = receipt
    }

    /** 這一局的寫入交易正常完成。只在第一次寫入比對通過之後記下。 */
    fun onWriteCompleted() {
        if (firstInput != null && !violated) firstCompleted = true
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
 * 條件式寫入的共用實作：在帶有 [ExpectedGameScope] 的協程情境中執行 [command]，見 [GameRepository.withExpectedGame] 與
 * [VersionedGameReader.withExpectedDecision]。
 *
 * 結果依序判定：
 * - 範圍內曾第二次寫入這一局：丟出 [ExpectedGameWrittenTwiceException]，即使命令攔下了例外。依據與第一次丟出時相同。
 * - 範圍已判定過期：[ExpectedGameResult.Stale]，即使命令攔下了過期的例外。
 * - 已在交易內比對通過：[ExpectedGameResult.Applied]，之後的外部寫入不影響結果。
 * - 命令沒有經過交易內比對就正常返回：以 [stillMatches] 確認權威遊戲仍符合 [expectation]，不符時為 [ExpectedGameResult.Stale]。
 *
 * @param T 命令的回傳型別。
 * @param gameId 受條件限制的遊戲。
 * @param expectation 權威遊戲必須符合的條件。
 * @param stillMatches 讀取這一局目前的權威遊戲，回傳是否仍符合 [expectation]。
 * @param command 在條件式寫入範圍內執行的命令。
 * @return 命令已套用的結果，或權威遊戲已不符合條件的過期結果。
 * @throws ExpectedGameWrittenTwiceException 範圍內對同一局嘗試第二次寫入。
 */
internal suspend fun <T> runWithExpectation(
    gameId: Uuid,
    expectation: GameExpectation,
    stillMatches: suspend () -> Boolean,
    command: suspend () -> T,
): ExpectedGameResult<T> {
    require(currentCoroutineContext()[ExpectedGameScope] == null) { "Expected game scopes cannot be nested" }
    val scope = ExpectedGameScope(gameId, expectation)
    val result = try {
        val value = withContext(scope) { collectingCommitReceipts(onReceipt = scope::onCommitted) { command() } }
        when {
            scope.stale -> ExpectedGameResult.Stale
            scope.checked || stillMatches() -> ExpectedGameResult.Applied(value)
            else -> ExpectedGameResult.Stale
        }
    } catch (_: StaleExpectedGameException) {
        ExpectedGameResult.Stale
    }
    if (scope.violated) throw ExpectedGameWrittenTwiceException(gameId, scope.violationBasis)
    return result
}
