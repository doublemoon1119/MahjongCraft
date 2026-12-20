package com.doublemoon1119.mahjongcraft.platform.forge.loader

import kotlin.test.Test
import kotlin.test.assertEquals

/** 確認 Forge 頻道的協定版本。封包內容由原版的自訂封包原樣帶著，沒有本 mod 自己的包裝。 */
class ForgeChannelProtocolTest {
    /** 兩端都安裝本 mod 時協定版本必須相同；改這個值會讓舊版用戶端無法連上新版伺服器。 */
    @Test
    fun `the channel protocol version stays the same`() {
        assertEquals("1", ForgeNetworkChannels.PROTOCOL_VERSION)
    }
}
