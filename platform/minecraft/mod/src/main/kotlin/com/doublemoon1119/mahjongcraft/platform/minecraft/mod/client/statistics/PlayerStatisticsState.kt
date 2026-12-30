package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsResponseDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseStatus

/**
 * 對局數據畫面目前的內容。
 *
 * @property conditions 選擇的條件。
 * @property status 目前條件的查詢進度。
 * @property response 最近成功取得的回覆。載入其他條件或查詢失敗時仍是上一次的內容；還沒成功過時為 null。
 */
internal data class PlayerStatisticsState(
    val conditions: PlayerStatisticsConditions = PlayerStatisticsConditions(),
    val status: HistoryBrowseStatus = HistoryBrowseStatus.Idle,
    val response: PlayerStatisticsResponseDto? = null,
)
