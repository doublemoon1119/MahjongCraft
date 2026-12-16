package com.doublemoon1119.mahjongcraft.flow.server.state.result

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.PublishedAuthoritativeState

/**
 * 一筆交易提交時的發行者：哪一個 [AuthoritativeStateStore] 的哪一次載入。以 [AuthoritativeStateStore.publishedFrom]
 * 比對，store 實例與載入代數都要相同；不同 store 的同一個載入代數數字不相等。
 *
 * @property owner 發行的 store 的身分。
 * @property loadGeneration 提交時的載入代數，見 [PublishedAuthoritativeState.loadGeneration]。
 */
class MatchOrigin internal constructor(
    internal val owner: Any,
    val loadGeneration: Long,
)
