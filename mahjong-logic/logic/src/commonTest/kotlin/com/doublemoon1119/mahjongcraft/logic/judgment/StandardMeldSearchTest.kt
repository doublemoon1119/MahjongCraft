package com.doublemoon1119.mahjongcraft.logic.judgment

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileTypeId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** [StandardMeldSearch] 的公式邊界與記憶化。 */
class StandardMeldSearchTest {
    /** 字牌只能組成刻子與對子，連號的字牌不算順子或搭子。 */
    @Test
    fun `honors form only triplets and pairs`() {
        val search = StandardMeldSearch(targetMelds = 4)

        assertEquals(0, search.maxMelds(counts(27 to 1, 28 to 1, 29 to 1)))
        assertEquals(8, search.shantenWithoutPair(counts(27 to 1, 28 to 1, 29 to 1), initialMelds = 0))
        assertEquals(1, search.maxMelds(counts(0 to 1, 1 to 1, 2 to 1)))
    }

    /** 面子數超過目標時以目標計，副露已達目標時照原公式回傳。 */
    @Test
    fun `melds beyond the target are capped`() {
        val search = StandardMeldSearch(targetMelds = 4)
        val fiveTriplets = counts(0 to 3, 9 to 3, 18 to 3, 27 to 3, 28 to 3)

        assertEquals(4, search.maxMelds(fiveTriplets))
        assertEquals(0, search.shantenWithoutPair(fiveTriplets, initialMelds = 0))
        assertEquals(-2, search.shantenWithoutPair(IntArray(34), initialMelds = 5))
    }

    /** 副露面子數不可為負數，但超過目標的既有語意仍保留。 */
    @Test
    fun `initial melds must not be negative`() {
        val search = StandardMeldSearch(targetMelds = 4)

        assertFailsWith<IllegalArgumentException> {
            search.shantenWithoutPair(IntArray(34), initialMelds = -1)
        }
    }

    /** 不同組牌的剩餘牌型共用記憶時互不混淆，例如數牌只剩一張 5 與字牌 1、4、1 張。 */
    @Test
    fun `memoized patterns of different groups stay apart`() {
        val search = StandardMeldSearch(targetMelds = 4)

        assertEquals(0, search.maxMelds(counts(4 to 1)))
        assertEquals(1, search.maxMelds(counts(4 to 1, 27 to 1, 28 to 4, 29 to 1)))
    }

    /** 標準型向聽數取所有雀頭選擇與不選雀頭中的最小值；和牌為 -1，聽牌為 0，並還原計數陣列。 */
    @Test
    fun `standard shanten picks the best pair`() {
        val search = StandardMeldSearch(targetMelds = 4)
        val complete = counts(0 to 1, 1 to 1, 2 to 1, 9 to 3, 18 to 3, 27 to 3, 31 to 2)
        val tenpai = counts(0 to 1, 1 to 1, 9 to 3, 18 to 3, 27 to 3, 31 to 2)
        val noPair = counts(0 to 1, 1 to 1, 2 to 1, 9 to 3, 18 to 3, 27 to 3, 31 to 1)

        assertEquals(-1, search.standardShanten(complete, initialMelds = 0))
        assertEquals(0, search.standardShanten(tenpai, initialMelds = 0))
        assertEquals(0, search.standardShanten(noPair, initialMelds = 0))
        assertEquals(-1, search.standardShanten(counts(31 to 2), initialMelds = 4))
        assertEquals(counts(0 to 1, 1 to 1, 9 to 3, 18 to 3, 27 to 3, 31 to 2).toList(), tenpai.toList())
    }

    /** 計數陣列的牌種排列：萬子、筒子、條子的 1～9，再來是東南西北白發中；不在 34 種之內的牌沒有索引。 */
    @Test
    fun `tile index follows the count layout`() {
        assertEquals(0, StandardMeldSearch.indexOf(Tile.Numeric(Tile.Suit.Character, 1)))
        assertEquals(17, StandardMeldSearch.indexOf(Tile.Numeric(Tile.Suit.Dot, 9)))
        assertEquals(18, StandardMeldSearch.indexOf(Tile.Numeric(Tile.Suit.Bamboo, 1)))
        assertEquals(27, StandardMeldSearch.indexOf(Tile.Honor.East))
        assertEquals(33, StandardMeldSearch.indexOf(Tile.Honor.Red))
        (0 until 34).forEach { index -> assertEquals(index, StandardMeldSearch.indexOf(StandardMeldSearch.tileAt(index))) }
        assertNull(StandardMeldSearch.indexOf(Tile.Extension(TileTypeId(namespace = "example", path = "flower_plum"))))
    }

    /** 目標面子數必須能放進位元集合。 */
    @Test
    fun `target melds must be supported`() {
        assertFailsWith<IllegalArgumentException> { StandardMeldSearch(targetMelds = 0) }
        assertFailsWith<IllegalArgumentException> { StandardMeldSearch(targetMelds = 8) }
    }

    /**
     * 建立指定索引與張數的 34 種牌計數陣列。
     *
     * @param entries 牌索引與該牌張數的配對。
     * @return 對應的 34 格計數陣列。
     */
    private fun counts(vararg entries: Pair<Int, Int>): IntArray = IntArray(34).also { counts ->
        entries.forEach { (index, count) -> counts[index] = count }
    }
}
