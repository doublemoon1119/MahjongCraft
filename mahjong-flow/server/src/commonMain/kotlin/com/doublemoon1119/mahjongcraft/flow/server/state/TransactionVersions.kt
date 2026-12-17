package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueGameVersion
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import kotlin.uuid.Uuid

/** 交易鎖內查詢交易前各場地對局版本的入口，只在 [AuthoritativeStateStore.updateVersioned] 的區塊執行期間有效。 */
internal fun interface TransactionVersions {
    /**
     * 取得場地在交易前的對局版本。
     *
     * @param venueId 場地。
     * @return 版本。
     */
    fun versionOf(venueId: Uuid): VenueGameVersion

    /**
     * 取得場地在交易前的對局與版本。
     *
     * @param state 交易讀到的狀態。
     * @param venueId 場地。
     * @return 對局與版本。
     */
    fun versioned(state: AuthoritativeStateSnapshot, venueId: Uuid): VersionedGame = VersionedGame(state.games[venueId], versionOf(venueId))
}
