package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 讀檔後還沒判斷的桌面紀錄。 */
class TableAdoptionCandidatesTest {
    private fun record() = TableAdoptionRecord(TableLocationEntry(Uuid.random(), TableLocation("minecraft:overworld", 0, 64, 0), 1), MahjongTableFacing.NORTH, "s", emptySet(), null)

    /** 取出後不再保留；沒有取出的留到下一次存檔。 */
    @Test
    fun `taken records leave and the rest remain`() {
        val candidates = TableAdoptionCandidates()
        val first = record()
        val second = record()
        candidates.load(listOf(first, second))

        assertEquals(first, candidates.take(first.entry.tableId))

        assertNull(candidates.get(first.entry.tableId))
        assertNull(candidates.take(first.entry.tableId))
        assertEquals(listOf(second), candidates.remaining().toList())
        candidates.clear()
        assertEquals(emptyList(), candidates.remaining().toList())
    }
}
