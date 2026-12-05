package com.doublemoon1119.mahjongcraft.flow.server.state

/**
 * 一次發布的權威狀態與它所屬的載入代數。
 *
 * 兩者在同一個寫入點一起替換，讀一次就得到一致的配對：依同一份樣本算出的內容，不會把載入前後的狀態與代數混在一起。
 *
 * @property loadGeneration 這份狀態所屬的載入代數。每次載入替換權威狀態時加一。
 * @property snapshot 權威狀態。
 */
data class PublishedAuthoritativeState(
    val loadGeneration: Long,
    val snapshot: AuthoritativeStateSnapshot,
)
