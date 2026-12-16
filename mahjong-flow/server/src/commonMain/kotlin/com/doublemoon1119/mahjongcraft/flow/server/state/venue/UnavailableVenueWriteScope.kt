package com.doublemoon1119.mahjongcraft.flow.server.state.venue

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * 協程情境中標明之後的交易屬於場地不可用時仍可寫入的操作，給經過倉庫、無法直接設定
 * [AuthoritativeStateUpdate.unavailableVenueWrite] 的寫入使用，見 [allowingUnavailableVenue]。
 *
 * @property write 這些交易的操作。
 */
internal class UnavailableVenueWriteScope(val write: UnavailableVenueWrite) : AbstractCoroutineContextElement(Key) {
    /** 情境索引鍵。 */
    companion object Key : CoroutineContext.Key<UnavailableVenueWriteScope>
}

/**
 * 在 [block] 內的交易沒有自己標明時，都視為 [write]，場地不可用時照常寫入。
 *
 * @param T 結果型別。
 * @param write 操作。
 * @param block 要執行的寫入。
 * @return [block] 的結果。
 */
internal suspend fun <T> allowingUnavailableVenue(write: UnavailableVenueWrite, block: suspend () -> T): T = withContext(UnavailableVenueWriteScope(write)) { block() }
