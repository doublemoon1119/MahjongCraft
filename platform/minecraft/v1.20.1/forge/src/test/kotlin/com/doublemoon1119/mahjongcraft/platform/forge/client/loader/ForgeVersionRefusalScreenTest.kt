package com.doublemoon1119.mahjongcraft.platform.forge.client.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.resources.ResourceLocation
import net.minecraftforge.network.ConnectionData.ModMismatchData
import org.apache.commons.lang3.tuple.Pair
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Forge 登入因版本不同中斷時，畫面要顯示的內容。伺服器的版本取自這條連線的頻道資料。 */
class ForgeVersionRefusalScreenTest {
    /** 只有本 mod 的頻道不符時，訊息帶伺服器的頻道版本與用戶端的完整版本。 */
    @Test
    fun `only a MahjongCraft mismatch shows both versions`() {
        val reason = assertNotNull(ForgeVersionRefusalScreen.reason(mismatchOf(OWN_CHANNEL), SERVER_CHANNELS, "0.4.0+1.20.1-forge"))
        val contents = reason.contents as TranslatableContents

        assertEquals(MinecraftMessageKeys.VERSION_MISMATCH, contents.key)
        assertEquals(listOf<Any>("0.4.1", "0.4.0+1.20.1-forge"), contents.args.toList())
    }

    /** 其他 mod 也不符、伺服器端判斷的不符、不是模組不符的斷線，或連線沒有伺服器版本時，保留 Forge 原本的畫面。 */
    @Test
    fun `other disconnects keep Forge's screen`() {
        assertNull(ForgeVersionRefusalScreen.reason(mismatchOf(OWN_CHANNEL, OTHER_CHANNEL), SERVER_CHANNELS, "0.4.0"))
        assertNull(ForgeVersionRefusalScreen.reason(mismatchOf(OWN_CHANNEL, fromServer = false), SERVER_CHANNELS, "0.4.0"))
        assertNull(ForgeVersionRefusalScreen.reason(mismatch = null, serverChannels = SERVER_CHANNELS, clientVersion = "0.4.0"))
        assertNull(ForgeVersionRefusalScreen.reason(mismatchOf(OWN_CHANNEL), emptyMap(), "0.4.0"))
        assertNull(ForgeVersionRefusalScreen.reason(mismatchOf(), SERVER_CHANNELS, "0.4.0"))
    }

    /** 其他 mod 也不符時，Forge 的資料補上本 mod 的伺服器版本，其他 mod 的值不動。 */
    @Test
    fun `a mixed mismatch fills in the MahjongCraft server version`() {
        val filled = assertNotNull(ForgeVersionRefusalScreen.withServerVersions(mismatchOf(OWN_CHANNEL, OTHER_CHANNEL), SERVER_CHANNELS))

        assertEquals(mapOf(OWN_CHANNEL to "0.4.1", OTHER_CHANNEL to ""), filled.mismatchedModData())
        assertEquals<Map<ResourceLocation, Pair<String, String>>>(mapOf(OWN_CHANNEL to Pair.of("MahjongCraft", "0.4.0")), filled.presentModData())
        assertNull(ForgeVersionRefusalScreen.withServerVersions(mismatchOf(OTHER_CHANNEL), SERVER_CHANNELS))
        assertNull(ForgeVersionRefusalScreen.withServerVersions(mismatch = null, serverChannels = SERVER_CHANNELS))
    }

    /**
     * 建立只列出 [channels] 不符的資料；伺服器版本一欄與直接連線時一樣是空白。
     *
     * @param channels 不符的頻道。
     * @param fromServer 不符資料是否來自伺服器送來的清單，也就是由用戶端判斷。
     * @return Forge 的模組不符資料。
     */
    private fun mismatchOf(vararg channels: ResourceLocation, fromServer: Boolean = true): ModMismatchData = ModMismatchData(channels.associateWith { "" }, mapOf(OWN_CHANNEL to Pair.of("MahjongCraft", "0.4.0")), fromServer)

    private companion object {
        /** 本 mod 的一個頻道。 */
        val OWN_CHANNEL = ResourceLocation("mahjongcraft", "game_state")

        /** 其他 mod 的頻道。 */
        val OTHER_CHANNEL = ResourceLocation("othermod", "main")

        /** 這條連線收到的伺服器頻道版本。 */
        val SERVER_CHANNELS = mapOf(OWN_CHANNEL to "0.4.1", OTHER_CHANNEL to "2")
    }
}
