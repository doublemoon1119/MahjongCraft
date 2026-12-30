package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsRequestDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.network.sendToServer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels

/**
 * 將對局數據查詢交給頻道。
 *
 * @property json 線路序列化設定。
 */
internal class PlayerStatisticsPacketSender(private val json: NetworkJson) : PlayerStatisticsSender {
    override fun send(request: PlayerStatisticsRequestDto) = MahjongChannels.playerStatisticsRequest.sendToServer(json, request)
}
