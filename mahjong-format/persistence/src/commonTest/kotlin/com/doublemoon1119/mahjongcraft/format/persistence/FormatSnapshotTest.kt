package com.doublemoon1119.mahjongcraft.format.persistence

import com.doublemoon1119.mahjongcraft.format.persistence.component.registerBuiltInComponentPersistence
import com.doublemoon1119.mahjongcraft.format.persistence.component.registerBuiltInComponentViewPersistence
import com.doublemoon1119.mahjongcraft.format.persistence.config.GameFlowConfigPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.core.PersistenceEnvelopeDto
import com.doublemoon1119.mahjongcraft.format.persistence.core.persistenceJson
import com.doublemoon1119.mahjongcraft.format.persistence.game.StatisticsWinRecordPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.game.StatisticsWonHandPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.game.registerBuiltInDiscardPilePersistence
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryOutboxEventPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.state.AuthoritativeStatePersistenceDto
import com.doublemoon1119.mahjongcraft.format.testing.FormatContractFiles
import com.doublemoon1119.mahjongcraft.format.testing.FormatSnapshot
import com.doublemoon1119.mahjongcraft.format.testing.RecordingPersistenceRegistrars
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.test.Test

/** 比對存檔格式的結構檔，包含 MahjongCraft 自己登記的組件與牌河。規則與擴充登記的 DTO 由各自的模組比對。 */
@OptIn(MahjongCraftPlatformApi::class)
class FormatSnapshotTest {
    /** 權威狀態、牌譜事件、設定與對局數據中的和牌的結構，以及存檔使用的 JSON 設定，與已提交的結構檔一致。 */
    @Test
    fun `the stored formats match the committed structure file`() {
        val snapshot = FormatSnapshot()
        snapshot.json(section = "persistenceJson", json = persistenceJson)
        snapshot.serialRoots(
            section = "authoritative state",
            roots = listOf(PersistenceEnvelopeDto.serializer().descriptor, AuthoritativeStatePersistenceDto.serializer().descriptor),
        )
        snapshot.serialRoots(
            section = "history",
            roots = listOf(
                HistoryRecordingPersistenceDto.serializer().descriptor,
                HistoryOutboxEventPersistenceDto.serializer().descriptor,
                GameFlowConfigPersistenceDto.serializer().descriptor,
            ),
        )
        snapshot.serialRoots(
            section = "statistics",
            roots = listOf(StatisticsWinRecordPersistenceDto.serializer().descriptor, StatisticsWonHandPersistenceDto.serializer().descriptor),
        )
        val builtIn = RecordingPersistenceRegistrars()
        registerBuiltInDiscardPilePersistence(builtIn.discardPiles)
        registerBuiltInComponentPersistence(builtIn.components)
        registerBuiltInComponentViewPersistence(builtIn.componentViews)
        builtIn.registrations.addTo(snapshot = snapshot, section = "built-in")

        FormatContractFiles.assertText(relativePath = "mahjong-format-persistence.format", actual = snapshot.render())
    }
}
