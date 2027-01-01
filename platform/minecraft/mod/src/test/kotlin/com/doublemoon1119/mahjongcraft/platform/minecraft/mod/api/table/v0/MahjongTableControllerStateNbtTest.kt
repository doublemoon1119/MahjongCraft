package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table.v0

import com.doublemoon1119.mahjongcraft.format.persistence.version.ConsecutiveMigrations
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableControllerState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.nbt.readTableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.nbt.unreadableReason
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readCompound
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readInt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readString
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.tagKeys
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.StringTag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證麻將桌狀態的 NBT 存讀檔，以及讀不懂的資料如何保留。 */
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
        assertFalse(restored.isUnreadable)
    }

    /** MahjongCraft 的欄位都放在自己的子區塊，不和方塊實體自己的欄位混在一起。 */
    @Test
    fun `table data is written into its own compound with a version`() {
        val nbt = CompoundTag().also(MahjongTableControllerState {}::writeNbt)

        assertEquals(setOf(ROOT), nbt.tagKeys)
        assertEquals(1, nbt.readCompound(ROOT).readInt("Version"))
    }

    /** 還沒呈現過任何一場的狀態讀回後仍沒有場次。 */
    @Test
    fun `state without a presented match reads back without one`() {
        val nbt = CompoundTag().also(MahjongTableControllerState {}::writeNbt)

        val restored = MahjongTableControllerState {}.also { it.readNbt(nbt) }

        assertNull(restored.presentedMatchId)
    }

    /** 沒有桌子資料的方塊（例如剛放下的桌子）保留目前的 ID，仍是可用的桌子。 */
    @Test
    fun `a block without table data keeps its current id`() {
        val state = MahjongTableControllerState {}
        val generated = state.tableId

        state.readNbt(CompoundTag())

        assertEquals(generated, state.tableId)
        assertFalse(state.isUnreadable)
    }

    /** 桌子 ID 損壞時桌子記為讀不懂，存檔時原樣寫回，之後讀到可用的資料就恢復。 */
    @Test
    fun `a corrupt table id is kept unchanged and marks the table unreadable`() {
        val stored = CompoundTag().apply {
            putInt("Version", 1)
            putString("TableId", "not-a-uuid")
            putLong("PresentationBusyUntilGameTime", 5L)
        }
        val state = MahjongTableControllerState {}

        state.readNbt(CompoundTag().apply { put(ROOT, stored.copy()) })

        assertTrue(state.isUnreadable)
        assertNotNull(state.unreadableReason)
        assertEquals(stored, CompoundTag().also(state::writeNbt).get(ROOT))

        val tableId = Uuid.random()
        state.readNbt(CompoundTag().apply { put(ROOT, stored.copy().apply { putString("TableId", tableId.toString()) }) })
        assertFalse(state.isUnreadable)
        assertEquals(tableId, state.tableId)
    }

    /** 較新版本寫入的資料連同不認得的欄位原樣保留，讓新版再開啟時仍讀得到。 */
    @Test
    fun `newer table data is kept unchanged with its unknown fields`() {
        val stored = CompoundTag().apply {
            putInt("Version", 2)
            putString("TableId", Uuid.random().toString())
            putString("FutureField", "kept")
        }
        val state = MahjongTableControllerState {}

        state.readNbt(CompoundTag().apply { put(ROOT, stored.copy()) })

        assertTrue(state.isUnreadable)
        assertEquals(stored, CompoundTag().also(state::writeNbt).get(ROOT))
    }

    /** 沒有版本或子區塊不是 compound 的資料都算讀不懂，原樣保留。 */
    @Test
    fun `table data without a version or of the wrong type is unreadable`() {
        listOf(
            CompoundTag().apply { putString("TableId", Uuid.random().toString()) },
            StringTag.valueOf("broken"),
        ).forEach { stored ->
            val state = MahjongTableControllerState {}

            state.readNbt(CompoundTag().apply { put(ROOT, stored.copy()) })

            assertTrue(state.isUnreadable)
            assertEquals(stored, CompoundTag().also(state::writeNbt).get(ROOT))
        }
    }

    /** 舊版資料經過升級步驟再讀取，存檔時寫成目前版本。 */
    @Test
    fun `older table data is upgraded before it is read`() {
        val tableId = Uuid.random()
        val migrations = ConsecutiveMigrations<CompoundTag>(
            formatName = "test table",
            currentVersion = 2,
            steps = mapOf(
                pair = 1 to { old: CompoundTag -> old.copy().apply { putString("TableId", old.readString("LegacyTableId")) } },
            ),
        )
        val state = MahjongTableControllerState {}

        state.readTableState(
            nbt = CompoundTag().apply {
                put(
                    ROOT,
                    CompoundTag().apply {
                        putInt("Version", 1)
                        putString("LegacyTableId", tableId.toString())
                    },
                )
            },
            migrations = migrations,
        )

        assertFalse(state.isUnreadable)
        assertEquals(tableId, state.tableId)
    }

    /** 測試用的子區塊名稱。 */
    private companion object {
        /** MahjongCraft 桌子資料的子區塊名稱。 */
        const val ROOT = "MahjongCraftTable"
    }
}
