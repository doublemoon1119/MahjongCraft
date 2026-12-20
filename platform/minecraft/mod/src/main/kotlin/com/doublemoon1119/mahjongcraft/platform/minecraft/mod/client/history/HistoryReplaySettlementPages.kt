package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryPaymentReasonDto
import com.doublemoon1119.mahjongcraft.logic.module.SettlementPaymentReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification

/**
 * 回放結算卡片在目前這一步要顯示的頁面。
 *
 * - 本局還會繼續的胡牌（例如血戰到底中途的胡牌）不顯示卡片，到本局結果確定時再一起列出。
 * - 本局結果確定之後依先後列出每筆胡牌的詳情，有多筆結算時最後一頁是整局合計。
 * - 沒有人胡牌的流局只有流局那一頁。
 * - 其他結算（例如整場結束）照原樣一頁。
 */
internal object HistoryReplaySettlementPages {
    /**
     * 本局一筆帶結算的交易。
     *
     * @property transactionIndex 交易索引。
     * @property win 是否為胡牌結算。
     * @property roundEnd 結束本局的結算分類，例如胡牌、流局或胡牌後摸完牌牆。不是本局結束的結算時為 null。
     */
    data class Entry(val transactionIndex: Int, val win: Boolean, val roundEnd: String?)

    /** 卡片的一頁。 */
    sealed interface Page {
        /**
         * 一筆交易中的結算。
         *
         * @property transactionIndex 交易索引。
         */
        data class Settlement(val transactionIndex: Int) : Page

        /**
         * 整局合計。
         *
         * @property transactionIndices 依先後排列、合計進來的各筆結算的交易索引。
         */
        data class RoundTotal(val transactionIndices: List<Int>) : Page
    }

    /**
     * 決定目前這一步的頁面。
     *
     * @param entries 本局所有帶結算的交易，依先後排列，包含目前這一步之後的。
     * @param step 目前的步數，索引小於它的交易已經發生。
     * @return 依顯示順序排列的頁面。本局結果還沒確定時為空。
     */
    fun pages(entries: List<Entry>, step: Int): List<Page> {
        val shown = entries.filter { it.transactionIndex < step }
        val latest = shown.lastOrNull() ?: return emptyList()
        val wins = shown.filter { it.win }
        val roundEnd = latest.roundEnd
        return when {
            latest.win && continuesAfter(latest, entries) -> emptyList()
            latest.win || roundEnd == RoundCompletionClassification.WIN.name -> settledWins(wins).ifEmpty { listOf(Page.Settlement(latest.transactionIndex)) }
            roundEnd in WALL_EXHAUSTION && wins.isNotEmpty() ->
                wins.map { Page.Settlement(it.transactionIndex) } + Page.RoundTotal((wins + latest).map(Entry::transactionIndex))
            else -> listOf(Page.Settlement(latest.transactionIndex))
        }
    }

    /**
     * 每筆胡牌一頁；有多筆時最後加上整局合計。
     *
     * @param wins 依先後排列的胡牌結算。
     * @return 頁面。沒有胡牌時為空。
     */
    private fun settledWins(wins: List<Entry>): List<Page> = when (wins.size) {
        0 -> emptyList()
        1 -> listOf(Page.Settlement(wins.single().transactionIndex))
        else -> wins.map { Page.Settlement(it.transactionIndex) } + Page.RoundTotal(wins.map(Entry::transactionIndex))
    }

    /**
     * 這筆胡牌之後本局是否還會繼續：之後還有人胡牌，或本局以胡牌以外的方式結束，例如摸完牌牆。
     *
     * @param win 胡牌結算。
     * @param entries 本局所有帶結算的交易。
     * @return 本局還會繼續時為 true。
     */
    private fun continuesAfter(win: Entry, entries: List<Entry>): Boolean = entries
        .filter { it.transactionIndex > win.transactionIndex }
        .any { it.win || (it.roundEnd != null && it.roundEnd != RoundCompletionClassification.WIN.name) }

    /**
     * 合計中一筆結算的分數變化與收付。
     *
     * @property scoreChanges 依座位的分數變化。
     * @property reasons 依座位逐項列出的收付。
     * @property win 是否為胡牌結算。胡牌結算不列只有和牌、放槍或被自摸一項的玩家，合計時補回那一項。
     * @property tsumo 胡牌結算是否為自摸，決定補回的支出是被自摸還是放槍。
     */
    data class Segment(
        val scoreChanges: Map<Int, Int>,
        val reasons: Map<Int, List<HistoryPaymentReasonDto>>,
        val win: Boolean,
        val tsumo: Boolean = false,
    )

    /**
     * 合計中一位玩家的分數變化與收付。
     *
     * @property scoreChange 整局的分數變化。
     * @property reasons 依先後接起的收付。無法逐項說明或只有和牌一項時為空。
     */
    data class TotalRow(val scoreChange: Int, val reasons: List<HistoryPaymentReasonDto>)

    /**
     * 依結算先後接起每位玩家的分數變化與收付，與對局中整局合計的排行相同。
     *
     * - 胡牌結算沒有列出、分數又有變化的玩家，補上一項：收入補和牌，支出在自摸時補被自摸、榮和時補放槍。不知道規則的收付
     *   原因時無法補上，這位玩家不列收付。
     * - 其他結算沒有列出、分數又有變化的玩家，不列收付，只列分數變化。
     * - 合計後只有和牌、放槍或被自摸一項的玩家不列收付。
     * - 有提供整段的實際分數變化時，分數變化以它為準；收付加起來不等於它的玩家不列收付，例如兩次胡牌之間有槓的即時收付。
     *
     * @param segments 依先後排列的各筆結算。
     * @param reasonIds 規則的收付原因。不知道時為 null。
     * @param spanChanges 依座位、從第一筆結算之前到最後一筆結算之後的實際分數變化。不知道時為 null，改以各筆結算相加。
     * @return 依座位的合計。
     */
    fun roundTotal(segments: List<Segment>, reasonIds: SettlementPaymentReasonIds?, spanChanges: Map<Int, Int>? = null): Map<Int, TotalRow> {
        val seats = segments.flatMap { it.scoreChanges.keys + it.reasons.keys }.distinct().sorted()
        return seats.associateWith { seat ->
            val lines = mutableListOf<HistoryPaymentReasonDto>()
            val itemized = segments.all { segment ->
                val change = segment.scoreChanges[seat] ?: 0
                val listed = segment.reasons[seat].orEmpty()
                val fallback = reasonIds?.takeIf { segment.win }?.winPayment(change, segment.tsumo)
                when {
                    listed.isNotEmpty() -> lines += listed
                    change == 0 -> Unit
                    fallback != null -> lines += HistoryPaymentReasonDto(fallback, change)
                    else -> return@all false
                }
                true
            }
            val onlyWin = reasonIds != null && lines.singleOrNull()?.reasonId in reasonIds.winPayments
            val scoreChange = spanChanges?.get(seat) ?: segments.sumOf { it.scoreChanges[seat] ?: 0 }
            val reconciles = lines.sumOf { it.amount.toLong() } == scoreChange.toLong()
            TotalRow(
                scoreChange = scoreChange,
                reasons = lines.takeIf { itemized && reconciles && !onlyWin }.orEmpty(),
            )
        }
    }

    /** 牌牆摸完時結束本局的結算分類。 */
    private val WALL_EXHAUSTION = setOf(
        RoundCompletionClassification.EXHAUSTIVE_DRAW.name,
        RoundCompletionClassification.WALL_EXHAUSTED_AFTER_WINS.name,
    )
}
