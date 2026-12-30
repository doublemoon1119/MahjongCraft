package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsWonHandDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.SuitDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.TileDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.TileFaceViewDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證對局數據中一次和牌的牌的排列。 */
class StatisticsWonHandTilesTest {
    /** 由左到右是立牌、依宣告順序的副露，最後是與前面隔開的和牌張。蓋住的牌只在自己的副露中。 */
    @Test
    fun `the winning tile comes last after the hand and the melds`() {
        val tiles = assertNotNull(actual = StatisticsWonHandTiles.of(hand(standing = listOf(1, 2), winning = 9, melds = listOf(listOf(3, 4, 5), listOf(6, 7, 8))), maxWidth = 1000, maxHeight = 100))
        val placements = tiles.layout.placements.sortedBy { it.x }

        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7, 8, 9).map(::face), placements.map { tiles.faces[it.tile] })
        assertEquals(listOf(face(3), face(6)), placements.filter { it.faceDown }.map { tiles.faces[it.tile] })
        assertTrue(placements[8].x - placements[7].x > placements[7].x - placements[6].x)
    }

    /** 沒有副露時和牌張接在立牌之後，整列不超出寬度；沒有任何牌面時不顯示。 */
    @Test
    fun `a closed hand ends with the winning tile and an empty hand has no row`() {
        val tiles = assertNotNull(actual = StatisticsWonHandTiles.of(hand(standing = (1..8).toList(), winning = 9), maxWidth = 40, maxHeight = 100))

        assertEquals(face(9), tiles.faces[tiles.layout.placements.maxBy { it.x }.tile])
        assertTrue(tiles.layout.width <= 40.01f)
        assertNull(actual = StatisticsWonHandTiles.of(hand(standing = emptyList(), winning = null), maxWidth = 40, maxHeight = 100))
    }

    /**
     * 建立和牌，每組副露的第一張蓋住。
     *
     * @param standing 立牌的數字。
     * @param winning 和牌張的數字。
     * @param melds 各組副露的數字。
     * @return 和牌的牌面。
     */
    private fun hand(standing: List<Int>, winning: Int?, melds: List<List<Int>> = emptyList()): StatisticsWonHandDto = StatisticsWonHandDto(
        points = 1000,
        standingTiles = standing.map(::face),
        winningTile = winning?.let(::face),
        melds = melds.map { StatisticsWonHandDto.Meld(tiles = it.map(::face), faceDownIndexes = setOf(0)) },
        detailFields = emptyList(),
    )

    /** 建立一張萬子的牌面。 */
    private fun face(value: Int): TileFaceViewDto = TileFaceViewDto(TileDto.Numeric(SuitDto.CHARACTER, value), emptyList(), null)
}
