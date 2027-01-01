package com.doublemoon1119.mahjongcraft.rules.taiwan.logic.flower

import com.doublemoon1119.mahjongcraft.logic.base.FlowerTiles
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tai.TaiwanTaiResult
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tai.TaiwanTaiType
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tai.flower.calculateTaiwanFlowerTai
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證台灣麻將胡牌時花牌的台。 */
class TaiwanFlowerTaiTest {
    /** 四個門風與八張花牌的每一種組合，正花每張一台、湊齊的花槓每組一台。 */
    @Test
    fun `every set of flowers scores its seat flowers and complete sets`() {
        val flowersByName = FLOWER_NAMES.associateWith { name -> FlowerTiles.ALL.single { it.toString() == "mahjongcraft:flower/$name" } }
        SEAT_FLOWER_NAMES.forEach { (wind, seatFlowers) ->
            repeat(1 shl FLOWER_NAMES.size) { mask ->
                val held = FLOWER_NAMES.filterIndexed { index, _ -> mask and (1 shl index) != 0 }
                val seatTai = held.count { it in seatFlowers }
                val setTai = FLOWER_NAMES.chunked(4).count { held.containsAll(it) }
                val expected = listOfNotNull(
                    seatTai.takeIf { it > 0 }?.let { TaiwanTaiResult(TaiwanTaiType.SeatFlower, it) },
                    setTai.takeIf { it > 0 }?.let { TaiwanTaiResult(TaiwanTaiType.FlowerSet, it) },
                )

                assertEquals(expected, calculateTaiwanFlowerTai(held.map { Tile.Extension(flowersByName.getValue(it)) }, wind), "$wind $held")
            }
        }
    }

    /** 花牌的名稱與各門風的正花。 */
    private companion object {
        /** 四季與四君子，各四張。 */
        val FLOWER_NAMES = listOf("spring", "summer", "autumn", "winter", "plum", "orchid", "chrysanthemum", "bamboo")

        /** 各門風的正花。 */
        val SEAT_FLOWER_NAMES = mapOf(
            Wind.EAST to setOf("spring", "plum"),
            Wind.SOUTH to setOf("summer", "orchid"),
            Wind.WEST to setOf("autumn", "chrysanthemum"),
            Wind.NORTH to setOf("winter", "bamboo"),
        )
    }
}
