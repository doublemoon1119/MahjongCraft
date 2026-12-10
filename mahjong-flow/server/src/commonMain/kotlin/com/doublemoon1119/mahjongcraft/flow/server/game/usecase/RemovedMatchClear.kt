package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.server.game.service.CleanupSteps
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import kotlin.uuid.Uuid

/**
 * 移除一場對局的交易採用時，在仍持有場地寫入的釋放回呼中交出被移除的場次（見 [GamePresentationPublisher.clearRemovedMatch]），
 * 讓清桌排在同場地之後的寫入之前。
 *
 * - 清桌的結果（正常返回或丟出的任何失敗）由這個物件保留，不交給權威狀態的通用回呼處理。
 * - 持有結束後由呼叫端重放：在原本的收尾步驟位置經 [replay]，或直接 [rethrow]。
 * - 一個實例只服務一筆交易。
 *
 * @property presentation 清除舊對局呈現的出口。
 * @property venueId 對局所在的場地。
 * @property matchId 被移除的場次。
 */
class RemovedMatchClear(
    private val presentation: GamePresentationPublisher,
    private val venueId: Uuid,
    private val matchId: Uuid,
) {
    /** 清桌是否已經執行。 */
    private var cleared = false

    /** 清桌丟出的失敗。 */
    private var failure: Throwable? = null

    /**
     * 交給 [AuthoritativeStateUpdate.afterReleased] 的回呼：採用時同步清桌並保留結果。
     *
     * @return 釋放回呼。
     */
    fun afterReleased(): (AuthoritativeStateSnapshot) -> (() -> Unit) = { { clear() } }

    /**
     * 在收尾步驟中重放清桌的結果，失敗依 [CleanupSteps.step] 的規則歸屬這一步。
     *
     * @param steps 本次收尾的步驟執行器。
     */
    internal suspend fun replay(steps: CleanupSteps) {
        steps.step(STEP_NAME) { rethrow() }
    }

    /**
     * 原樣丟出清桌丟出的失敗；正常清桌時直接返回。
     *
     * @throws IllegalStateException 交易沒有採用、清桌沒有執行時。
     */
    fun rethrow() {
        check(cleared) { "Removed match $matchId at $venueId was not cleared" }
        failure?.let { throw it }
    }

    /** 清桌並保留結果。 */
    @Suppress("TooGenericExceptionCaught") // 任何失敗都保留下來，在持有結束後於原本的位置重放。
    private fun clear() {
        cleared = true
        try {
            presentation.clearRemovedMatch(venueId, matchId)
        } catch (thrown: Throwable) {
            failure = thrown
        }
    }

    private companion object {
        /** 收尾步驟名稱。 */
        const val STEP_NAME = "clear-removed-match"
    }
}
