package com.doublemoon1119.mahjongcraft.flow.server.state

import kotlin.uuid.Uuid

/**
 * 讓權威提交的同步通知替一次寫入登記交接。由 [VenueWriteScope.commitRegistrar] 在持有者協程中驗證後取得。
 *
 * - 只能在取得它的那次寫入仍持有序列時使用，例如同一次受控交易的同步提交通知。寫入結束後登記會失敗。
 * - 只限受控的內部路徑使用：不得保存、交給其他工作或並行登記。
 *
 * @property scope 取得登記器的寫入範圍。
 */
internal class VenueCommitRegistrar internal constructor(private val scope: VenueWriteScope) {
    /**
     * 登記一個交接步驟，規則同 [VenueWriteScope.handOff]。
     *
     * @param venueId 預期的場地。與取得登記器的寫入不同時失敗。
     * @param name 步驟名稱，用於診斷。
     * @param onAbandoned 步驟從未開始時至多呼叫一次，交還步驟接手的資源。
     * @param step 交接步驟。
     * @throws IllegalStateException 寫入已結束或場地不符。
     */
    fun register(venueId: Uuid, name: String, onAbandoned: (() -> Unit)? = null, step: suspend () -> Unit) {
        check(venueId == scope.venueId) { "Commit registrar belongs to another venue" }
        scope.register(name, onAbandoned, step)
    }
}
