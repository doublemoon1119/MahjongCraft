package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context

import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 驗證事件位置來源只讀取已發布的不可變記憶體索引。 */
class SnapshotGameEventLocationSourceTest {
    /** 尚未登記的場地沒有位置，不需要查詢世界。 */
    @Test
    fun `unknown venues have no location`() {
        val source = SnapshotGameEventLocationSource(TableLocationRegistry())

        assertNull(source.find(Uuid.random()))
    }

    /** 背景取得的位置保持原值，不受主執行緒後續更新或移除影響。 */
    @Test
    fun `background lookup retains its captured location after index changes`() {
        val registry = TableLocationRegistry()
        val source = SnapshotGameEventLocationSource(registry)
        val venueId = Uuid.random()
        val original = TableLocation(dimensionId = "minecraft:overworld", x = 1, y = 64, z = 2)
        registry.put(venueId, original)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val captured = executor.submit<TableLocation?> { source.find(venueId) }.get()
            registry.put(venueId, original.copy(x = 10))
            registry.remove(venueId)

            assertEquals(original, captured)
            assertNull(executor.submit<TableLocation?> { source.find(venueId) }.get())
        } finally {
            executor.shutdown()
            executor.awaitTermination(Long.MAX_VALUE, TimeUnit.DAYS)
        }
    }
}
