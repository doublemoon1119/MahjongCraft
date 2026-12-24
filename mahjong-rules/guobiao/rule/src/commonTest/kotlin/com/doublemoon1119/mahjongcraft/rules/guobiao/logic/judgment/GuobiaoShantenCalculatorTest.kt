package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.judgment

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.flower
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.hand
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.tilesOf
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** 國標麻將各種牌型的向聽數與聽牌。 */
class GuobiaoShantenCalculatorTest {
    private val calculator = GuobiaoShantenCalculator()

    /** 四副牌加雀頭、七對、十三么、不靠與組合龍都能聽牌。 */
    @Test
    fun `every winning shape can be waited on`() {
        assertEquals(tilesOf("69p"), waits("123456789m11p78p"))
        assertEquals(tilesOf("E"), waits("1155m2288p3399sE"))
        assertEquals(tilesOf("19m19p19sESWNCFB"), waits("19m19p19sESWNCFB"))
        assertEquals(tilesOf("B"), waits("147m258p36sESWNC").filter { it == Tile.Honor.White })
        assertEquals(tilesOf("9s"), waits("147m258p36s123mEE"))
    }

    /** 有一副副露時仍能做組合龍，兩副以上就不行。 */
    @Test
    fun `a knitted straight allows one meld`() {
        assertEquals(tilesOf("9s"), waits("147m258p36sEE", "chi 123m"))
        assertIs<ShantenResult.NotTenpai>(calculator.calculate(hand("147m258p3s", listOf("chi 123m", "pon EEE"))))
    }

    /** 向聽數取最近的牌型。完整的牌型沒有向聽數。 */
    @Test
    fun `the nearest shape decides the distance`() {
        assertEquals(ShantenResult.NotTenpai(1), calculator.calculate(hand("147m258p3sEE123m9m")))
        assertEquals(ShantenResult.NotTenpai(1), calculator.calculate(hand("1155m2288p339sEF")))
        assertEquals(ShantenResult.Complete, calculator.calculate(hand("123456789m11p789p")))
    }

    /** 自己拿滿四張的牌不能再等。花牌不影響計算。 */
    @Test
    fun `a tile held four times is not a wait`() {
        assertEquals(ShantenResult.NotTenpai(1), calculator.calculate(hand("1111m", listOf("chi 234p", "chi 234s", "chi 678s"))))
        val withFlower = hand("123456789m11p78p").let { it.copy(tiles = it.tiles + flower(GuobiaoTileTypes.SPRING)) }
        assertEquals(tilesOf("69p"), assertIs<ShantenResult.Tenpai>(calculator.calculate(withFlower)).winningTiles)
    }

    /** 取得手牌聽的牌。 */
    private fun waits(standing: String, vararg melds: String): List<Tile> = assertIs<ShantenResult.Tenpai>(calculator.calculate(hand(standing, melds.toList()))).winningTiles
}
