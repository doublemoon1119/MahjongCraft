package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.state

import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [TableSourceRegistry] 的狀態轉換。 */
class TableSourceRegistryTest {
    /** 沒有紀錄的場地不可用；登記後等待重建，重建完成後以新的識別碼可用。 */
    @Test
    fun `a registered table becomes available once its rebuild completes`() {
        val fixture = Fixture()
        assertFalse(fixture.sources.isAvailable(fixture.tableId))

        val pending = assertNotNull(fixture.sources.register(fixture.entryAt(HERE)))
        assertFalse(fixture.sources.isAvailable(fixture.tableId))
        val activation = fixture.sources.nextActivation()
        assertTrue(fixture.sources.activate(fixture.tableId, pending.attempt, activation))

        assertTrue(fixture.sources.isAvailable(fixture.tableId))
        assertEquals(activation, fixture.sources.current(fixture.tableId))
        assertNull(fixture.sources.register(fixture.locations.get(fixture.tableId)!!), "Registering the same entry again changes nothing")
    }

    /** 重建期間桌子消失或再次登記：舊的重建不生效。 */
    @Test
    fun `a rebuild of a replaced attempt does not take effect`() {
        val fixture = Fixture()
        val first = assertNotNull(fixture.sources.register(fixture.entryAt(HERE)))
        fixture.sources.markLost(first.entry)

        assertFalse(fixture.sources.activate(fixture.tableId, first.attempt, fixture.sources.nextActivation()))
        assertIs<TableSource.Missing>(fixture.sources.get(fixture.tableId))

        val moved = assertNotNull(fixture.sources.register(fixture.entryAt(THERE)))
        assertFalse(fixture.sources.activate(fixture.tableId, first.attempt, fixture.sources.nextActivation()))
        assertTrue(fixture.sources.activate(fixture.tableId, moved.attempt, fixture.sources.nextActivation()))
    }

    /** 同 UUID 的桌子已在別處接手後，舊位置的消失不影響它。 */
    @Test
    fun `losing an obsolete copy leaves the current source alone`() {
        val fixture = Fixture()
        val old = fixture.ready(HERE)
        val current = fixture.ready(THERE)

        assertNull(fixture.sources.markLost(old))
        assertTrue(fixture.sources.isAvailable(fixture.tableId))
        assertNotNull(fixture.sources.markLost(current))
        assertFalse(fixture.sources.isAvailable(fixture.tableId))
    }

    /** 消失後放回原位：位置項目換新，等待重建。 */
    @Test
    fun `a table returning to the same place waits for a rebuild`() {
        val fixture = Fixture()
        val lost = fixture.ready(HERE)
        fixture.sources.markLost(lost)
        fixture.locations.markLost(lost)

        val pending = assertNotNull(fixture.sources.register(fixture.entryAt(HERE)))

        assertTrue(pending.entry !== lost)
        assertFalse(fixture.sources.isAvailable(fixture.tableId))
    }

    /** 重建期間生成的實體蓋上這次重建完成後的標記；重建結束後、其他場地與另一次執行期都不用它。 */
    @Test
    fun `entities spawned during a rebuild carry the stamp of that rebuild`() {
        val fixture = Fixture()
        val pending = assertNotNull(fixture.sources.register(fixture.entryAt(HERE)))
        val other = Uuid.random()
        val activation = fixture.sources.nextActivation()

        val (during, otherDuring) = fixture.sources.rebuilding(fixture.tableId, activation) {
            fixture.sources.spawnStamp(fixture.tableId) to fixture.sources.spawnStamp(other)
        }
        assertNull(fixture.sources.stamp(fixture.tableId), "The table is not available while it is rebuilt")
        assertNull(otherDuring)
        assertNull(fixture.sources.spawnStamp(fixture.tableId), "The rebuild stamp ends with the rebuild")

        assertTrue(fixture.sources.activate(fixture.tableId, pending.attempt, activation))
        val stamp = assertNotNull(fixture.sources.stamp(fixture.tableId))
        assertEquals(stamp, during)
        assertEquals(stamp, fixture.sources.spawnStamp(fixture.tableId))

        fixture.sources.clear()
        val again = assertNotNull(fixture.sources.register(fixture.locations.get(fixture.tableId)!!))
        assertTrue(fixture.sources.activate(fixture.tableId, again.attempt, activation))
        assertTrue(fixture.sources.stamp(fixture.tableId) != stamp, "Another server session never reuses a stamp")
    }

    /**
     * 受測物件與位置索引。
     */
    private class Fixture {
        /** 測試的桌子。 */
        val tableId: Uuid = Uuid.random()

        /** 位置索引。 */
        val locations = TableLocationRegistry()

        /** 受測物件。 */
        val sources = TableSourceRegistry()

        /**
         * 把桌子登記在 [location]。
         *
         * @param location 位置。
         * @return 位置項目。
         */
        fun entryAt(location: TableLocation) = locations.put(tableId, location)

        /**
         * 把桌子登記在 [location] 並完成重建。
         *
         * @param location 位置。
         * @return 位置項目。
         */
        fun ready(location: TableLocation) = entryAt(location).also { entry ->
            val pending = checkNotNull(sources.register(entry))
            check(sources.activate(tableId, pending.attempt, sources.nextActivation()))
        }
    }

    private companion object {
        /** 第一個位置。 */
        val HERE = TableLocation("minecraft:overworld", 0, 64, 0)

        /** 第二個位置。 */
        val THERE = TableLocation("minecraft:overworld", 64, 64, 0)
    }
}
