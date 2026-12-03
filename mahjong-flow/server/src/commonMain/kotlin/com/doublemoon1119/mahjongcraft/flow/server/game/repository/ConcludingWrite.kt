package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionCredential

/**
 * 一筆權威寫入的結果，以及它被採用時新掛上的本局收尾待完成流程。
 *
 * @param T 寫入區塊的結果型別。
 * @property result 寫入區塊的結果。
 * @property credential 這筆寫入被採用且新掛上帶實例的待完成流程時的憑據。沒有時為 null。
 */
data class ConcludingWrite<T>(val result: T, val credential: RoundConclusionCredential?)
