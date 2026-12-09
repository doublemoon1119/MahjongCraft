@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.entity.MahjongTableBlockEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.RecordingServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TablePropPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongPlayerAreaPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongTileWallPresenter
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.entity.BlockEntity
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證早期收集到的桌子載入，在登記時區塊已卸載就不登記。 */
class TableLocationValidationServiceTest {
    /**
     * 存檔還沒就緒時收集類入口收到一張桌子的方塊實體載入；到了登記的 tick 邊界，所在區塊已經卸載：不讀控制點、不寫位置索引。
     *
     * - 世界是空的物件，讀取控制點就會失敗，所以沒有例外代表沒有去讀。
     * - 區塊判斷被問過一次，代表這筆載入確實被消費，不是從沒排入。
     * - 區塊仍載入的對照由遊戲內自動測試的開服前載入涵蓋。
     */
    @Test
    fun `an early table load whose chunk unloaded before registration is not indexed`() {
        val server = WorldRuntimeTestSupport.server()
        val level = WorldRuntimeTestSupport.level(server)
        val locations = TableLocationRegistry()
        val service = TableLocationValidationService(
            locations = locations,
            cleanupService = WorldRuntimeTestSupport.allocate(OrphanedTableCleanupService::class.java),
            cleanupQueue = WorldRuntimeTestSupport.allocate(TableCleanupQueue::class.java),
            diceRollPresenter = unused(MahjongDiceRollPresenter::class.java),
            tileWallPresenter = unused(MahjongTileWallPresenter::class.java),
            playerAreaPresenter = unused(MahjongPlayerAreaPresenter::class.java),
            tablePropPresenter = unused(TablePropPresenter::class.java),
            tablePropRefreshQueue = TablePropRefreshQueue(),
            presentationClearer = { _, _, _, _ -> error("unused") },
        )
        val chunkChecks = mutableListOf<Pair<Int, Int>>()
        service.isChunkLoaded = { _, chunkX, chunkZ -> false.also { chunkChecks += chunkX to chunkZ } }
        val events = RecordingServerEvents()
        service.registerEvents(events)
        service.startSession(server)
        val table = WorldRuntimeTestSupport.allocate(MahjongTableBlockEntity::class.java)
        WorldRuntimeTestSupport.put(table, BlockEntity::class.java, "worldPosition", TABLE)

        events.blockEntityLoad.forEach { it(table, level) }
        repeat(2) { events.fire("tickEnd", server) }

        assertEquals(listOf((TABLE.x shr 4) to (TABLE.z shr 4)), chunkChecks)
        assertEquals(emptyMap(), locations.snapshot())
    }

    /**
     * 建立一個不會被呼叫的介面實作。
     *
     * @param T 介面型別。
     * @param type 介面。
     * @return 任何呼叫都會失敗的實作。
     */
    private fun <T> unused(type: Class<T>): T = type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ -> error("${method.name} is not used in this test") })

    private companion object {
        /** 桌子控制點的位置，跨在非原點的區塊。 */
        val TABLE: BlockPos = BlockPos(37, 64, -20)
    }
}
