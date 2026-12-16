package com.doublemoon1119.mahjongcraft.flow.server.state.venue

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.uuid.Uuid

/**
 * 一筆權威交易改變了一個場地的對局。
 *
 * @property venueId 場地。
 * @property before 交易前的對局。原本沒有對局時為 null。
 * @property after 交易後的對局。對局被移除（例如回到房間）時為 null。
 * @property beforeVersion [before] 的版本。
 * @property afterVersion [after] 的版本。
 * @property kind 這筆寫入的種類。
 */
internal data class VenueCommitReceipt(
    val venueId: Uuid,
    val before: Game?,
    val after: Game?,
    val beforeVersion: VenueGameVersion,
    val afterVersion: VenueGameVersion,
    val kind: VenueWriteKind,
) {
    /** 交易後的對局與版本。 */
    val afterImage: VersionedGame get() = VersionedGame(after, afterVersion)
}

/**
 * 接收交易改變了哪些場地的對局。放在呼叫 [AuthoritativeStateStore.update] 的協程情境中。
 *
 * - 新狀態採用後，在任何其他提交後通知之前，依場地收到這筆交易的回執。對局沒有改變（包括換成內容相同的副本）的場地沒有回執。
 * - 在交易鎖內同步呼叫：須快、不可掛起、不得重入權威狀態，也不應丟出例外。丟出時依提交後通知的失敗規則處理，
 *   交易照常提交，見 [AuthoritativeStateStore.update]。
 */
internal abstract class CommitReceiptSink : AbstractCoroutineContextElement(Key) {
    /** 在協程情境中找出接收者的鍵。 */
    companion object Key : CoroutineContext.Key<CommitReceiptSink>

    /**
     * 接收一個場地的回執。
     *
     * @param receipt 回執。
     */
    abstract fun onCommitted(receipt: VenueCommitReceipt)
}

/**
 * 執行 [block]，期間在這個協程情境提交的交易回執依序交給 [onReceipt]，再交給外層原本的接收者。
 *
 * - [block] 內再收集時，內層先收到，外層照樣收到。
 * - 呼叫端不得讓權威寫入逸出 [block]，例如在 [block] 內啟動、之後才提交的工作；這類寫入的回執不保證歸屬。
 * - [block] 結束之後，這一層不再把回執交給 [onReceipt]，只略過這一層；外層原本的接收者照常收到。
 * - [onReceipt] 與 [CommitReceiptSink.onCommitted] 一樣在交易鎖內同步呼叫，須快、不可掛起、不得重入權威狀態。
 *
 * @param T [block] 的結果型別。
 * @param onReceipt 接收回執。
 * @param block 要收集回執的工作。
 * @return [block] 的結果。
 */
internal suspend fun <T> collectingCommitReceipts(onReceipt: (VenueCommitReceipt) -> Unit, block: suspend () -> T): T {
    val sink = ForwardingCommitReceiptSink(onReceipt = onReceipt, outer = currentCoroutineContext()[CommitReceiptSink])
    return try {
        withContext(sink) { block() }
    } finally {
        sink.close()
    }
}

/**
 * [collectingCommitReceipts] 的接收者。關閉前交給 [onReceipt]，之後只交給 [outer]。
 *
 * @property onReceipt 收集期間的接收者。
 * @property outer 外層原本的接收者。
 */
private class ForwardingCommitReceiptSink(
    private val onReceipt: (VenueCommitReceipt) -> Unit,
    private val outer: CommitReceiptSink?,
) : CommitReceiptSink() {
    /** 收集是否仍在進行。 */
    @Volatile
    private var open = true

    override fun onCommitted(receipt: VenueCommitReceipt) {
        try {
            if (open) onReceipt(receipt)
        } finally {
            outer?.onCommitted(receipt)
        }
    }

    /** 結束收集。 */
    fun close() {
        open = false
    }
}
