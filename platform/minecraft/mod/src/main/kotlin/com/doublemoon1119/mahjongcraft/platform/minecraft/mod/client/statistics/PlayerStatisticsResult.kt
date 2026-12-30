package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsResponseDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseFailure

/** 一次對局數據查詢的結果。 */
internal sealed interface PlayerStatisticsResult {
    /**
     * 伺服器成功回覆。
     *
     * @property response 沒有錯誤碼的回覆。
     */
    data class Loaded(val response: PlayerStatisticsResponseDto) : PlayerStatisticsResult

    /**
     * 查詢失敗。
     *
     * @property reason 失敗種類。
     */
    data class Failed(val reason: HistoryBrowseFailure) : PlayerStatisticsResult
}
