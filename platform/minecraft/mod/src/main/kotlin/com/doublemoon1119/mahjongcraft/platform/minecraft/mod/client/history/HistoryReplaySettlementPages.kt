package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryFactTypeKeys
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryPaymentReasonDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayFactDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayTransactionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundOutcomeDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundTotalRowDto
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification

/**
 * 回放結算卡片在目前這一步要顯示的頁面。
 *
 * - 本局還會繼續的胡牌（例如血戰到底中途的胡牌）不顯示卡片，到本局結果確定時再一起列出。
 * - 本局有多筆結算時，結束本局的那一步記下整局合計（與當下顯示的相同）：依先後列出每筆胡牌的詳情，最後一頁是整局合計，
 *   之後的步驟也照樣顯示，直到出現不屬於本局的結算。
 * - 結束本局的胡牌已經發生、整局合計還沒記下的那一步，只列出每筆胡牌的詳情。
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
     * @property total 是否記下了整局合計。
     */
    data class Entry(val transactionIndex: Int, val win: Boolean, val roundEnd: String?, val total: Boolean = false)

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
         * @property transactionIndex 記下整局合計的交易索引。
         */
        data class RoundTotal(val transactionIndex: Int) : Page
    }

    /**
     * 本局所有帶結算的交易，包含目前這一步之後的，用來判斷本局之後是否還會繼續。
     *
     * 等同胡牌的規則效果（例如擴充規則定義的特殊結果）帶著贏家詳情，和胡牌結算一樣列成一頁。
     *
     * @param transactions 本局的交易，順序不拘。
     * @return 依先後排列的帶結算交易。
     */
    fun entries(transactions: List<HistoryReplayTransactionDto>): List<Entry> = transactions
        .sortedBy { it.index }
        .mapNotNull { transaction ->
            val outcomes = transaction.facts.mapNotNull(::typedOutcome)
            if (outcomes.isEmpty()) return@mapNotNull null
            val winEquivalent = transaction.facts.any { fact ->
                (fact as? HistoryReplayFactDto.RuleEffect)?.outcome?.classification == RoundCompletionClassification.WIN.name
            }
            Entry(
                transactionIndex = transaction.index,
                win = winEquivalent || outcomes.any { it.first == HistoryFactTypeKeys.WIN_SETTLED },
                roundEnd = outcomes.firstOrNull { it.first == HistoryFactTypeKeys.ROUND_COMPLETED }?.second?.classification,
                total = outcomes.any { it.first == HistoryFactTypeKeys.ROUND_TOTAL_SETTLED },
            )
        }

    /**
     * 帶結算的事實與它的種類。規則效果結束本局時當成局完成。
     *
     * @param fact 事實。
     * @return 事實種類與結算。沒有結算時為 null。
     */
    fun typedOutcome(fact: HistoryReplayFactDto): Pair<String, HistoryRoundOutcomeDto>? = when (fact) {
        is HistoryReplayFactDto.Completion -> fact.outcome?.let { fact.typeKey to it }
        is HistoryReplayFactDto.RuleEffect -> fact.outcome?.let { HistoryFactTypeKeys.ROUND_COMPLETED to it }
        else -> null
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
        // 整局合計之後又有不屬於本局的結算（例如整場結束）時，改顯示那一筆。
        if (latest.roundEnd == null && !latest.win && !latest.total) return listOf(Page.Settlement(latest.transactionIndex))
        shown.lastOrNull { it.total }?.let { total -> return withTotal(wins, total) }
        return when {
            latest.win && continuesAfter(latest, entries) -> emptyList()
            latest.win || latest.roundEnd == RoundCompletionClassification.WIN.name ->
                wins.map { Page.Settlement(it.transactionIndex) }.ifEmpty { listOf(Page.Settlement(latest.transactionIndex)) }
            else -> listOf(Page.Settlement(latest.transactionIndex))
        }
    }

    /**
     * 記下整局合計之後的頁面：每筆胡牌一頁，最後是整局合計。
     *
     * @param wins 依先後排列的胡牌結算。
     * @param total 記下整局合計的交易。
     * @return 頁面。
     */
    private fun withTotal(wins: List<Entry>, total: Entry): List<Page> = wins.filter { it.transactionIndex <= total.transactionIndex }.map { Page.Settlement(it.transactionIndex) } + Page.RoundTotal(total.transactionIndex)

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
     * 合計中一位玩家的分數變化與收付。
     *
     * @property scoreChange 整局的分數變化。
     * @property reasons 依先後列出的收付。只列分數變化的玩家為空。
     */
    data class TotalRow(val scoreChange: Long, val reasons: List<HistoryPaymentReasonDto>)

    /**
     * 記下的整局合計轉成依座位的合計列，照記下的內容顯示，不重新計算。
     *
     * @param rows 記下的整局合計。
     * @return 依座位的合計。
     */
    fun roundTotal(rows: List<HistoryRoundTotalRowDto>): Map<Int, TotalRow> = rows.associate { row ->
        row.seat to TotalRow(scoreChange = row.currentScore.toLong() - row.previousScore, reasons = row.lines)
    }
}
