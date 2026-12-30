package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsRequestDto

/** 將對局數據查詢交給 Minecraft 平台網路頻道。 */
internal fun interface PlayerStatisticsSender {
    /**
     * 傳送已帶有配對識別碼的要求。
     *
     * @param request 查詢要求。
     */
    fun send(request: PlayerStatisticsRequestDto)
}
