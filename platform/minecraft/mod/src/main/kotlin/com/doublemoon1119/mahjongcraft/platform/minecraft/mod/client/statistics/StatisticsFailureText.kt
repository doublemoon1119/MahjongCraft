package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseFailure
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.translationKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.MinecraftStatisticsScreenKeys

/** 對局數據查詢失敗原因的顯示文字翻譯鍵。與內容無關的原因沿用對局歷史的文字。 */
internal val HistoryBrowseFailure.statisticsTranslationKey: String
    get() = when (this) {
        HistoryBrowseFailure.QUERY_DISABLED -> MinecraftStatisticsScreenKeys.FAILURE_QUERY_DISABLED
        HistoryBrowseFailure.ACCESS_DENIED -> MinecraftStatisticsScreenKeys.FAILURE_ACCESS_DENIED
        HistoryBrowseFailure.NOT_AVAILABLE -> MinecraftStatisticsScreenKeys.UNAVAILABLE
        HistoryBrowseFailure.BUSY -> MinecraftStatisticsScreenKeys.FAILURE_BUSY
        HistoryBrowseFailure.DISCONNECTED -> MinecraftStatisticsScreenKeys.FAILURE_DISCONNECTED
        else -> translationKey
    }
