package com.doublemoon1119.mahjongcraft.flow.server.state

import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlin.concurrent.Volatile
import kotlin.uuid.Uuid

/**
 * 一次場地寫入的持有資格，只在 [VenueWriteSequence.write] 的區塊執行期間有效。
 *
 * - 只有執行區塊的協程本身可以使用。在 `withContext`、`coroutineScope`、`NonCancellable` 或子協程中，協程的 Job 不同，使用會失敗。
 *   權威提交留在區塊的協程中進行；切換到其他執行緒只做取樣或交棒，回來再核對。
 * - 區塊結束後失效，保存起來之後再用會失敗。交接步驟不得捕捉這個範圍。
 *
 * @property venueId 這次寫入的場地。
 * @property batch 這次寫入的交接批次。
 */
internal class VenueWriteScope internal constructor(
    val venueId: Uuid,
    private val batch: VenueHandoffBatch,
) {
    /** 執行區塊的協程 Job。 */
    @Volatile
    private var owner: Job? = null

    /** 區塊是否仍在執行。 */
    @Volatile
    private var active = true

    /**
     * 登記一個在本次寫入解鎖後執行的交接步驟。同一次寫入可登記多次，依登記順序執行。
     *
     * - 同一場地的交接依取得序列的順序，一批執行完才執行下一批；不同場地之間沒有順序。
     * - 呼叫端在提交後被取消時仍可登記；已登記的步驟交由序列處理，不受呼叫端取消影響。
     * - 步驟只攜帶不可變的提交結果與它接手的資源，不得捕捉這個範圍；需要新的寫入時以不等待的方式另行調度。
     * - 步驟從未開始時改呼叫 [onAbandoned]，例如序列被中止，或交接被取消、派送被拒絕。開始後由步驟自己交還接手的資源，
     *   例如在 finally 中。
     * - 步驟不得等待經由同一個序列排出的工作。
     *
     * @param name 步驟名稱，用於診斷。
     * @param onAbandoned 步驟從未開始時至多呼叫一次，交還步驟接手的資源。在交接的協程中同步呼叫，須快、不可阻塞、
     *   能跨執行緒使用，不得等待同一個序列或它衍生的工作。
     * @param step 交接步驟。
     * @throws IllegalStateException 不在持有者協程中，或寫入已結束。
     */
    suspend fun handOff(name: String, onAbandoned: (() -> Unit)? = null, step: suspend () -> Unit) {
        checkUsable(venueId)
        register(name, onAbandoned, step)
    }

    /**
     * 確認呼叫端是這次寫入的持有者，且寫入的場地是 [expectedVenueId]。
     *
     * @param expectedVenueId 預期的場地。
     * @throws IllegalStateException 寫入已結束、不在持有者協程中，或場地不符。
     */
    suspend fun checkUsable(expectedVenueId: Uuid) {
        check(active) { "Venue write has ended" }
        check(currentCoroutineContext()[Job] === owner) { "Venue write is used outside its holder" }
        check(expectedVenueId == venueId) { "Venue write belongs to another venue" }
    }

    /**
     * 確認呼叫端是持有者後，取得給同步提交通知使用的登記器。
     *
     * @return 綁定這次寫入的登記器。
     * @throws IllegalStateException 不在持有者協程中，或寫入已結束。
     */
    suspend fun commitRegistrar(): VenueCommitRegistrar {
        checkUsable(venueId)
        return VenueCommitRegistrar(this)
    }

    /**
     * 不檢查協程，直接加入批次。寫入已結束時批次已凍結，加入會失敗。
     *
     * @param name 步驟名稱。
     * @param onAbandoned 步驟從未開始時的回呼。
     * @param step 交接步驟。
     * @throws IllegalStateException 寫入已結束。
     */
    internal fun register(name: String, onAbandoned: (() -> Unit)?, step: suspend () -> Unit) {
        batch.add(VenueHandoffStep(name, onAbandoned, step))
    }

    /**
     * 綁定執行區塊的協程。
     *
     * @param job 執行區塊的協程 Job。
     */
    internal fun bind(job: Job?) {
        owner = job
    }

    /** 區塊結束：範圍失效，批次不再接受登記。 */
    internal fun end() {
        active = false
        batch.freeze()
    }
}
