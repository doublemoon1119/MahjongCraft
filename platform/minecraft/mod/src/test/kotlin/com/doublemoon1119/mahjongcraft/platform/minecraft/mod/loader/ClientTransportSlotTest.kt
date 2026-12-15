package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientPacketTransport
import net.minecraft.client.multiplayer.ClientPacketListener
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

/** [ClientTransportSlot] 讓安裝之前排入的動作在安裝時讀到裝好的收送方式。 */
class ClientTransportSlotTest {
    /** 安裝之前排入的動作在安裝時執行，讀得到裝好的收送方式；安裝之後排入的立刻執行。 */
    @Test
    fun `actions queued before installation read the installed transport`() {
        val slot = ClientTransportSlot()
        val transport = NoopClientTransport()
        val seen = mutableListOf<Pair<String, ClientPacketTransport>>()
        slot.afterInstalled { seen += "early" to slot.transport }
        assertEquals(emptyList(), seen)
        assertFailsWith<IllegalStateException> { slot.transport }

        slot.install(transport)
        assertEquals(listOf("early"), seen.map { it.first })
        assertSame(transport, seen.single().second)

        slot.afterInstalled { seen += "late" to slot.transport }
        assertEquals(listOf("early", "late"), seen.map { it.first })
        assertSame(transport, seen.last().second)
    }

    /** 不收送任何東西的收送方式。 */
    private class NoopClientTransport : ClientPacketTransport {
        override fun sendToServer(channelId: ResourceLocation, buf: FriendlyByteBuf) = Unit

        override fun registerClientReceiver(channelId: ResourceLocation, receiver: (ClientPacketListener, FriendlyByteBuf) -> Unit) = Unit
    }
}
