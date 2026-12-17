package com.doublemoon1119.mahjongcraft.flow.server.state.venue

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import kotlin.uuid.Uuid

/**
 * 測試直接寫入一個場地：取得 [venueId] 的寫入，把證明附在交易上。要求寫入證明的儲存區只接受改變 [venueId] 的交易。
 *
 * @param T 交易結果型別。
 * @param venueId 交易改變的場地。
 * @param block 交易內容，見 [AuthoritativeStateStore.update]。
 * @return 交易結果。
 */
suspend fun <T> AuthoritativeStateStore.updateVenue(
    venueId: Uuid,
    block: suspend (AuthoritativeStateSnapshot) -> AuthoritativeStateUpdate<T>,
): T = writeVenue(venueId) { proof -> update(held = proof, block = block) }
