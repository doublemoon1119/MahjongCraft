package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.packChunkPos
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.AABB
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 保存名單搜尋的區塊。 */
class TableAdoptionSearchTest {
    /** 桌子的搜尋範圍從 X=16 開始時，實體可以存放在前一個區塊、碰撞箱伸進範圍。 */
    @Test
    fun `search covers the chunk beside the boundary`() {
        val bounds = AABB(BlockPos(48, 64, 48)).inflate(TableAdoptionCapture.SEARCH_RADIUS)
        val neighbor = packChunkPos(0, 1)
        assertFalse(neighbor in TableAdoptionCapture.chunksIn(bounds))
        assertTrue(neighbor in TableAdoptionCapture.chunksIn(bounds.inflate(TableAdoptionCapture.SECTION_MARGIN)))
    }
}
