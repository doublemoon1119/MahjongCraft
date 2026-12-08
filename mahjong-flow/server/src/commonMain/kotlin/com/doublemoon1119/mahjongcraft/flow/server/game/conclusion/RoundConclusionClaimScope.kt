package com.doublemoon1119.mahjongcraft.flow.server.game.conclusion

import com.doublemoon1119.mahjongcraft.flow.common.concurrent.internal.concurrentMutableMap
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlinx.coroutines.currentCoroutineContext
import kotlin.concurrent.Volatile
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.uuid.Uuid

/**
 * 一般流程在一個場地上的登記範圍，由 [RoundConclusionClaims.withScope] 建立，放在協程情境中。
 *
 * 範圍內被採用的寫入掛上本局收尾待完成流程時，權威狀態在交易鎖內呼叫 [accept]，把憑據登記到 [claims]，連同這筆寫入的交易讀到的桌況交給這一層。
 *
 * @property venueId 場地。
 * @property claims 共用的登記表。
 * @property lifetime 與外層共用的生命週期。
 */
class RoundConclusionClaimScope internal constructor(
    val venueId: Uuid,
    internal val claims: RoundConclusionClaims,
    internal val lifetime: Lifetime,
) : AbstractCoroutineContextElement(RoundConclusionClaimScope) {
    /** 在協程情境中找出範圍的鍵。 */
    companion object Key : CoroutineContext.Key<RoundConclusionClaimScope>

    /** 這一層期間提交的本局收尾與提交順序。 */
    private val accepted = concurrentMutableMap<RoundConclusionCredential, Pair<Long, ClaimedRoundConclusion>>()

    /** 下一個提交順序。 */
    @Volatile
    private var nextOrder = 0L

    /** 這一層期間提交的本局收尾，依提交順序。 */
    val conclusions: List<ClaimedRoundConclusion>
        get() = accepted.values.sortedBy { it.first }.map { it.second }

    /** 這一層期間提交的憑據，依提交順序。 */
    val credentials: List<RoundConclusionCredential>
        get() = conclusions.map(ClaimedRoundConclusion::credential)

    /**
     * 這個範圍（含共用生命週期的各層）是否登記了 [credential]，而且還沒有結束。
     *
     * @param credential 要確認的憑據。
     * @return 仍登記中時為 true。
     */
    fun holds(credential: RoundConclusionCredential): Boolean = lifetime.holds(credential)

    /**
     * 採用掛上待完成流程的寫入後登記 [credential]。在權威狀態的交易鎖內同步呼叫。
     *
     * - 生命週期已結束時不留下登記。
     * - [PendingGameTransition.ResolveExhaustedWall] 只記在這一層讓命令返回後接續，不登記到 [claims]：恢復流程不必等命令，隨時可以接手。
     *
     * @param credential 被採用的寫入掛上的待完成流程。
     * @param previousTableState 這筆寫入的交易讀到的桌況。
     */
    internal fun accept(credential: RoundConclusionCredential, previousTableState: TableState) {
        if (credential.venueId != venueId) return
        accepted[credential] = nextOrder++ to ClaimedRoundConclusion(credential, previousTableState)
        if (credential.transition is PendingGameTransition.ResolveExhaustedWall) return
        claims.add(credential)
        lifetime.add(credential, claims)
    }

    /**
     * 數個巢狀範圍共用的生命週期，由最外層結束。
     */
    internal class Lifetime {
        /** 是否已結束。 */
        @Volatile
        private var closed = false

        /** 各層登記的憑據。 */
        private val credentials = concurrentMutableMap<RoundConclusionCredential, Unit>()

        /** 結束時要執行的清理，例如丟棄暫存的呈現。 */
        private val closeActions = concurrentMutableMap<Any, () -> Unit>()

        /**
         * 記下登記。已結束時立即撤回。
         *
         * @param credential 憑據。
         * @param claims 登記表。
         */
        fun add(credential: RoundConclusionCredential, claims: RoundConclusionClaims) {
            credentials[credential] = Unit
            if (closed) {
                credentials.remove(credential)
                claims.remove(credential)
            }
        }

        /**
         * 是否仍登記 [credential]。
         *
         * @param credential 憑據。
         * @return 未結束且登記中時為 true。
         */
        fun holds(credential: RoundConclusionCredential): Boolean = !closed && credential in credentials

        /**
         * 登記結束時的清理。已結束時立即執行。
         *
         * @param key 清理的鍵，同一鍵只保留最後一個。
         * @param action 清理動作，須快且不可掛起。
         * @return 已結束而立即執行時為 false。
         */
        fun onClose(key: Any, action: () -> Unit): Boolean {
            closeActions[key] = action
            if (!closed) return true
            closeActions.remove(key)?.invoke()
            return false
        }

        /**
         * 結束：移除各層的登記並執行清理。
         *
         * @param claims 登記表。
         */
        fun close(claims: RoundConclusionClaims) {
            closed = true
            credentials.keys.toList().forEach { credential ->
                credentials.remove(credential)
                claims.remove(credential)
            }
            closeActions.keys.toList().forEach { key -> closeActions.remove(key)?.invoke() }
        }
    }
}

/**
 * 目前協程情境中 [venueId] 的登記範圍。
 *
 * @param venueId 場地。
 * @return 範圍。沒有時為 null。
 */
internal suspend fun currentRoundConclusionClaimScope(venueId: Uuid): RoundConclusionClaimScope? = currentCoroutineContext()[RoundConclusionClaimScope]?.takeIf { it.venueId == venueId }
