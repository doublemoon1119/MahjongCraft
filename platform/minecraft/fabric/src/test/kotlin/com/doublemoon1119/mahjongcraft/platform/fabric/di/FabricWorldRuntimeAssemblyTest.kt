package com.doublemoon1119.mahjongcraft.platform.fabric.di

import com.doublemoon1119.mahjongcraft.platform.fabric.loader.FabricServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap.WorldRuntimeLifecycle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimePlayerContract
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.gameServer
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.minecraft.server.MinecraftServer
import net.minecraft.server.dedicated.DedicatedServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.ChestBlockEntity
import org.koin.core.module.Module
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

/** 以 Fabric 的伺服器端服務組合執行共用的存檔執行環境組裝測試，並經由 Fabric 實際的事件登記開啟存檔。 */
class FabricWorldRuntimeAssemblyTest : WorldRuntimePlayerContract() {
    override fun serverModule(): Module = fabricServerModule

    /**
     * 經由 [FabricServerEvents] 登記，再以 Fabric API 自己的事件依序手動觸發 `SERVER_STARTING` 與 `BLOCK_ENTITY_LOAD`：
     * 前者發布這一次的執行環境，後者在 started 之前把方塊實體轉送給它。
     *
     * - 漏接其中一個事件或漏接轉送時測試會失敗；實際的啟動時機不在這裡驗證。
     * - 以一般的箱子方塊實體觀察轉送；正式服務只處理麻將桌的方塊實體，不會用到空的物件。
     */
    @Test
    fun `fabric events open the world before its levels load`() {
        val koin = startProduction()
        WorldRuntimeLifecycle(koin = koin, developmentTools = emptyList()).install(FabricServerEvents)
        val holder = koin.get<WorldRuntimeHolder>()
        val server = allocate(DedicatedServer::class.java)
        val level = allocate(ServerLevel::class.java)
        ServerLevel::class.java.getDeclaredField("server").apply { isAccessible = true }.set(level, server)
        val blockEntity = allocate(ChestBlockEntity::class.java)
        assertNull(holder.findOwnedBy(server))

        ServerLifecycleEvents.SERVER_STARTING.invoker().onServerStarting(server)
        val runtime = assertNotNull(holder.findOwnedBy(server))
        val loaded = mutableListOf<BlockEntity>()
        runtime.events.withEntryKind(WorldEntryKind.COLLECT).onBlockEntityLoad { entity, _ -> loaded += entity }
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.invoker().onLoad(blockEntity, level)

        assertEquals(listOf<BlockEntity>(blockEntity), loaded)
    }

    /** Fabric 的離線事件在別的執行緒觸發時，只排給伺服器主執行緒處理。伺服器開始關閉後也一樣。 */
    @Test
    fun `a disconnect reported by another thread is handled on the server thread`() {
        listOf(false, true).forEach { stopped ->
            val queue = ConcurrentLinkedQueue<Runnable>()
            val server = schedulingServer(queue)
            MinecraftServer::class.java.getDeclaredField("stopped").apply { isAccessible = true }.setBoolean(server, stopped)
            val left = mutableListOf<ServerPlayer>()
            FabricServerEvents.onPlayerDisconnect { if (it.gameServer === server) left += it }

            val player = disconnect(server)

            assertEquals(emptyList(), left, "The listener must not run on the reporting thread (stopped: $stopped)")
            generateSequence(queue::poll).forEach(Runnable::run)
            assertSame(player, left.single(), "The listener runs once on the server thread (stopped: $stopped)")
        }
    }

    /** 離線事件已經在伺服器主執行緒觸發時，當場處理。 */
    @Test
    fun `a disconnect on the server thread is handled at once`() {
        val queue = ConcurrentLinkedQueue<Runnable>()
        val server = schedulingServer(queue)
        put(server, MinecraftServer::class.java, "serverThread", Thread.currentThread())
        val left = mutableListOf<ServerPlayer>()
        FabricServerEvents.onPlayerDisconnect { if (it.gameServer === server) left += it }

        val player = disconnect(server)

        assertSame(player, left.single(), "The listener runs before the event returns")
        assertEquals(emptyList(), queue.toList())
    }

    /**
     * 在目前的執行緒觸發 Fabric 的離線事件。
     *
     * @param server 玩家所在的伺服器。
     * @return 離線的玩家。
     */
    private fun disconnect(server: MinecraftServer): ServerPlayer {
        val player = allocate(ServerPlayer::class.java)
        put(player, ServerPlayer::class.java, "server", server)
        val handler = allocate(ServerGamePacketListenerImpl::class.java)
        put(handler, ServerGamePacketListenerImpl::class.java, "player", player)
        ServerPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(handler, server)
        return player
    }
}
