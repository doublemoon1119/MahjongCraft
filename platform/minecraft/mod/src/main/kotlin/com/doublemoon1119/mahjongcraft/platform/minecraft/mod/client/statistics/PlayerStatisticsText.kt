package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsItemDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsHumanFilterDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.MinecraftStatisticsScreenKeys
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 對局數據畫面的數字格式與選項名稱。 */
internal object PlayerStatisticsText {
    /** 沒有數值時的文字。 */
    const val NONE: String = "—"

    /**
     * 比例顯示到小數點後一位的百分比。
     *
     * @param share 從 0 到 1 的比例。沒有數值時為 null。
     * @return 百分比文字。
     */
    fun percent(share: Double?): String = share?.let { String.format(Locale.ROOT, "%.1f%%", it * PERCENT) } ?: NONE

    /**
     * 平均順位顯示到小數點後兩位。
     *
     * @param rank 平均順位。沒有數值時為 null。
     * @return 平均順位文字。
     */
    fun averageRank(rank: Double?): String = rank?.let { String.format(Locale.ROOT, "%.2f", it) } ?: NONE

    /**
     * 規則登記的統計項目的數值。
     *
     * @param item 項目的累計。
     * @param fractionDigits 平均值顯示的小數位數。
     * @return 比例為百分比，其他為平均值。沒有可以計算的局或和牌時為 [NONE]。
     */
    fun item(item: PlayerStatisticsItemDto, fractionDigits: Int): String {
        val value = item.base.takeIf { it > 0L }?.let { item.total.toDouble() / it }
        return if (item.isShare) percent(value) else value?.let { String.format(Locale.ROOT, "%.${fractionDigits}f", it) } ?: NONE
    }

    /**
     * 本地時間的日期。
     *
     * @param epochMillis UTC 毫秒時間戳。
     * @param zone 顯示使用的時區。
     * @return 日期文字。
     */
    fun date(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String = DateTimeFormatter.ISO_LOCAL_DATE.format(Instant.ofEpochMilli(epochMillis).atZone(zone))

    /**
     * 對手篩選的名稱。
     *
     * @param filter 篩選。
     * @return 翻譯鍵。
     */
    fun humansKey(filter: StatisticsHumanFilterDto): String = when (filter) {
        StatisticsHumanFilterDto.ALL -> MinecraftStatisticsScreenKeys.HUMANS_ALL
        StatisticsHumanFilterDto.WITH_OTHER_PLAYERS -> MinecraftStatisticsScreenKeys.HUMANS_WITH_OTHERS
        StatisticsHumanFilterDto.HUMANS_ONLY -> MinecraftStatisticsScreenKeys.HUMANS_ONLY
    }

    /** 比例換算為百分比的倍數。 */
    private const val PERCENT = 100
}
