@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.MahjongTableControllerState
import net.minecraft.nbt.CompoundTag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 驗證麻將桌狀態的 NBT 存讀檔。 */
class MahjongTableControllerStateNbtTest {
    /** 桌子 ID、呈現的場次與兩條時間軸都能經由 NBT 往返保存。 */
    @Test
    fun `state survives nbt round trip`() {
        val original = MahjongTableControllerState {}
        original.beginMatch(Uuid.random())
        original.extendPresentationUntil(120L)
        original.extendContinuingWinPresentationUntil(80L)
        val nbt = CompoundTag().also(original::writeNbt)

        val restored = MahjongTableControllerState {}.also { it.readNbt(nbt) }

        assertEquals(original.tableId, restored.tableId)
        assertEquals(original.presentedMatchId, restored.presentedMatchId)
        assertEquals(120L, restored.presentationBusyUntilGameTime)
        assertEquals(80L, restored.continuingWinPresentationBusyUntilGameTime)
    }

    /** 還沒呈現過任何一場的狀態讀回後仍沒有場次。 */
    @Test
    fun `state without a presented match reads back without one`() {
        val nbt = CompoundTag().also(MahjongTableControllerState {}::writeNbt)

        val restored = MahjongTableControllerState {}.also { it.readNbt(nbt) }

        assertNull(restored.presentedMatchId)
    }

    /** 損壞的桌子 ID 不覆蓋目前的 ID。 */
    @Test
    fun `corrupt table id keeps current id`() {
        val state = MahjongTableControllerState {}
        val generated = state.tableId

        state.readNbt(CompoundTag().apply { putString("TableId", "not-a-uuid") })

        assertEquals(generated, state.tableId)
    }
}
