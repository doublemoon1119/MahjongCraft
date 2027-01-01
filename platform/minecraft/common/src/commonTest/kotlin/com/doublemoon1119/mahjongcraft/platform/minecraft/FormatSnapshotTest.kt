package com.doublemoon1119.mahjongcraft.platform.minecraft

import com.doublemoon1119.mahjongcraft.format.testing.FormatContractFiles
import com.doublemoon1119.mahjongcraft.format.testing.FormatSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterHistoryPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterMetadataCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshotCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSyncPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterTargetPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigTomlCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigResponse
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionPreviewPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.ManagedTileClickDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.ObserverDecisionPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSelectionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSubmissionResultDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryQuerySettingsPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.participant.ResultNamesPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.PlayerIdentityPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.MatchResultPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.SettlementPageConfirmationDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.PlayerStatisticsPayload
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadgePinsRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.StatisticsBadgePinsResponse
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.info.RoundInfoLineCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableSpaceObstructionPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandOrderEntryPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandOrderResetPayloadDto
import kotlin.test.Test

/** 比對 Minecraft 共用模組自己的網路訊息與保存格式的結構檔。 */
class FormatSnapshotTest {
    /** Minecraft 專用的網路訊息、角色保存資料、局況顯示資料與伺服器設定，與已提交的結構檔一致。 */
    @Test
    fun `the platform formats match the committed structure file`() {
        val snapshot = FormatSnapshot()
        snapshot.serialRoots(
            section = "network messages",
            roots = listOf(
                AiCharacterHistoryPayload.serializer().descriptor,
                AiCharacterSyncPayload.serializer().descriptor,
                AiCharacterTargetPayload.serializer().descriptor,
                DecisionPreviewPayloadDto.serializer().descriptor,
                HandOrderEntryPayloadDto.serializer().descriptor,
                HandOrderResetPayloadDto.serializer().descriptor,
                HistoryQuerySettingsPayload.serializer().descriptor,
                ManagedTileClickDto.serializer().descriptor,
                MatchResultPayloadDto.serializer().descriptor,
                ObserverDecisionPayloadDto.serializer().descriptor,
                PlayerDecisionSelectionDto.serializer().descriptor,
                ServerConfigRequest.serializer().descriptor,
                ServerConfigResponse.serializer().descriptor,
                PlayerDecisionSubmissionResultDto.serializer().descriptor,
                PlayerIdentityPayload.serializer().descriptor,
                PlayerStatisticsPayload.serializer().descriptor,
                ResultNamesPayload.serializer().descriptor,
                RoundResultPayloadDto.serializer().descriptor,
                SettlementPageConfirmationDto.serializer().descriptor,
                StatisticsBadgePinsRequest.serializer().descriptor,
                StatisticsBadgePinsResponse.serializer().descriptor,
                TableOccupancyPayloadDto.serializer().descriptor,
                TableSpaceObstructionPayloadDto.serializer().descriptor,
            ),
        )
        val metadata = AiCharacterMetadataCodec()
        snapshot.json(section = "AI character metadata JSON", json = metadata.format)
        snapshot.serialRoots(section = "AI character metadata", roots = listOf(metadata.descriptor))
        val characterSnapshot = AiCharacterSnapshotCodec()
        snapshot.json(section = "AI character snapshot JSON", json = characterSnapshot.format)
        snapshot.serialRoots(section = "AI character snapshot", roots = listOf(characterSnapshot.descriptor))
        snapshot.json(section = "round info JSON", json = RoundInfoLineCodec.json)
        snapshot.serialRoots(section = "round info", roots = listOf(RoundInfoLineCodec.lineDescriptor, RoundInfoLineCodec.argumentDescriptor))
        snapshot.serialRoots(section = "server config", roots = listOf(MinecraftServerConfigTomlCodec().descriptor))

        FormatContractFiles.assertText(relativePath = "minecraft-common.format", actual = snapshot.render())
    }
}
