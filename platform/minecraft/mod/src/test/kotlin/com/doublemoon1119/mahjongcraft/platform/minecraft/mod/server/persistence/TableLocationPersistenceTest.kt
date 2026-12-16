package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 停止收尾期間可用的位置索引。 */
class TableLocationPersistenceTest {
    /** 從未載入成功時沒有可用的索引；載入中為即時索引；解除之後為解除當下的快照，不受之後的變動影響；再次載入時丟棄快照。 */
    @Test
    fun `locations while stopping follow the attachment`() {
        val registry = TableLocationRegistry()
        val persistence = TableLocationPersistence(registry, MahjongDataStatus())
        val tableId = Uuid.random()

        assertNull(persistence.locationsWhileStopping())
        persistence.detach()
        assertNull(persistence.locationsWhileStopping())

        WorldRuntimeTestSupport.put(
            target = persistence,
            owner = TableLocationPersistence::class.java,
            name = "savedData",
            value = WorldRuntimeTestSupport.allocate(MahjongTableLocationsSavedData::class.java),
        )
        val entry = registry.put(tableId, TableLocation("minecraft:overworld", 0, 64, 0))
        assertEquals(mapOf(tableId to entry), persistence.locationsWhileStopping())

        persistence.detach()
        registry.put(Uuid.random(), TableLocation("minecraft:overworld", 8, 64, 0))
        assertEquals(mapOf(tableId to entry), persistence.locationsWhileStopping())

        assertFails { persistence.attach(WorldRuntimeTestSupport.server()) }
        assertNull(persistence.locationsWhileStopping(), "a failed attach must not keep the previous session's snapshot")
    }
}
