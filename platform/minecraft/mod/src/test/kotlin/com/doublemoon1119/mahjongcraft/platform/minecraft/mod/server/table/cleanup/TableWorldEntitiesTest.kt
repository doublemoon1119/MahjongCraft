package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.toTableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.TableWorldEntityClearer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.keyId
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import net.minecraft.core.BlockPos
import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.level.Level
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 同 UUID 過期副本的世界清除與停止期間的替換清除。 */
class TableWorldEntitiesTest {
    /** 桌子 UUID。 */
    private val tableId = Uuid.random()

    /** 主世界。 */
    private val overworld = levelIn(Level.OVERWORLD)

    /** 只在過期副本附近的實體。 */
    private val staleOnly = entity()

    /** 兩張桌子的搜尋都找得到的實體。 */
    private val shared = entity()

    /** 只在目前那張桌子附近的實體。 */
    private val currentOnly = entity()

    /** 依控制點位置回傳實體的清除。 */
    private val clearer = MapWorldEntityClearer(mapOf(STALE_POS to listOf(staleOnly, shared), CURRENT_POS to listOf(shared, currentOnly)))

    /** 兩張桌子的搜尋範圍重疊時，只有過期副本找得到的實體會被移除，兩邊都找得到的保留。 */
    @Test
    fun `stale copy keeps entities the current table also finds`() {
        val entities = TableWorldEntities(listOf(clearer))

        val found = entities.findStaleCopyEntities(overworld, tableId, STALE_POS, overworld.toTableLocation(CURRENT_POS))

        assertEquals(listOf(staleOnly), found)
    }

    /** 目前那張桌子在別的維度時不排除：相同座標不代表同一批實體。 */
    @Test
    fun `stale copy does not exclude by coordinates of another dimension`() {
        val entities = TableWorldEntities(listOf(clearer))
        val current = TableLocation(Level.NETHER.keyId.toString(), CURRENT_POS.x, CURRENT_POS.y, CURRENT_POS.z)

        val found = entities.findStaleCopyEntities(overworld, tableId, STALE_POS, current)

        assertEquals(listOf(staleOnly, shared), found)
        assertEquals(listOf(STALE_POS), clearer.searchedAt)
    }

    /** 判斷過期副本：索引指向同一個位置或沒有登記時不是，指向另一個座標或維度時是。 */
    @Test
    fun `stale copy is a removal whose index points elsewhere`() {
        val entities = TableWorldEntities(listOf(clearer))
        val sameCoordsInNether = TableLocation(Level.NETHER.keyId.toString(), STALE_POS.x, STALE_POS.y, STALE_POS.z)

        assertNull(entities.currentElsewhere(overworld, STALE_POS, null))
        assertNull(entities.currentElsewhere(overworld, STALE_POS, overworld.toTableLocation(STALE_POS)))
        assertEquals(overworld.toTableLocation(CURRENT_POS), entities.currentElsewhere(overworld, STALE_POS, overworld.toTableLocation(CURRENT_POS)))
        assertEquals(sameCoordsInNether, entities.currentElsewhere(overworld, STALE_POS, sameCoordsInNether))
    }

    /**
     * 停止期間的替換清除依位置索引決定：
     *
     * - 沒有可用的索引：不清除。
     * - 索引沒有這個 UUID 或就是被移除的位置：一般清除。
     * - 索引指向別處：只搜尋，不做一般清除。
     */
    @Test
    fun `replacement while stopping decides by the available index`() {
        fun cleanup(index: Map<Uuid, TableLocationEntry>?): MapWorldEntityClearer {
            val recording = MapWorldEntityClearer(emptyMap())
            ReplacedTableWorldCleanup(entities = TableWorldEntities(listOf(recording)), locations = { index }).clear(overworld, tableId, STALE_POS)
            return recording
        }

        val unavailable = cleanup(null)
        assertTrue(unavailable.searchedAt.isEmpty() && unavailable.clearedAt.isEmpty())

        val unknown = cleanup(emptyMap())
        assertEquals(listOf(STALE_POS), unknown.clearedAt)

        val same = cleanup(mapOf(tableId to TableLocationEntry(tableId, overworld.toTableLocation(STALE_POS), revision = 1)))
        assertEquals(listOf(STALE_POS), same.clearedAt)

        val elsewhere = cleanup(mapOf(tableId to TableLocationEntry(tableId, overworld.toTableLocation(CURRENT_POS), revision = 1)))
        assertTrue(elsewhere.clearedAt.isEmpty())
        assertEquals(listOf(STALE_POS, CURRENT_POS), elsewhere.searchedAt)
    }

    /** 依控制點位置回傳固定實體，並記錄搜尋與清除的位置。 */
    private class MapWorldEntityClearer(private val entities: Map<BlockPos, List<Entity>>) : TableWorldEntityClearer {
        /** 搜尋過的控制點位置，依呼叫順序。 */
        val searchedAt = mutableListOf<BlockPos>()

        /** 清除過的控制點位置，依呼叫順序。 */
        val clearedAt = mutableListOf<BlockPos>()

        override fun findIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): List<Entity> = entities[controllerPos].orEmpty().also { searchedAt += controllerPos }

        override fun clearIn(world: ServerLevel, tableId: Uuid, controllerPos: BlockPos): Int = 0.also { clearedAt += controllerPos }
    }

    private companion object {
        init {
            MinecraftTestBootstrap.ensure()
        }

        /** 目前登記的桌子控制點。 */
        val CURRENT_POS = BlockPos(0, 64, 0)

        /** 過期副本的控制點，搜尋範圍與 [CURRENT_POS] 重疊。 */
        val STALE_POS = BlockPos(4, 64, 0)

        /** 建立維度為 [dimension] 的世界。 */
        fun levelIn(dimension: ResourceKey<Level>): ServerLevel = WorldRuntimeTestSupport.level(WorldRuntimeTestSupport.server()).also {
            WorldRuntimeTestSupport.put(it, Level::class.java, "dimension", dimension)
        }

        /** 下一個實體的網路識別碼。實體以這個識別碼比較相等。 */
        var nextEntityId = 1

        /** 建立一個只用來比對身分的實體。 */
        fun entity(): Entity = WorldRuntimeTestSupport.allocate(ArmorStand::class.java).also {
            WorldRuntimeTestSupport.put(target = it, owner = Entity::class.java, name = "id", value = nextEntityId++)
        }
    }
}
