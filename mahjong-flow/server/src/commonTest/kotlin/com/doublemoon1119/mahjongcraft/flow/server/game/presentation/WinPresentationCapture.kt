package com.doublemoon1119.mahjongcraft.flow.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.SettledWinPresentation
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import kotlin.uuid.Uuid

/**
 * 在 [venueId] 的登記範圍內執行 [block]，並在範圍結束前取走範圍內唯一一份憑據暫存的胡牌呈現。
 *
 * @param T 回傳型別。
 * @param venueId 場地。
 * @param block 範圍內的工作。
 * @return [block] 的結果與暫存的胡牌呈現。沒有憑據或沒有暫存時呈現為 null。
 */
internal suspend fun <T> WinPresentationHandoff.capturing(venueId: Uuid, block: suspend () -> T): Pair<T, SettledWinPresentation?> = RoundConclusionClaims().withScope(venueId) { scope ->
    val result = block()
    result to scope.credentials.singleOrNull()?.let(::take)
}
