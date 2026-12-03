@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.fabric.di

import com.doublemoon1119.mahjongcraft.platform.fabric.loader.FabricServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap.WorldRuntimeLifecycle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimePlayerContract
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.minecraft.server.dedicated.DedicatedServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.ChestBlockEntity
import org.koin.core.module.Module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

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
}
