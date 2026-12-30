package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsAccessDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryBrowseStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadge
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadgesPayload

/**
 * 對局數據畫面目前的內容。
 *
 * @property conditions 選擇的條件。
 * @property status 目前條件的查詢進度。
 * @property response 最近成功取得的回覆。載入其他條件或查詢失敗時仍是上一次的內容；還沒成功過時為 null。
 * @property sharing 自己的公開與分享狀態。查看其他玩家，或這個世界沒有開放給其他玩家時為 null。
 * @property isChangingSharing 是否正在等待公開或分享的回覆。
 * @property earnedBadges 取得的徽章，沒有排列。
 * @property pinnedBadgeIds 釘選的進度識別碼，依玩家排列的順序。自己改變釘選時立刻更新，不等伺服器回覆。
 * @property accessLost 是否已經不能查看這位玩家。已經顯示的內容保留，但不能改變條件或重新整理。
 */
internal data class PlayerStatisticsState(
    val conditions: PlayerStatisticsConditions = PlayerStatisticsConditions(),
    val status: HistoryBrowseStatus = HistoryBrowseStatus.Idle,
    val response: PlayerStatisticsResponseDto? = null,
    val sharing: PlayerStatisticsSharing? = null,
    val isChangingSharing: Boolean = false,
    val earnedBadges: List<StatisticsBadge> = emptyList(),
    val pinnedBadgeIds: List<String> = emptyList(),
    val accessLost: Boolean = false,
) {
    /** 依顯示順序排列的徽章。 */
    val badges: List<StatisticsBadge> = StatisticsBadgesPayload.arrange(earnedBadges, pinnedBadgeIds)

    /** 是否可以釘選徽章，只有查看自己時可以。 */
    val canPinBadges: Boolean get() = response?.access == StatisticsAccessDto.OWN && !accessLost
}
