@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import net.minecraft.core.BlockPos
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Marker
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.ChestBlockEntity
import net.minecraft.world.level.chunk.LevelChunk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證載入器事件只轉送到目前存檔，並在 stopped 清理該次的執行環境。 */
class WorldEventRouterTest {
    /** 沒有開啟中的存檔時事件不送到任何地方。 */
    @Test
    fun `events are ignored when no world is open`() {
        val loader = RecordingServerEvents()
        WorldEventRouter(WorldRuntimeHolder()).install(loader)

        loader.fire("started", WorldRuntimeTestSupport.server())
        loader.fire("tickEnd", WorldRuntimeTestSupport.server())
    }

    /**
     * 手動觸發事件路由登記的每一種載入器事件，確認都轉送到目前發布的執行環境；區塊、實體與方塊實體載入在 started 之前觸發。
     *
     * - 沒有開啟中的存檔時：破壞方塊之前回傳允許，互動實體回傳 [InteractionResult.PASS]。
     * - 開啟中的存檔的回傳值原樣交回載入器。
     */
    @Test
    fun `every loader event reaches the open world`() {
        val loader = RecordingServerEvents()
        val holder = WorldRuntimeHolder()
        WorldEventRouter(holder).install(loader)
        val server = WorldRuntimeTestSupport.server()
        val level = WorldRuntimeTestSupport.level(server)
        val player = WorldRuntimeTestSupport.player(Uuid.random(), server)
        val entity = WorldRuntimeTestSupport.allocate(Marker::class.java)
        val chunk = WorldRuntimeTestSupport.allocate(LevelChunk::class.java)
        val blockEntity = WorldRuntimeTestSupport.allocate(ChestBlockEntity::class.java)
        val state = Blocks.STONE.defaultBlockState()

        assertTrue(loader.beforeBreak.single()(level, player, BlockPos.ZERO, state))
        assertEquals(InteractionResult.PASS, loader.useEntity.single()(player, level, InteractionHand.MAIN_HAND, entity))

        val runtime = WorldRuntimeTestSupport.runtime(server)
        val received = mutableListOf<String>()
        with(runtime.events) {
            onServerStarted { received += "started" }
            onServerTickStart { received += "tickStart" }
            onServerTickEnd { received += "tickEnd" }
            onPlayerJoin { received += "playerJoin" }
            onPlayerDisconnect { received += "playerDisconnect" }
            onChunkLoad { _, _ -> received += "chunkLoad" }
            onChunkUnload { _, _ -> received += "chunkUnload" }
            onEntityLoad { _, _ -> received += "entityLoad" }
            onEntityUnload { _, _ -> received += "entityUnload" }
            onBlockEntityLoad { _, _ -> received += "blockEntityLoad" }
            onStartTracking { _, _ -> received += "startTracking" }
            onStopTracking { _, _ -> received += "stopTracking" }
            onBeforePlayerBreakBlock { _, _, _, _ -> false.also { received += "beforeBreak" } }
            onAfterPlayerBreakBlock { _, _, _, _, _ -> received += "afterBreak" }
            onPlayerUseEntity { _, _, _, _ -> InteractionResult.SUCCESS.also { received += "useEntity" } }
            onServerStopping { received += "stopping" }
            onServerStopped { received += "stopped" }
        }
        holder.publish(runtime)

        loader.chunkLoad.single()(level, chunk)
        loader.entityLoad.single()(entity, level)
        loader.blockEntityLoad.single()(blockEntity, level)
        loader.fire("started", server)
        loader.fire("tickStart", server)
        loader.fire("tickEnd", server)
        loader.playerJoin.single()(player)
        loader.startTracking.single()(entity, player)
        loader.stopTracking.single()(entity, player)
        val allowed = loader.beforeBreak.single()(level, player, BlockPos.ZERO, state)
        loader.afterBreak.single()(level, player, BlockPos.ZERO, state, null)
        val interaction = loader.useEntity.single()(player, level, InteractionHand.MAIN_HAND, entity)
        loader.entityUnload.single()(entity, level)
        loader.chunkUnload.single()(level, chunk)
        loader.playerDisconnect.single()(player)
        loader.fire("stopping", server)
        loader.fire("stopped", server)

        val expected = listOf(
            "chunkLoad", "entityLoad", "blockEntityLoad", "started", "tickStart", "tickEnd", "playerJoin", "startTracking", "stopTracking",
            "beforeBreak", "afterBreak", "useEntity", "entityUnload", "chunkUnload", "playerDisconnect", "stopping", "stopped",
        )
        assertEquals(expected, received)
        assertEquals(false, allowed)
        assertEquals(InteractionResult.SUCCESS, interaction)
        assertNull(holder.findOwnedBy(server))
    }

    /** 換了執行環境之後只呼叫新環境的 tick 結束監聽器；向載入器登記的生命週期監聽器數量維持不變。 */
    @Test
    fun `events reach only the current world`() {
        val loader = RecordingServerEvents()
        val holder = WorldRuntimeHolder()
        WorldEventRouter(holder).install(loader)
        val registered = loader.lifecycle.mapValues { it.value.size }
        val received = mutableListOf<String>()
        val first = WorldRuntimeTestSupport.runtime()
        first.events.onServerTickEnd { received += "first" }
        holder.publish(first)

        loader.fire("tickEnd", first.server)
        holder.clear(first)
        val second = WorldRuntimeTestSupport.runtime()
        second.events.onServerTickEnd { received += "second" }
        holder.publish(second)
        loader.fire("tickEnd", second.server)

        assertEquals(listOf("first", "second"), received)
        assertEquals(registered, loader.lifecycle.mapValues { it.value.size })
    }

    /** stopped 的監聽器拋出例外時仍撤除該次的執行環境，例外照常往外傳。 */
    @Test
    fun `stopped clears the runtime even when a listener fails`() {
        val loader = RecordingServerEvents()
        val holder = WorldRuntimeHolder()
        WorldEventRouter(holder).install(loader)
        val runtime = WorldRuntimeTestSupport.runtime()
        runtime.events.onServerStopped { error("listener failed") }
        holder.publish(runtime)

        assertFailsWith<IllegalStateException> { loader.fire("stopped", runtime.server) }

        assertNull(holder.findOwnedBy(runtime.server))
    }

    /** 沒有收到 started 的執行環境在 stopping 的監聽器執行完後撤除，監聽器拋出例外時也一樣，例外照常往外傳。 */
    @Test
    fun `stopping clears a runtime that never started`() {
        val loader = RecordingServerEvents()
        val holder = WorldRuntimeHolder()
        WorldEventRouter(holder).install(loader)
        val quiet = WorldRuntimeTestSupport.runtime()
        val seenDuringStopping = mutableListOf<WorldRuntime?>()
        quiet.events.onServerStopping { seenDuringStopping += holder.findOwnedBy(quiet.server) }
        holder.publish(quiet)

        loader.fire("stopping", quiet.server)

        assertEquals(listOf<WorldRuntime?>(quiet), seenDuringStopping)
        assertNull(holder.findOwnedBy(quiet.server))
        val failing = WorldRuntimeTestSupport.runtime()
        failing.events.onServerStopping { error("listener failed") }
        holder.publish(failing)
        assertFailsWith<IllegalStateException> { loader.fire("stopping", failing.server) }
        assertNull(holder.findOwnedBy(failing.server))
    }

    /** 收到 started 的執行環境在 stopping 之後仍保留，關服途中的玩家離線照常送到它，到 stopped 才撤除。 */
    @Test
    fun `stopping keeps a runtime that started until stopped`() {
        val loader = RecordingServerEvents()
        val holder = WorldRuntimeHolder()
        WorldEventRouter(holder).install(loader)
        val runtime = WorldRuntimeTestSupport.runtime()
        holder.publish(runtime)

        loader.fire("started", runtime.server)
        loader.fire("stopping", runtime.server)

        assertSame(runtime, holder.findOwnedBy(runtime.server))
        loader.fire("stopped", runtime.server)
        assertNull(holder.findOwnedBy(runtime.server))
    }

    /** 只收到 stopped 時先轉送 stopping 再轉送 stopped，之後撤除；已經轉送過 stopping 時不重複轉送。 */
    @Test
    fun `stopped forwards a missing stopping first`() {
        val loader = RecordingServerEvents()
        val holder = WorldRuntimeHolder()
        WorldEventRouter(holder).install(loader)
        val skipped = WorldRuntimeTestSupport.runtime()
        val received = mutableListOf<String>()
        skipped.events.onServerStopping { received += "stopping" }
        skipped.events.onServerStopped { received += "stopped" }
        holder.publish(skipped)

        loader.fire("stopped", skipped.server)

        assertEquals(listOf("stopping", "stopped"), received)
        assertNull(holder.findOwnedBy(skipped.server))
        val normal = WorldRuntimeTestSupport.runtime()
        received.clear()
        normal.events.onServerStopping { received += "stopping" }
        normal.events.onServerStopped { received += "stopped" }
        holder.publish(normal)
        loader.fire("started", normal.server)
        loader.fire("stopping", normal.server)
        loader.fire("stopped", normal.server)
        assertEquals(listOf("stopping", "stopped"), received)
    }

    /** 以舊環境為條件的撤除不影響之後發布的執行環境；重複發布拋出例外；只有同一個伺服器實例找得到所有者。 */
    @Test
    fun `clearing an old runtime keeps a newer one`() {
        val holder = WorldRuntimeHolder()
        val stale = WorldRuntimeTestSupport.runtime()
        holder.publish(stale)

        assertSame(stale, holder.findOwnedBy(stale.server))
        assertNull(holder.findOwnedBy(WorldRuntimeTestSupport.server()))
        assertTrue(holder.clear(stale))
        val current = WorldRuntimeTestSupport.runtime()
        holder.publish(current)

        assertTrue(!holder.clear(stale))
        assertSame(current, holder.findOwnedBy(current.server))
        assertFailsWith<IllegalStateException> { holder.publish(WorldRuntimeTestSupport.runtime()) }
    }
}
