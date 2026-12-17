package com.doublemoon1119.mahjongcraft.flow.server.state.venue

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.PublishedAuthoritativeState
import kotlin.uuid.Uuid

/**
 * 一個場地的對局在某一刻的版本，由 [AuthoritativeStateStore] 配發。
 *
 * - 場地的對局實際改變時（出現、移除、換成不同內容）換新版本，改回原本的內容也是新版本。
 * - 只在配發它的 store 內有意義：不同 store 的版本一律不相等，同一個 store 重新載入後，之前配發的版本也都不再相等。
 * - 場地沒有對局時同樣有版本，對局移除後再出現同一個場地也會得到新版本。
 * - 不同場地的版本一律不相等。
 * - 只存在執行期，不保存。
 *
 * @property store 配發的 store 身分。
 * @property epoch 配發時 store 的載入代數。
 * @property venueId 場地。
 * @property value 場地在這一代的版本序號。
 */
internal data class VenueGameVersion(
    private val store: Any,
    private val epoch: Long,
    val venueId: Uuid,
    private val value: Long,
) {
    /** 配發時 store 的載入代數，與 [PublishedAuthoritativeState.loadGeneration] 相同。 */
    val loadGeneration: Long
        get() = epoch

    /**
     * 判斷兩個版本是否出自同一個 store 的同一次載入、同一個場地，不比較版本序號。
     *
     * @param other 另一個版本。
     * @return 相同時為 true。
     */
    fun isSameGenerationOf(other: VenueGameVersion): Boolean = store == other.store && epoch == other.epoch && venueId == other.venueId
}
