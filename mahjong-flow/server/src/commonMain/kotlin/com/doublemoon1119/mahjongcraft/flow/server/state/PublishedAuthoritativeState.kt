package com.doublemoon1119.mahjongcraft.flow.server.state

import kotlin.uuid.Uuid

/**
 * 一次發布的權威狀態與它所屬的載入代數。
 *
 * 各欄位在同一個寫入點一起替換，讀一次就得到一致的配對：依同一份樣本算出的內容，不會把載入前後的狀態與代數混在一起。
 *
 * @property loadGeneration 這份狀態所屬的載入代數。每次載入替換權威狀態時加一。
 * @property snapshot 權威狀態。
 * @property arrivalSequences [snapshot] 中每個場地目前對局的到場序號。
 *   - 對局以新的場次出現在場地上時，從 store 生命週期內遞增的計數取得，之後在場地上的期間保持不變。
 *   - 同一場地較晚到場的一場，到場序號一定較大。
 *   - 載入時依場地順序為讀到的對局重新指定。
 */
data class PublishedAuthoritativeState(
    val loadGeneration: Long,
    val snapshot: AuthoritativeStateSnapshot,
    val arrivalSequences: Map<Uuid, Long>,
)
