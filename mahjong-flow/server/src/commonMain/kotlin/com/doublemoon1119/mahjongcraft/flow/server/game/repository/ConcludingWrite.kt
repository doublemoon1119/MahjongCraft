package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionCredential
import kotlin.uuid.Uuid

/**
 * 一筆權威寫入的結果，以及它被採用時新掛上的本局收尾待完成流程。
 *
 * @param T 寫入區塊的結果型別。
 * @property result 寫入區塊的結果。
 * @property credential 這筆寫入被採用且新掛上帶實例的待完成流程時的憑據。沒有時為 null。
 * @property matchId 這筆寫入的對局所屬的場次：寫入後的對局，移除時為交易讀到的對局。讀寫都沒有對局時為 null。
 *   呈現這筆寫入的結果時用它標明場次，不另外按場地讀取。
 * @property openingGeneration 與 [matchId] 取自同一份對局的開局世代。讀寫都沒有對局時為 null。
 *   呈現這筆寫入的結果時用它標明開局。
 */
data class ConcludingWrite<T>(
    val result: T,
    val credential: RoundConclusionCredential?,
    val matchId: Uuid?,
    val openingGeneration: Long?,
)
