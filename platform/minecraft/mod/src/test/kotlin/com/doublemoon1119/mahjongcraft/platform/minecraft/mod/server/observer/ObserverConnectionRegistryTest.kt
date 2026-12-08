@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.PlayerReplyTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldReplyGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import net.minecraft.server.network.ServerGamePacketListenerImpl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.uuid.Uuid

/** 驗證連線登記只對應玩家目前的連線，請求與玩家物件都以連線身分比對。 */
class ObserverConnectionRegistryTest {
    /** 受測的登記處。 */
    private val registry = ObserverConnectionRegistry()

    /** 玩家。 */
    private val playerId = Uuid.random()

    @Test
    fun `a request or player resolves to the connection it came from`() {
        val listener = listener()
        val connection = connect(listener)

        assertSame(connection, registry.current(playerId))
        assertSame(connection, registry.of(replyTarget(listener)))
        assertSame(connection, registry.of(listener.player))
    }

    @Test
    fun `a request from a replaced connection resolves to nothing`() {
        val old = listener()
        connect(old)
        val replacement = connect(listener())

        assertSame(replacement, registry.current(playerId))
        assertNull(registry.of(replyTarget(old)))
        assertNull(registry.of(old.player))
    }

    /** 即將換連線的通知在新連線成為目前連線之前送出，之後才通知已換上。 */
    @Test
    fun `listeners hear about a connection before it becomes current`() {
        val old = connect(listener())
        val seen = mutableListOf<MinecraftObserverConnection?>()
        registry.addListener(
            listener = object : ObserverConnectionListener {
                override fun connecting(observerId: Uuid) {
                    seen += registry.current(observerId)
                }

                override fun connected(connection: MinecraftObserverConnection) {
                    seen += registry.current(connection.observerId)
                }

                override fun disconnected(connection: MinecraftObserverConnection) = Unit
            },
        )

        val replacement = connect(listener())

        assertEquals(listOf<MinecraftObserverConnection?>(old, replacement), seen)
    }

    @Test
    fun `clearing forgets every connection`() {
        val listener = listener()
        connect(listener)

        registry.clear()

        assertNull(registry.current(playerId))
        assertNull(registry.of(replyTarget(listener)))
    }

    /** 建立玩家的新連線處理器。 */
    private fun listener(): ServerGamePacketListenerImpl = WorldRuntimeTestSupport.listener(WorldRuntimeTestSupport.player(playerId))

    /** 把連線處理器登記成玩家目前的連線。 */
    private fun connect(listener: ServerGamePacketListenerImpl): MinecraftObserverConnection = MinecraftObserverConnection(listener, playerId).also(registry::connect)

    /** 從連線處理器收到的請求。 */
    private fun replyTarget(listener: ServerGamePacketListenerImpl): PlayerReplyTarget = PlayerReplyTarget(
        gate = WorldRuntimeTestSupport.allocate(WorldReplyGate::class.java),
        server = WorldRuntimeTestSupport.server(),
        listener = listener,
    )
}
