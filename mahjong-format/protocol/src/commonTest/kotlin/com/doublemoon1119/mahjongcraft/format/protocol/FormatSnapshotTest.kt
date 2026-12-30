package com.doublemoon1119.mahjongcraft.format.protocol

import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.networkJsonFormat
import com.doublemoon1119.mahjongcraft.format.protocol.message.AutomaticControlResyncReplyDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.AutomaticControlResyncRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.AutomaticControlUpdateRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.AutomaticControlUpdateResultDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.BeginEpochPayloadDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryArchiveStatusRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryArchiveStatusResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryListRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryListResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundEventsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundEventsResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRuleSettingsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRuleSettingsResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistorySummaryRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistorySummaryResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverViewPayloadDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.PlayerStatisticsResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.RoomActionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsPlayersRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsPlayersResponseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingRequestDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingResponseDto
import com.doublemoon1119.mahjongcraft.format.testing.FormatContractFiles
import com.doublemoon1119.mahjongcraft.format.testing.FormatSnapshot
import kotlin.test.Test

/** 比對網路格式的結構檔。規則與擴充登記的 DTO 由各自的模組比對，Minecraft 專用的訊息由 Minecraft 模組比對。 */
class FormatSnapshotTest {
    /** 核心網路訊息的結構與網路 JSON 設定，與已提交的結構檔一致。 */
    @Test
    fun `the network formats match the committed structure file`() {
        val json = networkJsonFormat(DefaultNetworkDtoRegistries())
        val snapshot = FormatSnapshot()
        snapshot.json(section = "networkJson", json = json)
        snapshot.serialRoots(
            section = "messages",
            roots = listOf(
                AutomaticControlResyncReplyDto.serializer().descriptor,
                AutomaticControlResyncRequestDto.serializer().descriptor,
                AutomaticControlUpdateRequestDto.serializer().descriptor,
                AutomaticControlUpdateResultDto.serializer().descriptor,
                BeginEpochPayloadDto.serializer().descriptor,
                HistoryArchiveStatusRequestDto.serializer().descriptor,
                HistoryArchiveStatusResponseDto.serializer().descriptor,
                HistoryListRequestDto.serializer().descriptor,
                HistoryListResponseDto.serializer().descriptor,
                HistoryRoundEventsRequestDto.serializer().descriptor,
                HistoryRoundEventsResponseDto.serializer().descriptor,
                HistoryRoundStateRequestDto.serializer().descriptor,
                HistoryRoundStateResponseDto.serializer().descriptor,
                HistoryRuleSettingsRequestDto.serializer().descriptor,
                HistoryRuleSettingsResponseDto.serializer().descriptor,
                HistorySummaryRequestDto.serializer().descriptor,
                HistorySummaryResponseDto.serializer().descriptor,
                ObserverViewPayloadDto.serializer().descriptor,
                PlayerStatisticsRequestDto.serializer().descriptor,
                PlayerStatisticsResponseDto.serializer().descriptor,
                RoomActionDto.serializer().descriptor,
                StatisticsPlayersRequestDto.serializer().descriptor,
                StatisticsPlayersResponseDto.serializer().descriptor,
                StatisticsSharingRequestDto.serializer().descriptor,
                StatisticsSharingResponseDto.serializer().descriptor,
            ),
            module = json.serializersModule,
        )

        FormatContractFiles.assertText(relativePath = "mahjong-format-protocol.format", actual = snapshot.render())
    }
}
