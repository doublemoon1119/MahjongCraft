package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableControllerState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table.v0.readNbt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.entity.MahjongTableBlockEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import net.minecraft.nbt.CompoundTag
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** 驗證存檔資料讀不懂的桌子不被當成可用的桌子。 */
class MahjongTableLookupTest {
    /** 資料可用的控制點找得到，讀不懂的控制點找不到。 */
    @Test
    fun `a table with unreadable data is not a usable table`() {
        val readable = table(MahjongTableControllerState {})
        val unreadable = table(
            state = MahjongTableControllerState {}.also { state ->
                state.readNbt(CompoundTag().apply { put("MahjongCraftTable", CompoundTag().apply { putInt("Version", 99) }) })
            },
        )

        assertNotNull(MahjongTableLookup.of(readable))
        assertNull(MahjongTableLookup.of(unreadable))
    }

    /**
     * 建立持有指定狀態、不經過建構子的內建桌子方塊實體。
     *
     * @param state 桌子狀態。
     * @return 方塊實體。
     */
    private fun table(state: MahjongTableControllerState): MahjongTableBlockEntity = WorldRuntimeTestSupport.allocate(MahjongTableBlockEntity::class.java).also {
        WorldRuntimeTestSupport.put(it, MahjongTableBlockEntity::class.java, "mahjongTableState", state)
    }
}
