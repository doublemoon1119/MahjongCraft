package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryWinDetailValueDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsWonHandDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.nameText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.toComponent
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.toDetailEntries
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.toQuantity
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.WinSettlementPresentationTemplateRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.detailTextFormatter
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.MinecraftStatisticsScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.PlayerStatisticsItemDisplayRegistry
import net.minecraft.network.chat.Component

/**
 * 對局數據中和牌的文字：大小與得分、和牌條目的名稱與達成次數。
 *
 * @property displays 規則登記的和牌文字。
 * @property templates 和牌詳情欄位登記的結算文字。
 */
internal class StatisticsWinText(
    private val displays: PlayerStatisticsItemDisplayRegistry,
    private val templates: WinSettlementPresentationTemplateRegistry,
) {
    /**
     * 和牌的大小與得分，例如「倍滿　16000 點」。規則沒有大小的文字時只有得分。
     *
     * @param ruleModuleId 規則模組 ID。
     * @param hand 和牌的內容。
     * @return 大小與得分的文字。
     */
    fun size(ruleModuleId: String, hand: StatisticsWonHandDto): Component {
        val quantities = hand.detailFields.mapNotNull { field ->
            (field.value as? HistoryWinDetailValueDto.Quantities)?.let { value -> field.id to value.quantities.map { it.toQuantity() } }
        }.toMap()
        val points = Component.translatable(MinecraftStatisticsScreenKeys.RECENT_WIN_POINTS, hand.points)
        return displays.findWin(ruleModuleId)?.sizeText?.invoke(quantities)?.toComponent()?.append(SIZE_SEPARATOR)?.append(points) ?: points
    }

    /**
     * 和牌條目的名稱，例如「立直 · 一發 · 寶牌 3」。
     *
     * @param ruleModuleId 規則模組 ID。
     * @param fieldId 列出和牌條目的詳情欄位。規則不累計和牌條目時為 null。
     * @param hand 和牌的內容。
     * @return 以間隔號連接的名稱。沒有條目時為 null。
     */
    fun entries(ruleModuleId: String, fieldId: String?, hand: StatisticsWonHandDto): Component? {
        val value = hand.detailFields.firstOrNull { it.id == fieldId }?.value as? HistoryWinDetailValueDto.Entries ?: return null
        val amountEntryIds = displays.findWin(ruleModuleId)?.amountEntryIds.orEmpty()
        val entries = value.toDetailEntries()
        return templates.detailTextFormatter(checkNotNull(fieldId)).entries(entries).entries.zip(entries) { text, entry ->
            text.nameText().apply { entry.quantity?.takeIf { entry.id in amountEntryIds }?.let { append(" ${it.amount}") } }
        }.reduceOrNull { joined, next -> joined.append(ENTRY_SEPARATOR).append(next) }
    }

    /**
     * 和牌條目達成次數的標題。
     *
     * @param ruleModuleId 規則模組 ID。
     * @return 規則登記的標題，或中立的標題。
     */
    fun patternsName(ruleModuleId: String): Component = Component.translatable(displays.findWin(ruleModuleId)?.patternsNameKey ?: MinecraftStatisticsScreenKeys.PATTERNS)

    /**
     * 各個和牌條目的名稱與達成次數。
     *
     * @param statistics 對局數據。
     * @return 由多到少排列的條目。次數相同時依條目 ID 排列。
     */
    fun patterns(statistics: PlayerStatisticsDto): List<Pattern> {
        val fieldId = statistics.patternFieldId ?: return emptyList()
        val counts = statistics.patternCounts.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        return templates.detailTextFormatter(fieldId).entries(counts.map { WinSettlementDetailEntry(it.key) }).entries.zip(counts) { text, count -> Pattern(text.nameText(), count.value) }
    }

    /**
     * 一個和牌條目的達成次數。
     *
     * @property name 條目名稱。
     * @property count 達成次數。
     */
    class Pattern(val name: Component, val count: Int)

    private companion object {
        /** 大小與得分之間的間隔。 */
        const val SIZE_SEPARATOR = "  "

        /** 和牌條目之間的間隔號。 */
        const val ENTRY_SEPARATOR = " · "
    }
}
