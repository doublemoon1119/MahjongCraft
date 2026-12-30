package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsPlayersRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingRequestDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadgePinsRequest

/** 將對局數據的要求交給 Minecraft 平台網路頻道。要求已帶有配對識別碼。 */
internal interface PlayerStatisticsSender {
    /**
     * 查詢一位玩家的對局數據。
     *
     * @param request 查詢要求。
     */
    fun send(request: PlayerStatisticsRequestDto)

    /**
     * 改變自己的公開與分享狀態。
     *
     * @param request 要求。
     */
    fun send(request: StatisticsSharingRequestDto)

    /**
     * 改變自己釘選的徽章。
     *
     * @param request 要求。
     */
    fun send(request: StatisticsBadgePinsRequest)

    /**
     * 尋找其他玩家。
     *
     * @param request 要求。
     */
    fun send(request: StatisticsPlayersRequestDto)
}
