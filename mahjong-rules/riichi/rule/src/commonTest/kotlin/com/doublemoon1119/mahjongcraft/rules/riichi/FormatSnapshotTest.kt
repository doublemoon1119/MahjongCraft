package com.doublemoon1119.mahjongcraft.rules.riichi

import com.doublemoon1119.mahjongcraft.format.testing.FormatContractFiles
import com.doublemoon1119.mahjongcraft.format.testing.FormatSnapshot
import com.doublemoon1119.mahjongcraft.format.testing.RecordingNetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.format.testing.RecordingPersistenceRegistrars
import com.doublemoon1119.mahjongcraft.rules.riichi.extension.RiichiMahjongExtension
import kotlin.test.Test

/** 比對立直麻將登記的存檔與網路 DTO 的結構檔。 */
class FormatSnapshotTest {
    /** 立直麻將登記的存檔與網路 DTO，與已提交的結構檔一致。 */
    @Test
    fun `the registered formats match the committed structure file`() {
        val extension = RiichiMahjongExtension
        val persistence = RecordingPersistenceRegistrars().also(extension::registerPersistenceDtos)
        val network = RecordingNetworkDtoRegistrars().also(extension::registerNetworkDtos)
        val snapshot = FormatSnapshot()
        persistence.registrations.addTo(snapshot = snapshot, section = "persistence")
        network.registrations.addTo(snapshot = snapshot, section = "network")

        FormatContractFiles.assertText(relativePath = "mahjong-rules-riichi.format", actual = snapshot.render())
    }
}
