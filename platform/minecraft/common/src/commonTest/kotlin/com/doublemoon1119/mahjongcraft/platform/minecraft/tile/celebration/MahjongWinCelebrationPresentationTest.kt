package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 驗證胡牌演出何時讓胡牌張單獨倒下。 */
class MahjongWinCelebrationPresentationTest {
    /** 只有不攤開手牌、自摸且胡牌張在手牌裡時，胡牌張才單獨倒下。 */
    @Test
    fun `only a concealed tsumo lays the winning tile down alone`() {
        val winningTileId = Uuid.random()
        val cases = listOf(
            Triple(false, true, true) to true,
            Triple(true, true, true) to false,
            Triple(false, false, true) to false,
            Triple(false, true, false) to false,
        )
        cases.forEach { (input, expected) ->
            val (revealsHand, isTsumo, inHand) = input
            val presentation = presentation(
                winningTileId = winningTileId,
                standingTileIds = listOf(Uuid.random()) + listOfNotNull(winningTileId.takeIf { inHand }),
                isTsumo = isTsumo,
                revealsHand = revealsHand,
            )

            assertEquals(expected, presentation.laysDownWinningTileAlone, "revealsHand=$revealsHand isTsumo=$isTsumo inHand=$inHand")
        }
    }

    /**
     * 建立胡牌演出資料。
     *
     * @param winningTileId 胡牌張。
     * @param standingTileIds 整理後的立牌。
     * @param isTsumo 是否自摸。
     * @param revealsHand 是否攤開手牌。
     * @return 第一個座位的胡牌演出資料。
     */
    private fun presentation(
        winningTileId: Uuid,
        standingTileIds: List<Uuid>,
        isTsumo: Boolean,
        revealsHand: Boolean,
    ): MahjongWinCelebrationPresentation = MahjongWinCelebrationPresentation(
        tableId = Uuid.random(),
        matchId = Uuid.random(),
        tableLocation = TableLocation("minecraft:overworld", 0, 64, 0),
        tableFacing = MahjongTableFacing.NORTH,
        seatLayout = MahjongTableSeatLayout.forPlayerCount(4),
        tileLayout = TableTileLayoutProfile(),
        seatIndex = 0,
        organizedStandingTileIds = standingTileIds,
        handShift = 0.0,
        winningTileId = winningTileId,
        isTsumo = isTsumo,
        revealsHand = revealsHand,
        flippedClosedKanTileIds = emptyList(),
    )
}
