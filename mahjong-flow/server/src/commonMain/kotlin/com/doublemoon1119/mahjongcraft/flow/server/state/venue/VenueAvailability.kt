package com.doublemoon1119.mahjongcraft.flow.server.state.venue

import kotlin.uuid.Uuid

/**
 * 場地目前能不能接受改變房間或對局的寫入。例如場地的桌子不見時不可用，對局暫停到桌子回來。
 *
 * 在交易鎖內呼叫：須快、不可掛起、不得重入權威狀態。
 */
fun interface VenueAvailability {
    /**
     * 場地是否可用。
     *
     * @param venueId 場地識別碼。
     * @return 可用時為 true。
     */
    fun isAvailable(venueId: Uuid): Boolean

    companion object {
        /** 每個場地都可用。沒有平台回報時使用，例如無頭執行與測試。 */
        val ALWAYS: VenueAvailability = VenueAvailability { true }
    }
}
