package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryMatchSummaryDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryOutcomeFilterDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryParticipantSummaryDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.MinecraftHistoryScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query.HistoryArchiveStatusView
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import net.minecraft.network.chat.Component
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** 歷史列表的安全文字格式化工具。未知值一律保留為未知，不補造資料。 */
internal object HistoryScreenText {
    /**
     * 將單場保存狀態轉為畫面提示。已保存狀態不額外佔用列表空間。
     *
     * @param value 目前保存狀態。
     * @return 應顯示的提示文字。無需提示時為 null。
     */
    fun archiveStatus(value: HistoryArchiveStatusView): Component? = when (value) {
        HistoryArchiveStatusView.Idle -> null
        is HistoryArchiveStatusView.Resolved -> value.status.translationKey?.let(Component::translatable)
        is HistoryArchiveStatusView.Pending -> Component.translatable(MinecraftHistoryScreenKeys.ARCHIVE_STATUS_PENDING)
        is HistoryArchiveStatusView.Failed -> Component.translatable(MinecraftHistoryScreenKeys.ARCHIVE_UNAVAILABLE)
    }

    /**
     * 將對局起訖時間格式化為精確到秒的本地時間。
     *
     * @param value Unix epoch 毫秒。null 表示未知。
     * @param zone 顯示使用的時區。
     * @return 格式化後的日期時間。
     */
    fun endedAt(value: Long?, zone: ZoneId = ZoneId.systemDefault()): String = value?.let {
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").format(Instant.ofEpochMilli(it).atZone(zone))
    } ?: "—"

    /**
     * 格式化時刻，不含日期。用在日期已寫在別處的地方。
     *
     * @param value epoch milliseconds。未知時為 null。
     * @param zone 顯示使用的時區。
     * @return 「時:分:秒」或未知佔位。
     */
    fun timeOfDay(value: Long?, zone: ZoneId = ZoneId.systemDefault()): String = value?.let {
        DateTimeFormatter.ofPattern("HH:mm:ss").format(Instant.ofEpochMilli(it).atZone(zone))
    } ?: "—"

    /**
     * 格式化完整起訖時間的間隔。缺少任一端點或反向時間時保留未知。
     *
     * @param start 開始時間的 epoch milliseconds。
     * @param end 結束時間的 epoch milliseconds。
     * @return 分秒文字或未知佔位。
     */
    fun intervalDuration(start: Long?, end: Long?): String = if (start != null && end != null && start >= 0 && end >= start) duration((end - start).milliseconds) else duration(null)

    /**
     * 將時長格式化為分秒。
     *
     * @param value 時長。負值、無限或 null 表示未知。
     * @return 格式化後的分秒文字。
     */
    fun duration(value: Duration?): String = value?.takeIf { it.isFinite() && !it.isNegative() }?.let {
        String.format(Locale.ROOT, "%dm %02ds", it.inWholeMinutes, it.inWholeSeconds % 60)
    } ?: "—"

    /**
     * 將結果狀態轉為可翻譯文字。
     *
     * @param value 對局結果狀態。
     * @return 對應的翻譯文字。
     */
    fun outcome(value: HistoryOutcomeFilterDto?): Component = when (value) {
        HistoryOutcomeFilterDto.COMPLETED -> Component.translatable(MinecraftHistoryScreenKeys.OUTCOME_COMPLETED)
        HistoryOutcomeFilterDto.INTERRUPTED -> Component.translatable(MinecraftHistoryScreenKeys.OUTCOME_INTERRUPTED)
        null -> Component.translatable(MinecraftHistoryScreenKeys.UNKNOWN)
    }

    /**
     * 將規則 ID 轉成 registry 顯示名稱，未註冊時保留完整 ID。
     *
     * @param value 規則識別碼。
     * @param registry 規則顯示名稱 registry。
     * @return 規則顯示文字。
     */
    fun rule(value: String?, registry: RuleModuleDisplayNameRegistry): Component = value?.let { id ->
        registry.find(id)?.let(Component::translatable) ?: Component.literal(id)
    } ?: Component.translatable(MinecraftHistoryScreenKeys.UNKNOWN)

    /**
     * 從結果中只取指定玩家的名次與分數。
     *
     * @param summary 對局摘要。
     * @param playerId 指定玩家識別碼。
     * @return 名次與分數。找不到時各自為 null。
     */
    fun ownResult(summary: HistoryMatchSummaryDto, playerId: String?): Pair<Int?, Int?> {
        val result = playerId?.let { id -> summary.results.firstOrNull { it.playerId == id } }
        return result?.finalRank to result?.finalScore
    }

    /**
     * 按權威最終名次排列參與者，同名次與未知名次以座位穩定排序。
     *
     * @param summary 已保存的對局摘要。
     * @return 不以分數推測名次的參與者清單。
     */
    fun rankedParticipants(summary: HistoryMatchSummaryDto): List<HistoryParticipantSummaryDto> {
        val ranks = summary.results.associate { it.playerId to it.finalRank }
        return summary.participants.sortedWith(compareBy<HistoryParticipantSummaryDto> { ranks[it.playerId] ?: Int.MAX_VALUE }.thenBy { it.seatIndex })
    }

    /**
     * 將可能過長的文字裁切為指定像素寬度。
     *
     * @param text 原始文字。
     * @param maxWidth 最大像素寬度。
     * @param width 文字寬度測量函式。
     * @return 符合寬度的文字。
     */
    fun trim(text: String, maxWidth: Int, width: (String) -> Int): String {
        if (maxWidth <= 0 || width(text) <= maxWidth) return text
        var value = text
        while (value.isNotEmpty() && width("$value…") > maxWidth) value = value.dropLast(1)
        return if (value.isEmpty()) "…" else "$value…"
    }
}
