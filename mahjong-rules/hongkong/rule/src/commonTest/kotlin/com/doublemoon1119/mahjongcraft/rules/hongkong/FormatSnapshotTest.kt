package com.doublemoon1119.mahjongcraft.rules.hongkong

import com.doublemoon1119.mahjongcraft.format.testing.FormatContractFiles
import com.doublemoon1119.mahjongcraft.format.testing.FormatSnapshot
import com.doublemoon1119.mahjongcraft.format.testing.RecordingNetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.format.testing.RecordingPersistenceRegistrars
import com.doublemoon1119.mahjongcraft.rules.hongkong.extension.HongKongMahjongExtension
import kotlin.test.Test

/** 比對香港麻將登記的存檔與網路 DTO 的結構檔。 */
class FormatSnapshotTest {
    /** 香港麻將登記的存檔與網路 DTO，與已提交的結構檔一致。 */
    @Test
    fun `the registered formats match the committed structure file`() {
        val extension = HongKongMahjongExtension
        val persistence = RecordingPersistenceRegistrars().also(extension::registerPersistenceDtos)
        val network = RecordingNetworkDtoRegistrars().also(extension::registerNetworkDtos)
        val snapshot = FormatSnapshot()
        persistence.registrations.addTo(snapshot = snapshot, section = "persistence")
        network.registrations.addTo(snapshot = snapshot, section = "network")

        FormatContractFiles.assertText(relativePath = "mahjong-rules-hongkong.format", actual = snapshot.render())
    }
}
