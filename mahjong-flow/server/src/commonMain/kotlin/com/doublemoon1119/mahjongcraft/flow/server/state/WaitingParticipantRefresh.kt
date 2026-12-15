package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room

/**
 * 不等待地在權威交易鎖內，確認 [expected] 的場地仍是同一個等待房間時執行 [refresh]，例如存檔前更新等候中玩家的外觀。
 * 不修改權威內容。
 *
 * - [refresh] 在鎖內執行，可以比對房間之外的綁定（例如存檔的 session）並更新權威內容之外的資料。
 * - 已有其他交易進行中，或權威執行期已結束時不執行，回報 false。
 *
 * @param expected 預檢時讀到的等待房間；鎖內的房間要與它相同。
 * @param refresh 鎖內執行的更新，傳入目前的權威狀態。
 * @return [refresh] 的結果；房間已不同、忙碌或執行期已結束時為 false。
 */
suspend fun AuthoritativeStateStore.tryRefreshWaitingParticipant(expected: Room, refresh: (AuthoritativeStateSnapshot) -> Boolean): Boolean = try {
    update(waitForLock = false) { current ->
        AuthoritativeStateUpdate(current, current.rooms[expected.id] == expected && refresh(current))
    }
} catch (_: AuthoritativeStateBusyException) {
    false
} catch (_: AuthoritativeRuntimeEndedException) {
    false
}
