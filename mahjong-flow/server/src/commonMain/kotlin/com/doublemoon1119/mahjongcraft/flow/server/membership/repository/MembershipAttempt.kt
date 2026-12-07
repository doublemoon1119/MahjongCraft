package com.doublemoon1119.mahjongcraft.flow.server.membership.repository

import kotlin.uuid.Uuid

/**
 * 占用場地期間執行一項工作的結果。
 *
 * @param T 工作的結果型別。
 */
sealed interface MembershipAttempt<out T> {
    /**
     * 玩家已占用其他場地，工作沒有執行。
     *
     * @property venueId 玩家目前占用的場地。
     */
    data class HeldElsewhere(val venueId: Uuid) : MembershipAttempt<Nothing>

    /**
     * 工作已執行完畢。
     *
     * @property result 工作的結果。
     */
    data class Completed<out T>(val result: T) : MembershipAttempt<T>
}
