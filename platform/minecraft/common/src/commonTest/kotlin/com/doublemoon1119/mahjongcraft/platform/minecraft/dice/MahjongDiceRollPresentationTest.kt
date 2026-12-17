package com.doublemoon1119.mahjongcraft.platform.minecraft.dice

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSide
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.uuid.Uuid

/** [MahjongDiceRollPresentation] 的權威輸入驗證測試。 */
class MahjongDiceRollPresentationTest {
    /** 兩顆與三顆骰子應保留各自點數及 animation seed。 */
    @Test
    fun `presentation accepts two or three authoritative dice`() {
        listOf(2, 3).forEach { diceCount ->
            val dice = List(diceCount) { index -> MahjongDicePresentation(index + 1, 100L + index, Uuid.random()) }
            val presentation = presentation(dice = dice)

            assertEquals(dice, presentation.dice)
        }
    }

    /** 一顆或四顆骰子尚未具有安全桌面 layout，應拒絕呈現。 */
    @Test
    fun `presentation rejects unsupported dice counts`() {
        assertFailsWith<IllegalArgumentException> {
            presentation(dice = listOf(MahjongDicePresentation(1, 1L, Uuid.random())))
        }
        assertFailsWith<IllegalArgumentException> {
            presentation(dice = List(4) { MahjongDicePresentation(1, it.toLong(), Uuid.random()) })
        }
    }

    /** 無效點數與負投擲序號應在版本 adapter 前被拒絕。 */
    @Test
    fun `presentation rejects invalid authoritative values`() {
        assertFailsWith<IllegalArgumentException> { MahjongDicePresentation(0, 1L, Uuid.random()) }
        assertFailsWith<IllegalArgumentException> { MahjongDicePresentation(7, 1L, Uuid.random()) }
        assertFailsWith<IllegalArgumentException> { presentation(rollSequence = -1) }
    }

    /** 骰子與結果舞台的實體識別碼重複時拒絕，之後以識別碼移除時才不會移錯實體。 */
    @Test
    fun `presentation rejects repeated entity identifiers`() {
        val repeated = Uuid.random()
        assertFailsWith<IllegalArgumentException> {
            presentation(dice = listOf(MahjongDicePresentation(1, 1L, repeated), MahjongDicePresentation(2, 2L, repeated)))
        }
        assertFailsWith<IllegalArgumentException> {
            presentation(dice = listOf(MahjongDicePresentation(1, 1L, repeated), MahjongDicePresentation(2, 2L, Uuid.random())), stageEntityId = repeated)
        }
    }

    /**
     * 建立具有固定桌子資料的測試 presentation。
     *
     * @param rollSequence 擲骰序號。
     * @param dice 權威骰子點數、動畫 seed 與實體識別碼。
     * @param stageEntityId 結果舞台的實體識別碼。
     * @return 供測試使用的骰子呈現資料。
     */
    private fun presentation(
        rollSequence: Long = 0,
        dice: List<MahjongDicePresentation> = listOf(
            MahjongDicePresentation(1, 1L, Uuid.random()),
            MahjongDicePresentation(2, 2L, Uuid.random()),
        ),
        stageEntityId: Uuid = Uuid.random(),
    ): MahjongDiceRollPresentation = MahjongDiceRollPresentation(
        tableId = TABLE_ID,
        matchId = Uuid.random(),
        tableLocation = TableLocation("minecraft:overworld", 0, 64, 0),
        tableFacing = MahjongTableFacing.NORTH,
        throwSide = MahjongTableSide.SOUTH,
        rollSequence = rollSequence,
        dice = dice,
        rollKey = Uuid.random(),
        stageEntityId = stageEntityId,
    )

    /** 測試使用的固定桌子 UUID。 */
    private companion object {
        /** 此測試共用的桌子識別碼。 */
        val TABLE_ID: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000001")
    }
}
