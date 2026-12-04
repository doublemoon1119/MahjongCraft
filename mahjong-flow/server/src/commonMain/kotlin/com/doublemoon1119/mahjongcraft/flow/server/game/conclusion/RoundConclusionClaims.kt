package com.doublemoon1119.mahjongcraft.flow.server.game.conclusion

import com.doublemoon1119.mahjongcraft.flow.common.concurrent.internal.concurrentMutableMap
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

/**
 * 正在由提交它的工作接續的本局收尾待完成流程，只存在記憶體中。
 *
 * - 一般流程在 [withScope] 範圍內寫入。寫入掛上待完成流程並被採用時，在權威狀態的交易鎖內登記，交給範圍接續。
 * - 恢復流程看到登記中的待完成流程時不接手，避免與提交它的工作搶著做同一步。登記只擋恢復搶先；能不能接手仍由各用例在交易內核對。
 * - 範圍結束時移除它登記的項目，之後恢復流程照常接手。伺服器重啟後沒有任何登記。
 */
class RoundConclusionClaims {
    /** 登記中的憑據。以憑據本身為鍵，移除只影響同一份憑據。 */
    private val claimed = concurrentMutableMap<RoundConclusionCredential, Unit>()

    /**
     * [game] 目前掛著的待完成流程是否登記中。
     *
     * @param game 讀到的對局。
     * @return 登記中時為 true。沒有帶實例的待完成流程時為 false。
     */
    fun isClaimed(game: Game): Boolean = game.pendingTransition is PendingGameTransition.Instanced && RoundConclusionCredential.of(game) in claimed

    /**
     * 在 [venueId] 的登記範圍內執行 [block]。
     *
     * - 外層已有同一場地、同一個登記表的範圍時，沿用外層的生命週期：由最外層結束時移除所有登記。
     * - 每一層只看得到自己期間提交的本局收尾（[RoundConclusionClaimScope.conclusions]：憑據與登記它的寫入讀到的桌況），由取得憑據的那一層接續。
     * - 範圍結束（含取消與失敗）時同步移除登記，不掛起。
     *
     * @param T 回傳型別。
     * @param venueId 場地。
     * @param block 範圍內的工作。
     * @return [block] 的結果。
     */
    suspend fun <T> withScope(venueId: Uuid, block: suspend (RoundConclusionClaimScope) -> T): T {
        val outer = currentCoroutineContext()[RoundConclusionClaimScope]?.takeIf { it.venueId == venueId && it.claims === this }
        val scope = RoundConclusionClaimScope(venueId = venueId, claims = this, lifetime = outer?.lifetime ?: RoundConclusionClaimScope.Lifetime())
        return try {
            withContext(scope) { block(scope) }
        } finally {
            if (outer == null) scope.lifetime.close(this)
        }
    }

    /**
     * 登記 [credential]。
     *
     * @param credential 被採用的寫入掛上的待完成流程。
     */
    internal fun add(credential: RoundConclusionCredential) {
        claimed[credential] = Unit
    }

    /**
     * 移除 [credential] 的登記。其他憑據的登記不受影響。
     *
     * @param credential 要移除的憑據。
     */
    internal fun remove(credential: RoundConclusionCredential) {
        claimed.remove(credential)
    }
}
