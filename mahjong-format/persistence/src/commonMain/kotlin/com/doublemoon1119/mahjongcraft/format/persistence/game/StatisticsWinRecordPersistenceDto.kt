package com.doublemoon1119.mahjongcraft.format.persistence.game

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 對局數據中一次和牌的保存資料。
 *
 * @property patternIds 列入次數統計的和牌條目 ID。
 * @property hand 和牌的大小、牌面與詳情。
 */
@Serializable
@SerialName("statistics_win_record")
data class StatisticsWinRecordPersistenceDto(
    val patternIds: List<String>,
    val hand: StatisticsWonHandPersistenceDto,
)
