package com.doublemoon1119.mahjongcraft.flow.server.state.venue

import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlin.concurrent.Volatile
import kotlin.uuid.Uuid

/**
 * 一次場地寫入的證明：呼叫端持有 [venueId] 的寫入，只在取得它的區塊執行期間有效。
 *
 * - 由 [VenueWriteAccess] 在取得場地寫入時建立，綁定執行階段租約、場地與執行區塊的協程 Job。
 * - 只有執行區塊的協程本身可以使用。在 `withContext`、`NonCancellable` 或子協程中，協程的 Job 不同，使用會失敗。
 * - 區塊結束後失效，保存起來之後再用會失敗。
 * - 持有證明的區塊呼叫倉庫時，把證明交給倉庫的已持有入口；不交時倉庫會再取得同一個場地而失敗。
 *
 * @property lease 取得證明時的執行階段租約。
 * @property venueId 證明涵蓋的場地。
 */
class VenueWriteProof internal constructor(
    internal val lease: VenueWriteLease,
    val venueId: Uuid,
) {
    /** 執行區塊的協程 Job。 */
    @Volatile
    private var owner: Job? = null

    /** 區塊是否仍在執行。 */
    @Volatile
    private var active = true

    /**
     * 確認呼叫端是這次寫入的持有者，且證明涵蓋 [expectedVenueId]。
     *
     * @param expectedVenueId 要寫入的場地。
     * @throws IllegalStateException 寫入已結束、不在持有者協程中，或場地不符。
     */
    internal suspend fun checkUsable(expectedVenueId: Uuid) {
        check(active) { "Venue write has ended" }
        check(currentCoroutineContext()[Job] === owner) { "Venue write is used outside its holder" }
        check(expectedVenueId == venueId) { "Venue write belongs to another venue" }
    }

    /**
     * 綁定執行區塊的協程。
     *
     * @param job 執行區塊的協程 Job。
     */
    internal fun bind(job: Job?) {
        owner = job
    }

    /** 區塊結束，證明失效。 */
    internal fun end() {
        active = false
    }
}
