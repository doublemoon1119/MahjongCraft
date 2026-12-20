package com.doublemoon1119.mahjongcraft.platform.neoforge.loader

import io.netty.buffer.Unpooled
import net.minecraft.core.RegistryAccess
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.network.protocol.PacketFlow
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import net.neoforged.neoforge.network.negotiation.NegotiableNetworkComponent
import net.neoforged.neoforge.network.negotiation.NetworkComponentNegotiator
import java.util.Optional
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 確認 NeoForge 封包包裝的格式：封包內容就是頻道自己的位元組。 */
class NeoForgeChannelFramingTest {
    /** 封包內容不加長度或其他前綴，讀回的位元組與寫入的相同。 */
    @Test
    fun `channel payloads carry the channel bytes without a prefix`() {
        val type = CustomPacketPayload.Type<ChannelPayload>(ResourceLocation.fromNamespaceAndPath("mahjongcraft", "framing_test"))
        val bytes = byteArrayOf(0, 1, 2, 127, -128, -1)
        val codec = NeoForgeChannelPayloads.codec(type)
        val buf = RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY)

        codec.encode(buf, ChannelPayload(type, bytes))

        assertContentEquals(bytes, ByteArray(buf.readableBytes()).also { buf.getBytes(buf.readerIndex(), it) })
        assertContentEquals(bytes, codec.decode(buf).bytes)
    }

    /** 協定版本是 mod 版本去掉建置資訊。 */
    @Test
    fun `the protocol version is the mod version without build metadata`() {
        assertEquals("0.4.0", NeoForgeChannelPayloads.protocolVersion("0.4.0+1.21.1-neoforge"))
    }

    /**
     * 雙方的頻道版本不同時，NeoForge 比對頻道的結果是失敗，並依序帶用戶端與伺服器的版本；版本相同時通過；對方沒有這個選用頻道
     * 時協商成功。版本不同的協商另外查詢 mod 名稱，需要執行中的 NeoForge，所以直接檢查它使用的頻道比對。
     */
    @Test
    fun `negotiation refuses a different version and accepts a missing channel`() {
        val id = ResourceLocation.fromNamespaceAndPath("mahjongcraft", "negotiation_test")
        fun component(version: String) = NegotiableNetworkComponent(id, version, Optional.of(PacketFlow.CLIENTBOUND), true)

        val mismatch = assertNotNull(NetworkComponentNegotiator.validateComponent(component("0.4.1"), component("0.4.0"), "client").orElse(null))
        assertFalse(mismatch.success)
        val reason = assertIs<TranslatableContents>(assertNotNull(mismatch.failureReason).contents)
        assertEquals("neoforge.network.negotiation.failure.version.mismatch", reason.key)
        assertEquals(listOf("0.4.0", "0.4.1"), reason.args.toList())

        val same = NetworkComponentNegotiator.validateComponent(component("0.4.0"), component("0.4.0"), "client").orElse(null)
        assertTrue(same == null || same.success)
        assertTrue(NetworkComponentNegotiator.negotiate(listOf(component("0.4.0")), emptyList()).success)
        assertTrue(NetworkComponentNegotiator.negotiate(emptyList(), listOf(component("0.4.0"))).success)
    }
}
