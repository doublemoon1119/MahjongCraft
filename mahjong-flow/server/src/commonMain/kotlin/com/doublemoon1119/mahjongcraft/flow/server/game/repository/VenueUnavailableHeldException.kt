package com.doublemoon1119.mahjongcraft.flow.server.game.repository

import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueUnavailableException
import kotlin.uuid.Uuid

/**
 * 對局寫入因場地不可用被拒，這筆寫入沒有發生，見 [VenueUnavailableException]。推進流程把它當成被取代而停下，不是規則失敗，
 * 不中止對局，也不改送後備命令；場地恢復可用後重新讀取並接續。
 *
 * @param venueId 不可用的場地。
 * @param cause 寫入入口丟出的例外。由測試模擬時為 null。
 */
internal class VenueUnavailableHeldException(venueId: Uuid, cause: VenueUnavailableException? = null) : VenueWorkSupersededException("Venue $venueId is unavailable; the write did not happen", cause)

/**
 * 執行一筆對局寫入，場地不可用時改丟 [VenueUnavailableHeldException]。
 *
 * @param T 結果型別。
 * @param write 寫入。
 * @return [write] 的結果。
 */
internal inline fun <T> holdingWhenUnavailable(write: () -> T): T = try {
    write()
} catch (unavailable: VenueUnavailableException) {
    throw VenueUnavailableHeldException(unavailable.venueId, unavailable)
}
