package com.doublemoon1119.mahjongcraft.platform.neoforge.loader

import io.netty.buffer.Unpooled
import net.minecraft.core.RegistryAccess
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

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

    /** 兩端的協定版本不同時 NeoForge 會拒絕連線；改這個值會讓舊版用戶端無法連上新版伺服器。 */
    @Test
    fun `the channel protocol version stays the same`() {
        assertEquals("1", NeoForgeChannelPayloads.PROTOCOL_VERSION)
    }
}
