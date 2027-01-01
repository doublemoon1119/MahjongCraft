package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.PresentedTableRecord
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption.TableAdoptionRecord
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.compoundAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readCompound
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.readList
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileRowKey
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

/** [MahjongTableAdoptionSavedData] 的 NBT 往返與讀不懂時的處理。 */
class MahjongTableAdoptionSavedDataTest {
    private fun entry() = TableLocationEntry(Uuid.random(), TableLocation("minecraft:overworld", 3, -60, 17), revision = 4)

    private fun presented() = PresentedTableRecord(
        matchId = Uuid.random(),
        openingGeneration = 2,
        tableState = "{\"桌況\":\"" + "x".repeat(70_000) + "\"}",
        arrangement = listOf(
            ArrangedTile(Uuid.random(), TileRowKey(TileRegion.HAND, Uuid.random(), null), 3, MahjongTileWallPlacement(1.5, 64.0, -2.25, 90f), TilePose.UPRIGHT, unsorted = true),
            ArrangedTile(Uuid.random(), TileRowKey(TileRegion.MELD, Uuid.random(), "chi-1"), 0, MahjongTileWallPlacement(0.0, 64.1, 0.5, -45f), TilePose.FACE_UP),
            ArrangedTile(Uuid.random(), TileRowKey(TileRegion.WALL, null, null), 7, MahjongTileWallPlacement(2.0, 64.0, 2.0, 0f), TilePose.FACE_DOWN),
        ),
        presentationKey = Uuid.random(),
    )

    /** 完整的紀錄（包括超過 NBT 字串上限的桌況、各種擺放）與沒有對局的紀錄都通過往返。 */
    @Test
    fun `records survive an nbt round trip`() {
        val withGame = TableAdoptionRecord(entry(), MahjongTableFacing.EAST, "mahjongcraft.activation/a/1", setOf(Uuid.random(), Uuid.random()), presented())
        val withoutGame = TableAdoptionRecord(entry(), MahjongTableFacing.EAST, "mahjongcraft.activation/a/2", emptySet(), presented = null)
        val noOptionalFields = TableAdoptionRecord(entry(), MahjongTableFacing.EAST, "s", emptySet(), presented().copy(arrangement = null, presentationKey = null))

        val nbt = MahjongTableAdoptionSavedData.create { listOf(withGame, withoutGame, noOptionalFields) }.writeData(CompoundTag())

        assertEquals(listOf(withGame, withoutGame, noOptionalFields), MahjongTableAdoptionSavedData.decodeRecords(nbt))
    }

    /** 寫出的是寫出當下 [MahjongTableAdoptionSavedData.records] 提供的內容。 */
    @Test
    fun `writing reads the current records`() {
        val first = TableAdoptionRecord(entry(), MahjongTableFacing.EAST, "s", emptySet(), null)
        val data = MahjongTableAdoptionSavedData.create { listOf(first) }
        val second = TableAdoptionRecord(entry(), MahjongTableFacing.EAST, "s", emptySet(), null)

        data.records = { listOf(second) }

        assertEquals(listOf(second), MahjongTableAdoptionSavedData.decodeRecords(data.writeData(CompoundTag())))
        assertEquals(true, data.isDirty)
    }

    /** 讀不懂的單筆只略過那一筆，同一張桌子重複時保留第一筆。 */
    @Test
    fun `an unreadable or duplicate record is skipped without losing the rest`() {
        val valid = TableAdoptionRecord(entry(), MahjongTableFacing.EAST, "s", emptySet(), presented())
        val nbt = MahjongTableAdoptionSavedData.create { listOf(valid, valid.copy(stamp = "other")) }.writeData(CompoundTag())
        nbt.readList("Tables", Tag.TAG_COMPOUND).add(CompoundTag().apply { putString("TableId", "not-a-uuid") })

        assertEquals(listOf(valid), MahjongTableAdoptionSavedData.decodeRecords(nbt))
    }

    /** 版本不同或沒有版本時整份略過，等於全部改為重建，不擋下世界載入。 */
    @Test
    fun `data with another or no version loads nothing`() {
        val nbt = MahjongTableAdoptionSavedData.create { listOf(TableAdoptionRecord(entry(), MahjongTableFacing.EAST, "s", emptySet(), null)) }.writeData(CompoundTag())

        assertEquals(emptyList(), MahjongTableAdoptionSavedData.decodeRecords(nbt.copy().apply { putInt("Version", 99) }))
        assertEquals(emptyList(), MahjongTableAdoptionSavedData.decodeRecords(nbt.copy().apply { remove("Version") }))
    }

    /** 清單的元素型別不符、牌重複或擺放不是有限值時，那一筆讀不懂而略過，不會被讀成空名單。 */
    @Test
    fun `malformed lists, duplicate tiles and non-finite placements are unreadable`() {
        val valid = TableAdoptionRecord(entry(), MahjongTableFacing.EAST, "s", setOf(Uuid.random()), presented())
        val encoded = MahjongTableAdoptionSavedData.encode(valid)
        val wrongCohort = encoded.copy().apply { put("Cohort", ListTag().apply { add(CompoundTag()) }) }
        val duplicate = encoded.copy().apply {
            val tiles = readCompound("Presented").readList("Arrangement", Tag.TAG_COMPOUND)
            tiles.add(tiles.compoundAt(0).copy())
        }
        val infinite = encoded.copy().apply {
            readCompound("Presented").readList("Arrangement", Tag.TAG_COMPOUND).compoundAt(0).putDouble("X", Double.POSITIVE_INFINITY)
        }

        listOf(wrongCohort, duplicate, infinite).forEach { malformed ->
            assertFailsWith<IllegalArgumentException> { MahjongTableAdoptionSavedData.decode(malformed) }
        }
        assertEquals(valid, MahjongTableAdoptionSavedData.decode(encoded))
    }
}
