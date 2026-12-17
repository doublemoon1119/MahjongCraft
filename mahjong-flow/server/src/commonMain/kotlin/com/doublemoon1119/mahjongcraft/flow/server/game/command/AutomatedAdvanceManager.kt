package com.doublemoon1119.mahjongcraft.flow.server.game.command

import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomatedAdvanceFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomatedAdvanceFollowUp
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomatedRoundOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.uuid.Uuid

/**
 * 每一局同一時間只有一個自動推進：所有驅動自動操作的入口都向這裡請求，不直接驅動。
 *
 * - [request]：這一局已在推進時，只標記「需要再推進一輪」並返回。否則登記這一局並在 [scope] 上以 [dispatcher] 啟動推進協程，
 *   不等待該工作完成。是否會在呼叫返回前開始或完成，取決於調度器。立即執行的調度器可能在首次掛起前同步執行推進本文。推進協程
 *   每一輪結束時檢查標記，有標記就再推進一輪，因此不會漏掉推進期間的請求。
 * - [runExclusive]：在呼叫端協程中執行一段推進（例如逐步推進的離線對局）。這一局已在推進時略過。執行期間收到的 [request]
 *   在它結束後才推進。
 *
 * 場次：
 *
 * - 請求可以指定場次（[request] 的 `matchId`），例如開局或控制變更採用的那一場；這次請求帶動的推進只推進那一場，場地已換成
 *   另一場時不推進。沒有指定時推進場地目前的那一場。
 * - 推進期間收到的請求合併成下一輪：任一請求沒有指定場次時不限場次，否則只推進其中一場。
 * - 一輪推進要求立即再推進時，下一輪只推進這一輪選定的那一場。
 *
 * 登記：
 *
 * - 登記在啟動協程之前完成，避免協程尚未開始時重複排入。
 * - 釋放不依賴推進本文。協程建立時立即登記完成回呼，由回呼依登記的識別碼清除，所以協程在開始前就被取消時也會釋放。
 * - 清除以識別碼比對，重複清除不會影響之後的登記。
 * - 完成回呼可能在任何執行緒上觸發，登記以原子操作保護。
 *
 * 失敗與 session：
 *
 * - 一局推進失敗時交給 [failureReporter]，不再追加這一輪選定的場次，不影響其他局；推進期間收到的請求照常補跑。取消會照常往外傳。
 * - [startSession] 只清空登記、不取消舊 session 的工作。舊工作仍可能繼續推進，並與新 session 對同一局的推進重疊。
 *   若不允許重疊，呼叫端須先取消或等待舊工作結束，再開始新 session。
 * - 舊 session 的協程結束時因識別碼不同，不會清掉新 session 的登記。
 * - [stopSession] 之後不再開始新的推進：[request] 與 [runExclusive] 直接略過，進行中的推進做完目前這一輪就結束。
 *   持續推進的對局（例如全由 AI 操控）因此不會讓等待推進結束的呼叫端一直等下去。
 * - [startSession] 重新開始接受推進。
 *
 * @property scope 啟動推進協程的作用域，由呼叫端配合目前執行階段管理生命週期。
 * @property dispatcher 執行權威流程的調度器。
 * @property advanceOnce 推進一局一輪的內容。第二個參數是這一輪接受的場次（null 表示不限）；回傳需要立即再推進一輪時
 *   那一輪選定的場次，不需要時為 null。
 * @property failureReporter 接收推進失敗的情況。
 */
@OptIn(ExperimentalAtomicApi::class)
class AutomatedAdvanceManager(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val advanceOnce: suspend (Uuid, Set<Uuid>?) -> Uuid?,
    private val failureReporter: AutomatedAdvanceFailureReporter,
) {
    /** 每局目前的推進。 */
    private val advances = AtomicReference<Map<Uuid, Advance>>(emptyMap())

    /** 接受推進的狀態。[close] 之後不再改變。 */
    private val admission = AtomicReference(Admission.ACCEPTING)

    /** 是否接受新的推進。[stopSession] 後為 false，直到下一次 [startSession]；[close] 後一直為 false。 */
    private val accepting: Boolean
        get() = admission.load() == Admission.ACCEPTING

    /**
     * 請求推進 [gameId]，不等待推進完成。
     *
     * @param gameId 要推進的遊戲。
     * @param matchId 只推進這一場。null 時推進場地目前的那一場。
     */
    fun request(gameId: Uuid, matchId: Uuid? = null) {
        requestAccepting(gameId, matchId?.let(::setOf))
    }

    /**
     * 請求推進 [gameId]，下一輪只接受 [accepted] 中的場次。
     *
     * @param gameId 要推進的遊戲。
     * @param accepted 接受的場次。null 表示不限。
     */
    private fun requestAccepting(gameId: Uuid, accepted: Set<Uuid>?) {
        if (!accepting) return
        val registration = Advance(accepted = Accepted(accepted))
        if (!claimOrMarkRerun(gameId, registration)) return
        val job = scope.launch(dispatcher) { runRequested(gameId, registration) }
        job.invokeOnCompletion { release(gameId, registration) }
    }

    /**
     * 在呼叫端協程中執行 [block] 推進 [gameId]。這一局已在推進時不執行。
     *
     * @param T [block] 的回傳型別。
     * @param gameId 要推進的遊戲。
     * @param block 推進的內容。
     * @return [block] 的結果。這一局已在推進或已停止接受推進時為 null。
     */
    suspend fun <T> runExclusive(gameId: Uuid, block: suspend () -> T): T? {
        if (!accepting) return null
        // 執行期間收到的請求才決定之後補跑的場次。
        val registration = Advance(accepted = Accepted.NONE)
        if (!claim(gameId, registration)) return null
        try {
            return block()
        } finally {
            releaseAndTakeRerun(gameId, registration)?.let { accepted -> requestAccepting(gameId, accepted.matches) }
        }
    }

    /**
     * [gameId] 目前是否正在推進。
     *
     * @param gameId 要查詢的遊戲。
     */
    fun isAdvancing(gameId: Uuid): Boolean = gameId in advances.load()

    /** @return 有任何對局已登記推進（排隊中、執行中或等待重跑）時為 true。 */
    fun isAnyAdvancing(): Boolean = advances.load().isNotEmpty()

    /** 開始新的執行階段、清空登記並重新接受推進。不會取消先前的工作，呼叫端須另外管理其生命週期。[close] 之後不做事。 */
    fun startSession() {
        if (admission.load() == Admission.CLOSED) return
        advances.store(emptyMap())
        // 只從停止轉為接受：並行的 close 已經生效時不重新接受，中間也不會有接受的瞬間。
        admission.compareAndSet(Admission.STOPPED, Admission.ACCEPTING)
    }

    /** 停止接受新的推進。進行中的推進做完目前這一輪就結束，不取消工作。 */
    fun stopSession() {
        admission.compareAndSet(Admission.ACCEPTING, Admission.STOPPED)
    }

    /**
     * 停止接受新的推進，之後 [startSession] 也不會重新接受。進行中的推進與 [stopSession] 相同，做完目前這一輪就結束。
     * 可從任何執行緒呼叫。
     *
     * 已經通過檢查的請求不保證被拒絕；它們屬於呼叫端或 [scope] 的工作，由那邊等待結束。
     */
    fun close() {
        admission.store(Admission.CLOSED)
    }

    /** 接受推進的狀態。 */
    private enum class Admission {
        /** 接受新的推進。 */
        ACCEPTING,

        /** 本次 session 停止接受，下一次 [startSession] 重新接受。 */
        STOPPED,

        /** 不再接受，之後也不會重新接受。 */
        CLOSED,
    }

    /**
     * 推進直到沒有新的請求。每輪開始前清除標記，結束時沒有標記才釋放登記。
     *
     * @param gameId 要推進的遊戲。
     * @param registration 本次推進持有的登記。
     */
    private suspend fun runRequested(gameId: Uuid, registration: Advance) {
        // 上一輪要求再推進時選定的場次。
        var followUp: Accepted = Accepted.NONE
        do {
            if (!accepting) return
            var accepted = Accepted.NONE
            if (!update(gameId, registration) { taken ->
                    accepted = taken.accepted + followUp
                    taken.copy(rerun = false, accepted = Accepted.NONE)
                }
            ) {
                return
            }
            val again = try {
                advanceOnce(gameId, accepted.matches)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                failureReporter.onAdvanceFailed(gameId, error)
                // 失敗的這一輪不再追加，但期間收到的請求（例如取代這一場的新場次）仍要補跑。
                null
            }
            followUp = again?.let { Accepted(setOf(it)) } ?: Accepted.NONE
        } while (again != null || !releaseIfIdle(gameId, registration))
    }

    /**
     * 嘗試登記推進。已有登記時標記需要再推進一輪。
     *
     * @param gameId 要推進的遊戲。
     * @param advance 欲建立的登記。
     * @return 是否成功建立新登記。
     */
    private fun claimOrMarkRerun(gameId: Uuid, advance: Advance): Boolean {
        while (true) {
            val current = advances.load()
            val existing = current[gameId]
            val next = if (existing == null) {
                current + (gameId to advance)
            } else {
                current + (gameId to existing.copy(rerun = true, accepted = existing.accepted + advance.accepted))
            }
            if (advances.compareAndSet(current, next)) return existing == null
        }
    }

    /**
     * 只在這一局沒有登記時建立登記。
     *
     * @param gameId 要推進的遊戲。
     * @param advance 欲建立的登記。
     * @return 是否成功建立登記。
     */
    private fun claim(gameId: Uuid, advance: Advance): Boolean {
        while (true) {
            val current = advances.load()
            if (gameId in current) return false
            if (advances.compareAndSet(current, current + (gameId to advance))) return true
        }
    }

    /**
     * 在沒有補跑請求時釋放自己的登記。
     *
     * @param gameId 要檢查的遊戲。
     * @param advance 預期持有的登記。
     * @return 登記已釋放或已不屬於本次推進時為 true。仍有補跑請求時為 false。
     */
    private fun releaseIfIdle(gameId: Uuid, advance: Advance): Boolean {
        while (true) {
            val current = advances.load()
            val existing = current[gameId]
            if (existing == null || existing.id !== advance.id) return true
            if (existing.rerun) return false
            if (advances.compareAndSet(current, current - gameId)) return true
        }
    }

    /**
     * 釋放自己的登記並取出補跑狀態。
     *
     * @param gameId 要釋放的遊戲。
     * @param advance 預期持有的登記。
     * @return 補跑請求接受的場次。沒有補跑請求，或登記已不屬於本次推進時為 null。
     */
    private fun releaseAndTakeRerun(gameId: Uuid, advance: Advance): Accepted? {
        while (true) {
            val current = advances.load()
            val existing = current[gameId]
            if (existing == null || existing.id !== advance.id) return null
            if (advances.compareAndSet(current, current - gameId)) return existing.accepted.takeIf { existing.rerun }
        }
    }

    /**
     * 釋放自己的登記。目前登記已屬於其他推進時不做事。
     *
     * @param gameId 要釋放的遊戲。
     * @param advance 預期持有的登記。
     */
    private fun release(gameId: Uuid, advance: Advance) {
        while (true) {
            val current = advances.load()
            val existing = current[gameId]
            if (existing == null || existing.id !== advance.id) return
            if (advances.compareAndSet(current, current - gameId)) return
        }
    }

    /**
     * 只更新仍屬於本次推進的登記。
     *
     * @param gameId 要更新的遊戲。
     * @param advance 預期持有的登記。
     * @param transform 計算新登記。競爭更新時可能重算。
     * @return 是否成功更新自己的登記。
     */
    private fun update(gameId: Uuid, advance: Advance, transform: (Advance) -> Advance): Boolean {
        while (true) {
            val current = advances.load()
            val existing = current[gameId]
            if (existing == null || existing.id !== advance.id) return false
            if (advances.compareAndSet(current, current + (gameId to transform(existing)))) return true
        }
    }

    /** [forCoordinator] 所在的伴生物件。 */
    companion object {
        /**
         * 以 [coordinator] 推進的管理器：每一輪以 [GameFlowCoordinator.advanceRound] 先補完待完成的流程，有補做就結束這一輪。否則驅動自動操作。
         *
         * - 只有自動操作結束、推進鏈完好且結束時讀到的仍是鏈尾時（[AutomatedRoundOutcome.Completed]）才執行 [followUp]，它改變了遊戲時再推進一輪。
         *   [followUp] 在推進鏈結束後自行讀取場地，那次讀取之前的其他寫入由它自己判斷。它同樣在遊戲推進的守門下執行，
         *   被擋下時等到再次准許後重新執行，見 [GameFlowCoordinator.whileAdmitted]。
         * - 這一輪過期或被取代時不執行 [followUp]，也不自行再推進；推進期間收到的請求或下一次定期檢查以新的推進鏈重新推進。
         *
         * @param scope 啟動推進協程的作用域。
         * @param dispatcher 推進協程使用的調度器。
         * @param coordinator 推進的流程。
         * @param followUp 自動操作完成後的流程檢查。
         * @param failureReporter 接收推進失敗的情況。
         * @return 統一處理待完成流程、自動操作與後續檢查的管理器。
         */
        fun forCoordinator(
            scope: CoroutineScope,
            dispatcher: CoroutineDispatcher,
            coordinator: GameFlowCoordinator,
            followUp: AutomatedAdvanceFollowUp,
            failureReporter: AutomatedAdvanceFailureReporter,
        ): AutomatedAdvanceManager = AutomatedAdvanceManager(
            scope = scope,
            dispatcher = dispatcher,
            advanceOnce = { gameId, accepted ->
                when (val round = coordinator.advanceRound(gameId, accepted)) {
                    is AutomatedRoundOutcome.Completed -> round.matchId.takeIf { coordinator.whileAdmitted { followUp.afterAdvance(gameId, round.matchId) } }
                    AutomatedRoundOutcome.Idle, AutomatedRoundOutcome.Resumed, AutomatedRoundOutcome.Superseded -> null
                }
            },
            failureReporter = failureReporter,
        )
    }

    /**
     * 一局的一次推進登記。
     *
     * @property id 登記的識別。以參考相等比較。
     * @property rerun 推進期間是否收到新的請求。
     * @property accepted 下一輪接受的場次。
     */
    private data class Advance(
        val id: Any = Any(),
        val rerun: Boolean = false,
        val accepted: Accepted = Accepted.ANY,
    )

    /**
     * 一輪推進接受的場次。
     *
     * @property matches 接受的場次。null 表示不限場次。
     */
    private data class Accepted(val matches: Set<Uuid>?) {
        /**
         * 合併兩組請求：任一組不限場次時不限，否則接受兩組的場次。
         *
         * @param other 另一組。
         * @return 合併後的場次。
         */
        operator fun plus(other: Accepted): Accepted = if (matches == null || other.matches == null) ANY else Accepted(matches + other.matches)

        companion object {
            /** 不限場次。 */
            val ANY = Accepted(null)

            /** 沒有請求。 */
            val NONE = Accepted(emptySet())
        }
    }
}
