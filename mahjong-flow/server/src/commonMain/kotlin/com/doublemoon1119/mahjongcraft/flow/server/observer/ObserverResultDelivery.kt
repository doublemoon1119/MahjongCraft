package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.isIsolatableInSynchronousCall
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundResult
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverResultSendOutcome
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverAudienceSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverResultSender
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverVenueSource
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.PublishedAuthoritativeState
import com.doublemoon1119.mahjongcraft.flow.server.state.result.MatchResultFact
import kotlin.uuid.Uuid

/**
 * 保存已揭曉的局結算與已收下的終局結果，並依序送到每條連線。
 *
 * 結果與順序：
 * - 每個場地保存多場的結果。每一場依到場序號（場次出現在場地上的先後）排列，場內的局結算依揭曉順序，終局排在該場所有局結算之後。
 * - 局結算在揭曉時以目前的權威狀態確認：載入代數、場地目前的場次、開局世代與局都和排定時相同才收下。
 * - 終局只經由 store 登記的終局事實收下（[admitMatch]），每個場地依事實序號去重。
 *
 * 收件資格：
 * - 連線登記時記下兩個截止值：呼叫端在連線成為目前連線之前讀的終局水位，與當時已揭曉的局結算數。
 * - 局結算：在登記之後揭曉，而且玩家在該筆的受眾中，才送給這條連線。
 * - 終局：事實序號大於水位，而且玩家在該筆的受眾中，才送給這條連線。
 *
 * 每條連線在每個場地記一個位置（最後處理的事件），只往後移：
 * - 送出或永遠送不出的事件越過；暫時送不出時停在那一筆，之後重試。
 * - 沒有資格的事件直接越過，但場地目前一場的終局不越過，那一場之後揭曉的局結算照常送。
 * - 已不是場地目前一場、也沒有待取用終局事實的場次（例如中止）：局結算照常逐筆處理，處理完後越過缺少的終局。
 * - 暫停：場地在 store 中有還沒確認的終局事實（包括已收下但還沒確認的）時，不送也不越過到場不早於它的事件，確認後再繼續。
 * - 同一場較晚揭曉的局結算，只送給位置還在該場終局之前、而且有收件資格的連線。
 *
 * 終局已收下之後才揭曉的局結算，不論各連線的位置，都以 [ObserverResultDeliveryListener.lateRoundRevealed] 通知。
 *
 * 送出前確認：
 * - 處理每個待重試項目時，先確認帳本的連線仍是玩家目前的連線。
 * - 逐筆送出前，確認捕捉的場地來源仍是同一個（已換成別的時越過），而且場地沒有待交付的失效。
 *
 * 排程：
 * - [deliver] 只把場地排進待處理場地，實際送出都在 [drain]。揭曉、收下終局、以及場地目前的一場改變時自動排入；場地消失時
 *   直接移除它的結果與位置。
 * - [drain] 先把待處理場地的每條帳本排進待重試（每次至多 [EXPANSION_LIMIT] 條，每個場地每次至多 [EXPANSION_TURN_LIMIT] 條，
 *   輪流進行），再檢查可以移除的場次（每次至多 [RETIREMENT_CHECK_LIMIT] 次），最後依序處理待重試項目（每次至多
 *   [DRAIN_VISIT_LIMIT] 個事件、[DRAIN_PACKET_LIMIT] 個封包、[DRAIN_ITEM_LIMIT] 個項目）。
 * - 新登記的連線直接排進待重試。
 * - 一場不是場地目前一場、終局已收下或確定沒有，而且所有連線的位置都已越過它時移除。
 *
 * 載入代數改變時清掉所有結果與各連線的位置；連線與它們的截止值保留，從載入後的結果重新開始。
 *
 * 所有方法都由平台在主執行緒呼叫，不掛起；[drain] 由平台定期呼叫，例如 Minecraft 每刻一次。權威提交可在其他執行緒進行；每次呼叫讀到的權威樣本不會比之前呼叫讀到的舊。
 *
 * @property store 房間與對局的權威狀態，也提供待取用的終局事實。
 * @property audience 平台提供的玩家目前連線。
 * @property sender 平台提供的送出管道。
 * @property invalidations 場地是否有待交付的失效。
 * @property listener 移除場次、終局收下後才揭曉的局結算與可以隔離的送出失敗的通知。
 * @property failurePolicy 判斷送出時的失敗能否隔離。不可隔離的失敗原樣往外丟。
 */
class ObserverResultDelivery(
    private val store: AuthoritativeStateStore,
    private val audience: ObserverAudienceSource,
    private val sender: ObserverResultSender,
    private val invalidations: ObserverVenueInvalidations,
    private val listener: ObserverResultDeliveryListener,
    private val failurePolicy: ExtensionFailurePolicy = ExtensionFailurePolicy.Default,
) {
    /**
     * 場地內一個事件的排序鍵，依到場序號、種類、揭曉序號比較。
     *
     * @property arrival 事件所屬場次的到場序號。
     * @property phase 種類：[ROUND_PHASE] 或 [FINAL_PHASE]。
     * @property order 局結算的揭曉序號；終局為 0。
     */
    private data class EventKey(val arrival: Long, val phase: Int, val order: Long) : Comparable<EventKey> {
        override fun compareTo(other: EventKey): Int = compareValuesBy(this, other, EventKey::arrival, EventKey::phase, EventKey::order)
    }

    /**
     * 一筆已揭曉的局結算。
     *
     * @property index 同一場內的揭曉順序，從 0 起算。
     * @property key 排序鍵。
     * @property result 局結算內容。
     * @property source 揭曉時捕捉的場地來源。
     */
    private class RoundEntry(val index: Int, val key: EventKey, val result: RoundResult, val source: ObserverVenueSource)

    /**
     * 一筆已收下的終局。
     *
     * @property factSequence 終局事實的序號。
     * @property result 終局結果。
     * @property source 登記時捕捉的場地來源。
     */
    private class FinalEntry(val factSequence: Long, val result: MatchResult, val source: ObserverVenueSource)

    /**
     * 場地上的一場。
     *
     * @property matchId 場次。
     * @property arrival 到場序號。
     */
    private class MatchEntry(val matchId: Uuid, val arrival: Long) {
        /** 依揭曉順序排列的局結算。 */
        val rounds = mutableListOf<RoundEntry>()

        /** 已收下的終局。還沒收下時為 `null`。 */
        var final: FinalEntry? = null

        /** 終局的排序鍵，也是越過整場時位置移到的地方。 */
        val finalKey = EventKey(arrival, FINAL_PHASE, 0)
    }

    /**
     * 一條連線的帳本。
     *
     * @property connection 這條連線。
     * @property ordinal 登記序號，依登記順序遞增。
     * @property watermark 終局事實序號的截止值：大於它的才送。
     * @property revealCutoff 局結算揭曉序號的截止值：大於它的才送。
     */
    private class ConnectionLedger(val connection: ObserverConnection, val ordinal: Long, val watermark: Long, val revealCutoff: Long) {
        /** 以場地索引的位置。沒有紀錄的場地從最前面開始。 */
        val positions = mutableMapOf<Uuid, EventKey>()

        /** 以場地索引、位置之後下一筆最近一次交付失敗的錯誤，包括送出者延後時附上的錯誤。位置前進、場地不再保存或重新載入時清掉。 */
        val failures = mutableMapOf<Uuid, Throwable>()
    }

    /**
     * 一個待重試項目。帳本以物件身分比較。
     *
     * @property ledger 帳本。
     * @property venueId 場地。
     */
    private data class RetryKey(val ledger: ConnectionLedger, val venueId: Uuid)

    /**
     * 一個待展開的場地。
     *
     * @property venueId 場地。
     */
    private class Expansion(val venueId: Uuid) {
        /** 這一輪是否已開始。 */
        var started = false

        /** 下一條要展開的帳本的最小登記序號。 */
        var cursor = 0L

        /** 這一輪最後一條帳本的登記序號，開始時決定。 */
        var end = 0L

        /** 這一輪開始之後是否又收到通知，需要再從頭展開一輪。 */
        var rescan = false
    }

    /** 一個待重試項目處理後的去向。 */
    private enum class Disposition {
        /** 已追上，移出待重試。 */
        DONE,

        /** 還有要送或要等的事件，排回最後。 */
        WAIT,

        /** 封包數不夠，這次停止交付。這一項排在最前面，下一次先處理；已因此優先處理過的項目改排到最後。 */
        BUDGET_SHORT,
    }

    /**
     * 一個場地下一個要處理的事件。
     */
    private sealed interface Step {
        /**
         * 一筆局結算。
         *
         * @property match 所屬場次。
         * @property entry 局結算。
         */
        class Round(val match: MatchEntry, val entry: RoundEntry) : Step

        /**
         * 一筆已收下的終局。
         *
         * @property match 所屬場次。
         * @property entry 終局。
         */
        class Final(val match: MatchEntry, val entry: FinalEntry) : Step

        /**
         * 一場的局結算都處理完，但終局還沒收下。
         *
         * @property match 場次。
         */
        class Unsettled(val match: MatchEntry) : Step

        /** 沒有更多事件。 */
        data object End : Step
    }

    /**
     * 一次交付的剩餘上限。
     *
     * @property visits 剩餘可看的事件數。
     * @property packets 剩餘可排出的封包數。
     */
    private class Budget(var visits: Int, var packets: Int)

    /** 結果所屬的載入代數。還沒讀過權威狀態時為 `null`。 */
    private var loadGeneration: Long? = null

    /** 以場地索引、依到場序號排列的場次。逐場移除時從最舊的一場開始。 */
    private val histories = mutableMapOf<Uuid, ArrayDeque<MatchEntry>>()

    /** 每個場地已收下的最大終局事實序號。不隨場次移除，載入代數改變時清空。 */
    private val acceptedFacts = mutableMapOf<Uuid, Long>()

    /** 每個保存結果的場地上次看到的目前場次，用來發現換場與回房。 */
    private val currentMatches = mutableMapOf<Uuid, Uuid?>()

    /** 已揭曉的局結算數，也是最後一筆的揭曉序號。讀檔時不重設，讓帳本的截止值保持有效。 */
    private var revealCount = 0L

    /** 下一條帳本的登記序號。 */
    private var nextOrdinal = 0L

    /** 已登記的連線，依登記序號排列。 */
    private val ledgers = mutableListOf<ConnectionLedger>()

    /** 待重試項目，依排入順序排列。 */
    private val retries = ArrayDeque<RetryKey>()

    /** [retries] 的成員，避免重複排入。 */
    private val retryKeys = mutableSetOf<RetryKey>()

    /** 待展開的場地，先進先出。 */
    private val expansions = ArrayDeque<Expansion>()

    /** 以場地索引的 [expansions] 成員。 */
    private val expansionsByVenue = mutableMapOf<Uuid, Expansion>()

    /** 上一次因封包數不夠而排在最前面的項目。它在這一次已優先處理過，再次不夠時排到最後。 */
    private var budgetPriority: RetryKey? = null

    /** 移除檢查下一個要看的場地在場地清單中的位置。 */
    private var retirementCursor = 0

    /**
     * 登記玩家目前的連線，取代同一位玩家之前的連線。新帳本直接排進每個保存結果的場地的待重試。
     *
     * @param connection 新的連線。
     * @param matchResultWatermark 連線成為目前連線之前讀到的 [AuthoritativeStateStore.matchResultWatermark]。
     */
    fun register(connection: ObserverConnection, matchResultWatermark: Long) {
        synchronize()
        removeLedgers { it.connection.observerId == connection.observerId }
        val ledger = ConnectionLedger(connection = connection, ordinal = nextOrdinal++, watermark = matchResultWatermark, revealCutoff = revealCount)
        ledgers += ledger
        histories.keys.forEach { venueId -> scheduleRetry(RetryKey(ledger, venueId)) }
    }

    /**
     * 移除離線的連線。已被新連線取代時不影響新連線。
     *
     * @param connection 離線的連線。
     */
    fun unregister(connection: ObserverConnection) {
        removeLedgers { it.connection === connection }
    }

    /**
     * 收下一筆局結算，並排定交付。
     *
     * @param venueId 場地。
     * @param loadGeneration 排定結算時的載入代數。
     * @param matchId 結算所屬場次。
     * @param openingGeneration 產生結算的提交的開局世代。
     * @param roundSerial 產生結算的提交的局（`TableState.roundSerial`）。
     * @param source 排定結算時捕捉的場地來源。
     * @param result 局結算內容。
     * @return 這筆在同一場內的揭曉順序。載入代數、場地目前的場次、開局世代或局已不同時為 `null`，不收下。
     */
    fun reveal(
        venueId: Uuid,
        loadGeneration: Long,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        source: ObserverVenueSource,
        result: RoundResult,
    ): Int? {
        val published = synchronize()
        if (published.loadGeneration != loadGeneration) return null
        val game = published.snapshot.games[venueId]
        if (game?.matchId != matchId || game.openingGeneration != openingGeneration || game.tableState.roundSerial != roundSerial) return null
        val arrival = checkNotNull(published.arrivalSequences[venueId]) { "A game on venue $venueId has no arrival sequence" }
        val match = matchEntry(venueId, matchId, arrival)
        val entry = RoundEntry(index = match.rounds.size, key = EventKey(arrival, ROUND_PHASE, revealCount + 1), result = result, source = source)
        revealCount++
        match.rounds += entry
        if (match.final != null) notifyLateRound(venueId, matchId)
        deliver(venueId)
        return entry.index
    }

    /**
     * 指定場次已收下的局結算筆數。只讀取，不同步權威狀態，也不送出。
     *
     * @param venueId 場地。
     * @param matchId 場次。
     * @return 已收下的筆數。沒有保存這一場的結果時為 0。
     */
    fun revealedRoundCount(venueId: Uuid, matchId: Uuid): Int = histories[venueId]?.firstOrNull { it.matchId == matchId }?.rounds?.size ?: 0

    /**
     * 一筆局結算對 [connection] 的交付進度。只讀取，不同步權威狀態，也不送出。
     *
     * @param connection 收件連線，以物件身分比較。
     * @param venueId 場地。
     * @param loadGeneration 這一筆所屬的載入代數。
     * @param matchId 場次。
     * @param sequence 這一筆在同一場內的揭曉順序。
     * @return 交付進度。載入代數與目前發布的或交付保存的不同時為 [ObserverResultDeliveryState.GONE]。
     */
    fun roundDeliveryState(connection: ObserverConnection, venueId: Uuid, loadGeneration: Long, matchId: Uuid, sequence: Int): ObserverResultDeliveryState {
        val ledger = ledgers.firstOrNull { it.connection === connection } ?: return ObserverResultDeliveryState.NOT_REGISTERED
        if (this.loadGeneration != loadGeneration || store.published.value.loadGeneration != loadGeneration) return ObserverResultDeliveryState.GONE
        val entry = histories[venueId]?.firstOrNull { it.matchId == matchId }?.rounds?.getOrNull(sequence) ?: return ObserverResultDeliveryState.GONE
        val position = ledger.positions[venueId]
        return if (position != null && position >= entry.key) ObserverResultDeliveryState.PASSED else ObserverResultDeliveryState.PENDING
    }

    /**
     * 一場的終局對 [connection] 的交付進度。只讀取，不同步權威狀態，也不送出。
     *
     * - 終局還沒收下時為 [ObserverResultDeliveryState.PENDING]，包括這一場還沒有任何保存的結果、但仍是場地目前一場的時候。
     * - 這一場已確定沒有終局、位置已越過它時為 [ObserverResultDeliveryState.GONE]。
     * - 已收下時依位置判斷，與 [roundDeliveryState] 相同：位置已越過終局時為 [ObserverResultDeliveryState.PASSED]，包括這條連線沒有收件資格。
     *
     * @param connection 收件連線，以物件身分比較。
     * @param venueId 場地。
     * @param loadGeneration 這一場所屬的載入代數。
     * @param matchId 場次。
     * @return 交付進度。載入代數與目前發布的或交付保存的不同、或這一場已不保存也不是場地目前一場時為 [ObserverResultDeliveryState.GONE]。
     */
    fun matchResultDeliveryState(connection: ObserverConnection, venueId: Uuid, loadGeneration: Long, matchId: Uuid): ObserverResultDeliveryState {
        val ledger = ledgers.firstOrNull { it.connection === connection } ?: return ObserverResultDeliveryState.NOT_REGISTERED
        if (this.loadGeneration != loadGeneration || store.published.value.loadGeneration != loadGeneration) return ObserverResultDeliveryState.GONE
        val match = histories[venueId]?.firstOrNull { it.matchId == matchId } ?: return if (store.published.value.snapshot.games[venueId]?.matchId == matchId) {
            ObserverResultDeliveryState.PENDING
        } else {
            ObserverResultDeliveryState.GONE
        }
        val passed = ledger.positions[venueId]?.let { it >= match.finalKey } == true
        return when {
            !passed -> ObserverResultDeliveryState.PENDING
            match.final == null -> ObserverResultDeliveryState.GONE
            else -> ObserverResultDeliveryState.PASSED
        }
    }

    /**
     * [connection] 在場地上卡住的交付錯誤：位置之後的下一筆最近一次交付時丟出、已回報給監聽者的錯誤，或送出者延後時附上的錯誤
     * （見 [ObserverResultSendOutcome.Deferred.failure]）。只讀取，不同步權威狀態。
     *
     * @param connection 收件連線，以物件身分比較。
     * @param venueId 場地。
     * @return 錯誤。連線沒有登記，或那之後位置已前進、場地不再保存、重新載入時為 null。
     */
    fun deliveryFailure(connection: ObserverConnection, venueId: Uuid): Throwable? = ledgers.firstOrNull { it.connection === connection }?.failures?.get(venueId)

    /**
     * 判斷是否仍保存指定到場序號與場次的結果。只讀取，不同步權威狀態。
     *
     * @param venueId 場地。
     * @param matchId 場次。
     * @param arrival 這一場的到場序號。
     * @return 仍保存時為 true。
     */
    fun retainsMatch(venueId: Uuid, matchId: Uuid, arrival: Long): Boolean {
        val matches = histories[venueId] ?: return false
        return matches.getOrNull(matches.binarySearch { it.arrival.compareTo(arrival) })?.matchId == matchId
    }

    /**
     * 判斷是否還保存場地的交付狀態：結果、目前一場或任何帳本的位置。已收下的終局事實序號不算在內，場地移除後仍保留以免重複收下。
     *
     * @param venueId 場地。
     * @return 還保存時為 true。
     */
    internal fun hasVenueState(venueId: Uuid): Boolean = venueId in histories || venueId in currentMatches || ledgers.any { venueId in it.positions }

    /**
     * 收下一筆終局事實，並排定交付。
     *
     * 同一個場地已收下序號不小於它的事實時不再收下，只排定交付。
     *
     * @param fact 待取用的終局事實。
     * @param source 事實登記時捕捉的場地來源。
     * @return 這次新收下時為 true。事實屬於別的載入代數，或序號不大於該場地已收下的最大序號時為 false。
     */
    fun admitMatch(fact: MatchResultFact, source: ObserverVenueSource): Boolean {
        val published = synchronize()
        if (fact.loadGeneration != published.loadGeneration) return false
        if (fact.sequence <= (acceptedFacts[fact.venueId] ?: 0L)) {
            deliver(fact.venueId)
            return false
        }
        val entry = FinalEntry(factSequence = fact.sequence, result = fact.result, source = source)
        val match = matchEntry(fact.venueId, fact.result.matchId, fact.arrivalSequence)
        check(match.final == null) { "Match ${match.matchId} already has a final result" }
        match.final = entry
        acceptedFacts[fact.venueId] = fact.sequence
        deliver(fact.venueId)
        return true
    }

    /**
     * 把場地排進待處理場地，由之後的 [drain] 在每次上限內處理。
     *
     * @param venueId 場地。
     */
    fun deliver(venueId: Uuid) {
        val pending = expansionsByVenue[venueId]
        if (pending == null) {
            Expansion(venueId).also { expansionsByVenue[venueId] = it }.let(expansions::addLast)
        } else if (pending.started) {
            pending.rescan = true
        }
    }

    /** 展開待處理場地、檢查可移除的場次，再處理待重試項目，規則見類別說明。 */
    fun drain() {
        val published = synchronize()
        expand()
        retire(published)
        val budget = Budget(visits = DRAIN_VISIT_LIMIT, packets = DRAIN_PACKET_LIMIT)
        val prioritized = budgetPriority
        budgetPriority = null
        repeat(minOf(DRAIN_ITEM_LIMIT, retries.size)) {
            if (budget.visits <= 0 || budget.packets <= 0) return
            val key = retries.removeFirstOrNull() ?: return
            val disposition = try {
                process(key, published, budget)
            } catch (failure: Throwable) {
                if (!failurePolicy.isIsolatableInSynchronousCall(failure)) {
                    retries.addFirst(key)
                    throw failure
                }
                reportFailure(key, failure)
                Disposition.WAIT
            }
            when (disposition) {
                Disposition.DONE -> retryKeys -= key
                Disposition.WAIT -> retries.addLast(key)
                Disposition.BUDGET_SHORT -> {
                    if (key == prioritized) {
                        retries.addLast(key)
                    } else {
                        retries.addFirst(key)
                        budgetPriority = key
                    }
                    return
                }
            }
        }
    }

    /** 清除所有結果與連線。換伺服器工作階段時呼叫。 */
    fun clear() {
        loadGeneration = null
        histories.clear()
        acceptedFacts.clear()
        currentMatches.clear()
        ledgers.clear()
        retries.clear()
        retryKeys.clear()
        expansions.clear()
        expansionsByVenue.clear()
        retirementCursor = 0
        budgetPriority = null
    }

    /**
     * 讀取目前的權威狀態。載入代數改變時清掉所有結果與位置；場地消失時移除它的結果；場地目前的一場改變時排定交付。
     *
     * @return 讀到的權威狀態。
     */
    private fun synchronize(): PublishedAuthoritativeState {
        val published = store.published.value
        val previousGeneration = loadGeneration
        if (previousGeneration != published.loadGeneration) {
            loadGeneration = published.loadGeneration
            if (previousGeneration != null) histories.keys.toList().forEach { removeHistory(it, previousGeneration) }
            acceptedFacts.clear()
            currentMatches.clear()
            ledgers.forEach {
                it.positions.clear()
                it.failures.clear()
            }
            retries.clear()
            retryKeys.clear()
            budgetPriority = null
            expansions.clear()
            expansionsByVenue.clear()
        }
        val generation = published.loadGeneration
        histories.keys.toList().forEach { venueId ->
            val game = published.snapshot.games[venueId]
            if (game == null && venueId !in published.snapshot.rooms) {
                removeHistory(venueId, generation)
                return@forEach
            }
            val current = game?.matchId
            if (!currentMatches.containsKey(venueId) || currentMatches[venueId] != current) {
                currentMatches[venueId] = current
                deliver(venueId)
            }
        }
        return published
    }

    /**
     * 取得場地上的一場，沒有時依到場序號插入。
     *
     * @param venueId 場地。
     * @param matchId 場次。
     * @param arrival 到場序號。
     * @return 場次。
     */
    private fun matchEntry(venueId: Uuid, matchId: Uuid, arrival: Long): MatchEntry {
        val matches = histories.getOrPut(venueId) { ArrayDeque() }
        val index = matches.binarySearch { it.arrival.compareTo(arrival) }
        if (index >= 0) {
            return matches[index].also { check(it.matchId == matchId) { "Arrival $arrival on venue $venueId belongs to another match" } }
        }
        return MatchEntry(matchId, arrival).also { matches.add(-index - 1, it) }
    }

    /**
     * 取得帳本位置之後的下一個事件。
     *
     * @param matches 場地的場次，依到場序號排列。
     * @param position 帳本位置。還沒有時為 `null`，從最前面開始。
     * @return 下一個事件。
     */
    private fun next(matches: List<MatchEntry>, position: EventKey?): Step {
        var index = if (position == null) 0 else matches.binarySearch { it.arrival.compareTo(position.arrival) }.let { if (it >= 0) it else -it - 1 }
        val match = matches.getOrNull(index) ?: return Step.End
        if (position == null || match.arrival != position.arrival) return first(match)
        if (position.phase == ROUND_PHASE) {
            val roundIndex = match.rounds.binarySearch { it.key.order.compareTo(position.order) }.let { if (it >= 0) it + 1 else -it - 1 }
            match.rounds.getOrNull(roundIndex)?.let { return Step.Round(match, it) }
            return match.final?.let { Step.Final(match, it) } ?: Step.Unsettled(match)
        }
        index++
        return matches.getOrNull(index)?.let(::first) ?: Step.End
    }

    /**
     * 一場的第一個事件。
     *
     * @param match 場次。
     * @return 第一筆局結算；沒有時為終局或還沒收下的終局。
     */
    private fun first(match: MatchEntry): Step = match.rounds.firstOrNull()?.let { Step.Round(match, it) }
        ?: match.final?.let { Step.Final(match, it) }
        ?: Step.Unsettled(match)

    /**
     * 處理一個待重試項目：從帳本位置往後逐一處理事件，直到追上、需要等待或上限用完。
     *
     * @param key 待重試項目。
     * @param published 這一次讀到的權威狀態。
     * @param budget 這一次剩餘的上限，直接扣除。
     * @return 這一項的去向。
     */
    private fun process(key: RetryKey, published: PublishedAuthoritativeState, budget: Budget): Disposition {
        val ledger = key.ledger
        val connection = ledger.connection
        if (audience.currentConnection(connection.observerId) !== connection) {
            removeLedgers { it === ledger }
            return Disposition.DONE
        }
        val venueId = key.venueId
        val matches = histories[venueId] ?: return Disposition.DONE
        val currentMatchId = published.snapshot.games[venueId]?.matchId
        while (true) {
            if (budget.visits <= 0) return Disposition.WAIT
            budget.visits--
            val step = next(matches, ledger.positions[venueId])
            val match = when (step) {
                Step.End -> return Disposition.DONE
                is Step.Round -> step.match
                is Step.Final -> step.match
                is Step.Unsettled -> step.match
            }
            val eligible = when (step) {
                is Step.Round -> step.entry.key.order > ledger.revealCutoff && connection.observerId in step.entry.result.audience
                is Step.Final -> step.entry.factSequence > ledger.watermark && connection.observerId in step.entry.result.audience
                else -> false
            }
            if (step is Step.Unsettled) {
                if (match.matchId == currentMatchId) return Disposition.DONE
                if (store.hasPendingMatchResult(venueId, match.matchId)) return Disposition.WAIT
            }
            if (step is Step.Final && !eligible && match.matchId == currentMatchId) return Disposition.DONE
            if (isPaused(venueId, match)) return Disposition.WAIT
            val target = when (step) {
                is Step.Round -> step.entry.key
                else -> match.finalKey
            }
            if (eligible) {
                val outcome = when (step) {
                    is Step.Round -> send(venueId, step.entry.source, budget) {
                        sender.sendRoundResult(connection, venueId, checkNotNull(loadGeneration), match.matchId, step.entry.index, step.entry.result, step.entry.source, it)
                    }
                    is Step.Final -> send(venueId, step.entry.source, budget) {
                        sender.sendMatchResult(connection, venueId, checkNotNull(loadGeneration), step.entry.result, step.entry.source, it)
                    }
                    else -> error("Only rounds and finals are eligible")
                }
                when (outcome) {
                    is ObserverResultSendOutcome.Sent -> budget.packets -= outcome.packets
                    ObserverResultSendOutcome.Skipped -> Unit
                    is ObserverResultSendOutcome.Deferred -> {
                        budget.packets -= outcome.packets
                        outcome.failure?.let { ledger.failures[venueId] = it }
                        return Disposition.WAIT
                    }
                    ObserverResultSendOutcome.BudgetShort -> return Disposition.BUDGET_SHORT
                }
            }
            ledger.positions[venueId] = target
            ledger.failures -= venueId
        }
    }

    /**
     * 確認來源與失效之後送出一筆結果。
     *
     * @param venueId 場地。
     * @param source 結果捕捉的場地來源。
     * @param budget 這一次剩餘的上限。
     * @param dispatch 以剩餘封包數送出這筆結果。
     * @return 送出的結果：
     *   - 來源已換成別的：[ObserverResultSendOutcome.Skipped]。
     *   - 來源相同但場地有待交付的失效：沒有封包的 [ObserverResultSendOutcome.Deferred]。
     *   - 其他：[dispatch] 的結果。
     */
    private inline fun send(
        venueId: Uuid,
        source: ObserverVenueSource,
        budget: Budget,
        dispatch: (Int) -> ObserverResultSendOutcome,
    ): ObserverResultSendOutcome {
        if (!sender.hasSameSource(source)) return ObserverResultSendOutcome.Skipped
        if (invalidations.hasPendingInvalidation(venueId)) return ObserverResultSendOutcome.Deferred(packets = 0)
        return dispatch(budget.packets)
    }

    /**
     * 判斷帳本是否必須在這一場的事件前暫停：場地有還沒確認（包括已收下但還沒確認）、到場不晚於這一場的終局事實。
     *
     * @param venueId 場地。
     * @param match 事件所屬場次。
     * @return 需要暫停時為 true。
     */
    private fun isPaused(venueId: Uuid, match: MatchEntry): Boolean {
        val oldest = store.oldestPendingMatchResult(venueId) ?: return false
        return match.arrival >= oldest.arrivalSequence
    }

    /**
     * 展開待處理場地：把場地的帳本排進待重試，規則見類別說明。
     */
    private fun expand() {
        var budget = EXPANSION_LIMIT
        while (budget > 0) {
            val expansion = expansions.removeFirstOrNull() ?: return
            if (expansion.venueId !in histories) {
                expansionsByVenue -= expansion.venueId
                continue
            }
            if (!expansion.started) {
                expansion.started = true
                expansion.cursor = 0L
                expansion.end = nextOrdinal - 1
            }
            var index = ledgers.binarySearch { it.ordinal.compareTo(expansion.cursor) }.let { if (it >= 0) it else -it - 1 }
            var taken = 0
            val limit = minOf(EXPANSION_TURN_LIMIT, budget)
            while (taken < limit) {
                val ledger = ledgers.getOrNull(index)?.takeIf { it.ordinal <= expansion.end } ?: break
                scheduleRetry(RetryKey(ledger, expansion.venueId))
                expansion.cursor = ledger.ordinal + 1
                index++
                taken++
            }
            budget -= taken
            val remaining = ledgers.getOrNull(index)?.let { it.ordinal <= expansion.end } == true
            when {
                remaining -> expansions.addLast(expansion)
                expansion.rescan -> {
                    expansion.started = false
                    expansion.rescan = false
                    expansions.addLast(expansion)
                }
                else -> expansionsByVenue -= expansion.venueId
            }
        }
    }

    /**
     * 檢查可以移除的場次，每次看一個場地最舊的一場，不論結果都換下一個場地，各場地輪流。連續看過所有場地都沒有可移除的場次時提早結束。
     *
     * @param published 這一次讀到的權威狀態。
     */
    private fun retire(published: PublishedAuthoritativeState) {
        val venueIds = histories.keys.toMutableList()
        var unchanged = 0
        repeat(RETIREMENT_CHECK_LIMIT) {
            if (venueIds.isEmpty() || unchanged >= venueIds.size) return
            if (retirementCursor >= venueIds.size) retirementCursor = 0
            val venueId = venueIds[retirementCursor]
            val matches = checkNotNull(histories[venueId])
            val oldest = matches.first()
            if (!isRetirable(venueId, oldest, published)) {
                unchanged++
                retirementCursor++
                return@repeat
            }
            unchanged = 0
            matches.removeFirst()
            if (matches.isEmpty()) {
                forgetVenue(venueId)
                venueIds.removeAt(retirementCursor)
            } else {
                retirementCursor++
            }
            notifyRetired(venueId, checkNotNull(loadGeneration), oldest.matchId)
        }
    }

    /**
     * 判斷一場是否可以移除：不是場地目前的一場、終局已收下或確定沒有，而且每條帳本的位置都已到它的終局。
     *
     * @param venueId 場地。
     * @param match 場次。
     * @param published 這一次讀到的權威狀態。
     * @return 可以移除時為 true。
     */
    private fun isRetirable(venueId: Uuid, match: MatchEntry, published: PublishedAuthoritativeState): Boolean {
        if (published.snapshot.games[venueId]?.matchId == match.matchId) return false
        if (match.final == null && store.hasPendingMatchResult(venueId, match.matchId)) return false
        return ledgers.all { ledger -> ledger.positions[venueId]?.let { it >= match.finalKey } == true }
    }

    /**
     * 移除場地的所有結果與位置，並通知每一場已移除。
     *
     * @param venueId 場地。
     * @param generation 結果所屬的載入代數。
     */
    private fun removeHistory(venueId: Uuid, generation: Long) {
        val matches = histories[venueId].orEmpty().toList()
        forgetVenue(venueId)
        matches.forEach { notifyRetired(venueId, generation, it.matchId) }
    }

    /**
     * 不再保存場地的任何結果：移除場次、目前場次記錄與每條帳本在這個場地的位置。已收下的事實序號保留，供去重使用。
     *
     * @param venueId 場地。
     */
    private fun forgetVenue(venueId: Uuid) {
        histories -= venueId
        currentMatches -= venueId
        ledgers.forEach {
            it.positions -= venueId
            it.failures -= venueId
        }
    }

    /**
     * 通知一場已移除。可以隔離的失敗忽略，不影響其他場次。
     *
     * @param venueId 場地。
     * @param generation 結果所屬的載入代數。
     * @param matchId 場次。
     */
    private fun notifyRetired(venueId: Uuid, generation: Long, matchId: Uuid) {
        try {
            listener.matchRetired(venueId, generation, matchId)
        } catch (failure: Throwable) {
            if (!failurePolicy.isIsolatableInSynchronousCall(failure)) throw failure
        }
    }

    /**
     * 通知終局已收下之後才揭曉的局結算。可以隔離的失敗忽略。
     *
     * @param venueId 場地。
     * @param matchId 場次。
     */
    private fun notifyLateRound(venueId: Uuid, matchId: Uuid) {
        try {
            listener.lateRoundRevealed(venueId, matchId)
        } catch (failure: Throwable) {
            if (!failurePolicy.isIsolatableInSynchronousCall(failure)) throw failure
        }
    }

    /**
     * 回報一個待重試項目處理時的失敗。回報本身丟出可以隔離的失敗時忽略。
     *
     * @param key 待重試項目。
     * @param failure 失敗原因。
     */
    private fun reportFailure(key: RetryKey, failure: Throwable) {
        key.ledger.failures[key.venueId] = failure
        try {
            listener.deliveryFailed(key.venueId, key.ledger.connection.observerId, failure)
        } catch (reportFailure: Throwable) {
            if (!failurePolicy.isIsolatableInSynchronousCall(reportFailure)) throw reportFailure
        }
    }

    /**
     * 排入一個待重試項目。已排入時不重複。
     *
     * @param key 帳本與場地。
     */
    private fun scheduleRetry(key: RetryKey) {
        if (retryKeys.add(key)) retries.addLast(key)
    }

    /**
     * 移除符合條件的帳本與它們的待重試項目。
     *
     * @param predicate 要移除的帳本。
     */
    private fun removeLedgers(predicate: (ConnectionLedger) -> Boolean) {
        val removed = ledgers.filter(predicate)
        if (removed.isEmpty()) return
        ledgers.removeAll { ledger -> removed.any { it === ledger } }
        retries.removeAll { key -> removed.any { it === key.ledger } }
        retryKeys.removeAll { key -> removed.any { it === key.ledger } }
        if (budgetPriority?.let { key -> removed.any { it === key.ledger } } == true) budgetPriority = null
    }

    /** 事件種類與每次上限。 */
    internal companion object {
        /** 局結算的事件種類，排在同一場的終局之前。 */
        private const val ROUND_PHASE = 0

        /** 終局的事件種類。 */
        private const val FINAL_PHASE = 1

        /** 每次最多展開的帳本數。 */
        const val EXPANSION_LIMIT = 64

        /** 每個場地每次輪到時最多展開的帳本數。 */
        const val EXPANSION_TURN_LIMIT = 16

        /** 每次最多檢查的可移除場次數。 */
        const val RETIREMENT_CHECK_LIMIT = 16

        /** 每次最多看的事件數。 */
        const val DRAIN_VISIT_LIMIT = 256

        /** 每次最多排出的封包數。 */
        const val DRAIN_PACKET_LIMIT = 64

        /** 每次最多處理的待重試項目數。 */
        const val DRAIN_ITEM_LIMIT = 256
    }
}
