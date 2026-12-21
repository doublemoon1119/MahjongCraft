package com.doublemoon1119.mahjongcraft.platform.forge.loader

import net.minecraftforge.network.NetworkRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 確認 Forge 頻道的協定版本與接受的對方版本。封包內容由原版的自訂封包原樣帶著，沒有本 mod 自己的包裝。 */
class ForgeChannelProtocolTest {
    /** 協定版本是 mod 版本去掉建置資訊。 */
    @Test
    fun `the channel protocol version is the mod version without build metadata`() {
        assertEquals("0.4.0", ForgeNetworkChannels.protocolVersion("0.4.0+1.20.1-forge"))
        assertEquals("0.4.1-beta.1", ForgeNetworkChannels.protocolVersion("0.4.1-beta.1"))
    }

    /** 對方版本相同或沒有這個頻道時接受；版本不同，包括加入版本檢查前的 `1`，都拒絕。 */
    @Test
    fun `a different remote version is refused`() {
        val accepted = ForgeNetworkChannels.acceptedRemoteVersions("0.4.0")

        assertTrue(accepted.test("0.4.0"))
        assertTrue(accepted.test(NetworkRegistry.ABSENT.version()))
        assertTrue(accepted.test(NetworkRegistry.ACCEPTVANILLA))
        assertFalse(accepted.test("0.4.1"))
        assertFalse(accepted.test("1"))
    }
}
