package com.doublemoon1119.mahjongcraft.flow.server.game.rulecall

import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VenueWorkSupersededException
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.uuid.Uuid

/**
 * 一次操作中失敗的歸屬紀錄：哪些失敗是規則造成的，以及規則執行時讀到的對局與版本。
 *
 * - 紀錄放在操作的協程情境中，不寫進失敗本身。同一個失敗實例同時在兩次操作中丟出時，各自的紀錄互不影響；
 *   失敗的型別與內容原樣往外傳。
 * - 判定失敗要不要中止的地方（例如用例或協調器）以 [open] 開一份紀錄，以 [track] 執行可能失敗的工作，
 *   失敗後以 [claim] 取出這次失敗的依據。
 * - 紀錄可以巢狀：規則邊界把歸屬記進目前的紀錄與所有外層紀錄。內層處置之後，這次失敗在外層也視為已處置，
 *   再經過外層的規則邊界也不會被重新歸給規則。
 * - 沒有開紀錄的情境中，規則邊界不記錄；這時的失敗沒有依據，判定的地方視為規則之外的失敗。
 */
internal class RuleFailureLedger private constructor(private val parent: RuleFailureLedger?) : AbstractCoroutineContextElement(Key) {
    /** 在協程情境中找出紀錄的鍵。 */
    companion object Key : CoroutineContext.Key<RuleFailureLedger> {
        /**
         * 開一份紀錄，外層是目前情境中的紀錄。
         *
         * @return 新的紀錄。
         */
        suspend fun open(): RuleFailureLedger = RuleFailureLedger(currentCoroutineContext()[Key])
    }

    /** 失敗與它的歸屬，以參考身分比對。只在持有這份紀錄的鎖時讀寫。 */
    private val entries = mutableListOf<Pair<Throwable, Attribution>>()

    /**
     * 在這份紀錄的情境中執行 [block]。
     *
     * @param T 結果型別。
     * @param block 可能失敗的工作。
     * @return [block] 的結果。
     */
    suspend fun <T> track(block: suspend () -> T): T = withContext(this) { block() }

    /**
     * 處置這次失敗：取出 [venueId] 的依據，並把這次失敗在這份紀錄與所有外層紀錄中記為已處置。
     *
     * - 沿 [failure] 與它的 cause 鏈，採用最深處（最接近規則執行）有紀錄的一項。
     * - 有依據時，呼叫端以它條件式中止或回報未採用。沒有依據（規則之外的失敗、其他場地的依據，或已處置）時，呼叫端原樣丟出。
     *
     * @param failure 失敗。
     * @param venueId 要中止的場地。
     * @return 這個場地的依據。沒有時為 null。
     */
    fun claim(failure: Throwable, venueId: Uuid): VersionedGame? {
        val chain = failure.causeChain()
        val attribution = chain.asReversed().firstNotNullOfOrNull(::attributionOf)
        lineage().forEach { ledger -> chain.forEach { ledger.put(it, Attribution.Handled, overwrite = true) } }
        return (attribution as? Attribution.Rule)?.input?.takeIf { it.venueId == venueId }
    }

    /**
     * 在這份紀錄與所有外層紀錄記下一個失敗的歸屬。已有紀錄時（包括已處置）保留原本的紀錄，也就是最接近規則執行的那一份。
     *
     * @param failure 失敗。
     * @param attribution 歸屬。
     */
    fun record(failure: Throwable, attribution: Attribution) {
        lineage().forEach { it.put(failure, attribution, overwrite = false) }
    }

    /**
     * 這份紀錄與所有外層紀錄，由內到外。
     *
     * @return 依序排列的紀錄。
     */
    private fun lineage(): List<RuleFailureLedger> = generateSequence(this) { it.parent }.toList()

    /**
     * 查一個失敗在這份紀錄中的歸屬。
     *
     * @param failure 失敗。
     * @return 歸屬。沒有紀錄時為 null。
     */
    private fun attributionOf(failure: Throwable): Attribution? = synchronized(this) { entries.firstOrNull { it.first === failure }?.second }

    /**
     * 寫入一個失敗的歸屬。
     *
     * @param failure 失敗。
     * @param attribution 歸屬。
     * @param overwrite 已有紀錄時是否覆寫。
     */
    private fun put(failure: Throwable, attribution: Attribution, overwrite: Boolean) = synchronized(this) {
        val index = entries.indexOfFirst { it.first === failure }
        when {
            index < 0 -> entries += failure to attribution
            overwrite -> entries[index] = failure to attribution
        }
    }

    /** 一個失敗的歸屬。 */
    sealed interface Attribution {
        /**
         * 規則造成的失敗。依據它中止時，以 [input] 的版本條件式中止：規則失敗之後，只要同一場地有改變對局的採用寫入，
         * 或權威狀態重新載入，版本就不相等，中止不會被採用。
         *
         * @property input 規則執行時讀到的對局與版本。
         */
        data class Rule(val input: VersionedGame) : Attribution

        /** 規則執行之外的失敗，例如可見性投影或回報。之後經過規則邊界也不歸給規則。 */
        data object Outside : Attribution

        /** 已經處置的失敗。 */
        data object Handled : Attribution
    }
}

/**
 * 執行一段規則，失敗時把 [input] 記為這次失敗的依據後原樣丟出，見 [RuleFailureLedger]。取消不記錄。
 *
 * 只在實際執行規則的邊界使用，例如交易內的候選計算、本局收尾登記與組件驗證，以及交易外的 AI 擷取、計算與後備解析。
 * 守門拒絕、牌譜、可見性投影、回報與通知的失敗不歸給規則，見 [outsideRule]。
 *
 * @param T 規則的結果型別。
 * @param input 規則執行時讀到的對局與版本。
 * @param block 規則。
 * @return [block] 的結果。
 */
internal suspend inline fun <T> ruleStep(input: VersionedGame, block: () -> T): T = try {
    block()
} catch (failure: Throwable) {
    failure.attributeToRule(input)
    throw failure
}

/**
 * 在規則邊界內執行一段不屬於規則的工作，例如可見性投影或回報。失敗原樣丟出，經過外層的規則邊界時不歸給規則。取消不記錄。
 *
 * @param T 工作的結果型別。
 * @param block 不屬於規則的工作。
 * @return [block] 的結果。
 */
internal suspend inline fun <T> outsideRule(block: () -> T): T = try {
    block()
} catch (failure: Throwable) {
    failure.attributeOutsideRule()
    throw failure
}

/**
 * 把這個失敗記為規則造成的失敗，依據為 [input]。用於規則邊界，以及流程自己判定、還沒丟出的契約矛盾。取消與工作已被取代
 * （[VenueWorkSupersededException]）不記錄。
 *
 * @param input 規則執行或判定時依據的對局與版本。
 */
internal suspend fun Throwable.attributeToRule(input: VersionedGame) {
    if (this is CancellationException || this is VenueWorkSupersededException) return
    currentCoroutineContext()[RuleFailureLedger]?.record(this, RuleFailureLedger.Attribution.Rule(input))
}

/** 把這個失敗記為規則之外的失敗。取消不記錄。 */
internal suspend fun Throwable.attributeOutsideRule() {
    if (this !is CancellationException) currentCoroutineContext()[RuleFailureLedger]?.record(this, RuleFailureLedger.Attribution.Outside)
}

/**
 * 這個失敗與它的 cause 鏈，由外到內。以參考身分防止循環。
 *
 * @return 依序排列的失敗。
 */
private fun Throwable.causeChain(): List<Throwable> {
    val chain = mutableListOf<Throwable>()
    var current: Throwable? = this
    while (current != null && chain.none { it === current }) {
        chain += current
        current = current.cause
    }
    return chain
}
