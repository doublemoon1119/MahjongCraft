package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.base.Wind
import kotlin.test.Test
import kotlin.test.assertEquals
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType as Fan

/** 每個番種成立與差一點成立的牌例。 */
class HongKongFanTypeTest {
    private val calculator = HongKongHandValueCalculator()

    /** 番種共 31 個。以花牌食糊的兩種另外檢查，其餘每種都有一副番種完全符合預期的牌。 */
    @Test
    fun `every fan type is scored by a hand with exactly the expected fans`() {
        assertEquals(31, Fan.entries.size)
        val covered = scoringHands.map { it.type }.toSet() + Fan.SmallFlowerWin + Fan.BigFlowerWin
        assertEquals(Fan.entries.toSet(), covered, "Every fan type needs a scoring hand")
        val mismatches = scoringHands.mapNotNull { (type, context, expected) ->
            val actual = calculator.calculate(context).fanTypes()
            if (actual == expected.sorted()) null else "Hand for $type: expected ${expected.sorted()} but was $actual"
        }
        assertEquals(emptyList(), mismatches)
    }

    /** 牌型完整、但差一點就成立的牌不計該番種。 */
    @Test
    fun `near misses complete a hand without the fan type`() {
        val mistakes = nearMisses.mapNotNull { (type, context) ->
            val result = calculator.calculate(context)
            when {
                result.shape == null -> "Near miss for $type is not complete"
                type in result.fanTypes() -> "Near miss for $type scored ${result.fanTypes()}"
                else -> null
            }
        }
        assertEquals(emptyList(), mistakes)
        val expectedTypes = Fan.entries - Fan.SmallFlowerWin - Fan.BigFlowerWin
        assertEquals(expectedTypes.toSet(), nearMisses.map { it.first }.toSet(), "Every fan type needs a near miss")
    }

    /** 手牌與副露的排列順序不影響成立的番種。 */
    @Test
    fun `tile and meld order does not change the scored fans`() {
        scoringHands.forEach { (type, context, _) ->
            val reversed = context.copy(hand = context.hand.copy(tiles = context.hand.tiles.reversed(), melds = context.hand.melds.reversed()))
            assertEquals(calculator.calculate(context).fanTypes(), calculator.calculate(reversed).fanTypes(), "Hand for $type")
        }
    }

    /**
     * 一副成立指定番種的牌。
     *
     * @property type 要檢查的番種。
     * @property context 計番輸入。
     * @property expected 整副牌應成立的番種，重複成立時重複列出。
     */
    private data class ScoringHand(
        val type: Fan,
        val context: HongKongHandValueContext,
        val expected: List<Fan>,
    )

    /** 每個番種成立的牌例。 */
    private val scoringHands: List<ScoringHand> = listOf(
        ScoringHand(
            type = Fan.BigFourWinds,
            context = handOf(standing = "NNN 5m", winning = "5m", melds = listOf("pon EEE", "pon SSS", "pon WWW")),
            expected = listOf(Fan.BigFourWinds, Fan.HalfFlush, Fan.AllTriplets, Fan.PrevailingWind, Fan.SeatWind),
        ),
        ScoringHand(
            type = Fan.SmallFourWinds,
            context = handOf(standing = "NN 23m", winning = "1m", melds = listOf("pon EEE", "pon SSS", "pon WWW")),
            expected = listOf(Fan.SmallFourWinds, Fan.HalfFlush, Fan.PrevailingWind, Fan.SeatWind),
        ),
        ScoringHand(
            type = Fan.AllHonors,
            context = handOf(standing = "CCC F", winning = "F", melds = listOf("pon EEE", "pon WWW", "pon NNN")),
            expected = listOf(Fan.AllHonors, Fan.AllTriplets, Fan.MixedTerminals, Fan.DragonTriplet, Fan.PrevailingWind),
        ),
        ScoringHand(
            type = Fan.AllTerminals,
            context = handOf(standing = "999s 9m", winning = "9m", melds = listOf("pon 111p", "pon 999p", "pon 111m")),
            expected = listOf(Fan.AllTerminals, Fan.AllTriplets, Fan.MixedTerminals),
        ),
        ScoringHand(
            type = Fan.FourConcealedTriplets,
            context = handOf(standing = "222m 444p 666s 888s 5p", winning = "5p"),
            expected = listOf(Fan.FourConcealedTriplets, Fan.AllTriplets),
        ),
        ScoringHand(
            type = Fan.FourKongs,
            context = handOf(standing = "5p", winning = "5p", melds = listOf("kan 2222m", "addedkan 4444p", "ankan 6666s", "ankan 8888s")),
            expected = listOf(Fan.FourKongs, Fan.AllTriplets),
        ),
        ScoringHand(
            type = Fan.HeavenlyHand,
            context = handOf(
                standing = "123m 456p 789s 22p 34s",
                winning = "5s",
                isTsumo = true,
                seatWind = Wind.EAST,
                flowers = listOf(2),
                situation = HongKongWinSituation(isOpeningWin = true),
            ),
            expected = listOf(Fan.HeavenlyHand, Fan.AllSequences, Fan.SelfDraw),
        ),
        ScoringHand(
            type = Fan.EarthlyHand,
            context = handOf(standing = "123m 456p 789s 22p 34s", winning = "5s", situation = HongKongWinSituation(isOpeningWin = true)),
            expected = listOf(Fan.EarthlyHand, Fan.AllSequences),
        ),
        ScoringHand(
            type = Fan.ThirteenOrphans,
            context = handOf(standing = "19m 19p 19s ESWN CFB", winning = "E"),
            expected = listOf(Fan.ThirteenOrphans),
        ),
        ScoringHand(
            type = Fan.ConsecutiveKongWin,
            context = handOf(
                standing = "456s 34m 88p",
                winning = "5m",
                melds = listOf("ankan 2222p", "ankan 7777s"),
                isTsumo = true,
                situation = HongKongWinSituation(consecutiveKongs = 2),
            ),
            expected = listOf(Fan.ConsecutiveKongWin, Fan.SelfDraw, Fan.KongReplacement),
        ),
        ScoringHand(
            type = Fan.NineGates,
            context = handOf(standing = "1112345678999m", winning = "9m"),
            expected = listOf(Fan.NineGates, Fan.FullFlush),
        ),
        ScoringHand(
            type = Fan.FullFlush,
            context = handOf(standing = "123m 456m 22m 78m", winning = "9m", melds = listOf("pon 555m")),
            expected = listOf(Fan.FullFlush),
        ),
        ScoringHand(
            type = Fan.BigThreeDragons,
            context = handOf(standing = "BBB 23m 5p5p", winning = "4m", melds = listOf("pon CCC", "pon FFF")),
            expected = listOf(Fan.BigThreeDragons, Fan.DragonTriplet, Fan.DragonTriplet, Fan.DragonTriplet),
        ),
        ScoringHand(
            type = Fan.HalfFlush,
            context = handOf(standing = "123m 456m 78m WW", winning = "9m", melds = listOf("pon 555m")),
            expected = listOf(Fan.HalfFlush),
        ),
        ScoringHand(
            type = Fan.AllTriplets,
            context = handOf(standing = "444p 666s 88s 5p5p", winning = "8s", melds = listOf("pon 222m")),
            expected = listOf(Fan.AllTriplets),
        ),
        ScoringHand(
            type = Fan.SmallThreeDragons,
            context = handOf(standing = "FFF BB CCC 123m 56p", winning = "4p"),
            expected = listOf(Fan.SmallThreeDragons, Fan.DragonTriplet, Fan.DragonTriplet),
        ),
        ScoringHand(
            type = Fan.AllSequences,
            context = handOf(standing = "123m 456p 789s CC 34s", winning = "5s"),
            expected = listOf(Fan.AllSequences),
        ),
        ScoringHand(
            type = Fan.MixedTerminals,
            context = handOf(standing = "999m 11p EEE CC", winning = "1p", melds = listOf("pon 999s")),
            expected = listOf(Fan.AllTriplets, Fan.MixedTerminals, Fan.PrevailingWind),
        ),
        ScoringHand(
            type = Fan.DragonTriplet,
            context = handOf(standing = "123m 456p 34s 88p", winning = "5s", melds = listOf("pon CCC")),
            expected = listOf(Fan.DragonTriplet),
        ),
        ScoringHand(
            type = Fan.PrevailingWind,
            context = handOf(standing = "123m 456p 34s 88p", winning = "5s", melds = listOf("pon EEE")),
            expected = listOf(Fan.PrevailingWind),
        ),
        ScoringHand(
            type = Fan.SeatWind,
            context = handOf(standing = "123m 456p 34s 88p", winning = "5s", melds = listOf("kan SSSS")),
            expected = listOf(Fan.SeatWind),
        ),
        ScoringHand(
            type = Fan.ConcealedHand,
            context = handOf(standing = "123m 456p 34s 88p 777s", winning = "5s", useFlowerTiles = false),
            expected = listOf(Fan.ConcealedHand),
        ),
        ScoringHand(
            type = Fan.SelfDraw,
            context = handOf(standing = "123m 456p 34s 88p 777s", winning = "5s", isTsumo = true),
            expected = listOf(Fan.SelfDraw),
        ),
        ScoringHand(
            type = Fan.KongReplacement,
            context = handOf(
                standing = "123m 456p 34s 88p",
                winning = "5s",
                melds = listOf("addedkan 7777s"),
                isTsumo = true,
                situation = HongKongWinSituation(consecutiveKongs = 1),
            ),
            expected = listOf(Fan.SelfDraw, Fan.KongReplacement),
        ),
        ScoringHand(
            type = Fan.RobbingKong,
            context = handOf(standing = "123m 456p 34s 88p 777p", winning = "5s", situation = HongKongWinSituation(isRobbingKong = true)),
            expected = listOf(Fan.RobbingKong),
        ),
        ScoringHand(
            type = Fan.LastWallTile,
            context = handOf(
                standing = "123m 456p 34s 88p 777s",
                winning = "5s",
                isTsumo = true,
                situation = HongKongWinSituation(isLastWallTile = true),
            ),
            expected = listOf(Fan.SelfDraw, Fan.LastWallTile),
        ),
        ScoringHand(
            type = Fan.FlowerSet,
            context = handOf(standing = "123m 456p 34s 88p 777s", winning = "5s", flowers = listOf(5, 6, 7, 8)),
            expected = listOf(Fan.FlowerSet, Fan.SeatFlower),
        ),
        ScoringHand(
            type = Fan.SeatFlower,
            context = handOf(standing = "123m 456p 34s 88p 777s", winning = "5s", flowers = listOf(2, 6)),
            expected = listOf(Fan.SeatFlower, Fan.SeatFlower),
        ),
        ScoringHand(
            type = Fan.NoFlowers,
            context = handOf(standing = "123m 456p 34s 88p 777s", winning = "5s", flowers = emptyList()),
            expected = listOf(Fan.NoFlowers),
        ),
    )

    /** 牌型完整、但差一點就成立的牌例。 */
    private val nearMisses: List<Pair<Fan, HongKongHandValueContext>> = listOf(
        // 第四種風牌只有一對。
        Fan.BigFourWinds to handOf(standing = "NN 55m", winning = "5m", melds = listOf("pon EEE", "pon SSS", "pon WWW")),
        // 眼不是第四種風牌。
        Fan.SmallFourWinds to handOf(standing = "CC 23m", winning = "1m", melds = listOf("pon EEE", "pon SSS", "pon WWW")),
        // 眼是數牌。
        Fan.AllHonors to handOf(standing = "CCC 1m", winning = "1m", melds = listOf("pon EEE", "pon WWW", "pon NNN")),
        // 眼是字牌。
        Fan.AllTerminals to handOf(standing = "999s E", winning = "E", melds = listOf("pon 111p", "pon 999p", "pon 111m")),
        // 食別人的牌完成刻子。
        Fan.FourConcealedTriplets to handOf(standing = "222m 444p 666s 88s 55p", winning = "8s"),
        // 有一副暗槓。
        Fan.FourConcealedTriplets to handOf(standing = "444p 666s 888s 5p", winning = "5p", melds = listOf("ankan 2222m")),
        // 其中一副只有三張。
        Fan.FourKongs to handOf(standing = "5p", winning = "5p", melds = listOf("pon 222m", "kan 4444p", "ankan 6666s", "ankan 8888s")),
        // 不是起手的牌。
        Fan.HeavenlyHand to handOf(standing = "123m 456p 789s 22p 34s", winning = "5s", isTsumo = true, seatWind = Wind.EAST),
        Fan.EarthlyHand to handOf(standing = "123m 456p 789s 22p 34s", winning = "5s"),
        // 只有字牌，但不是十三種么九牌。
        Fan.ThirteenOrphans to handOf(standing = "CCC F", winning = "F", melds = listOf("pon EEE", "pon WWW", "pon NNN")),
        // 只開一次槓。
        Fan.ConsecutiveKongWin to handOf(
            standing = "456s 34m 88p",
            winning = "5m",
            melds = listOf("ankan 2222p", "ankan 7777s"),
            isTsumo = true,
            situation = HongKongWinSituation(consecutiveKongs = 1),
        ),
        // 食別人的牌前不是九面聽。
        Fan.NineGates to handOf(standing = "1112345678899m", winning = "9m"),
        // 有一副字牌。
        Fan.FullFlush to handOf(standing = "123m 456m 22m 78m", winning = "9m", melds = listOf("pon WWW")),
        // 第三種三元牌作眼。
        Fan.BigThreeDragons to handOf(standing = "BB 23m 555p", winning = "4m", melds = listOf("pon CCC", "pon FFF")),
        // 沒有字牌。
        Fan.HalfFlush to handOf(standing = "123m 456m 22m 78m", winning = "9m", melds = listOf("pon 555m")),
        // 有一副順子。
        Fan.AllTriplets to handOf(standing = "444p 666s 34s 55p", winning = "5s", melds = listOf("pon 222m")),
        // 眼不是第三種三元牌。
        Fan.SmallThreeDragons to handOf(standing = "FFF 99m CCC 123m 56p", winning = "4p"),
        // 有一副刻子。
        Fan.AllSequences to handOf(standing = "123m 456p 777s CC 34s", winning = "5s"),
        // 眼是中張。
        Fan.MixedTerminals to handOf(standing = "999m 11p EEE 55s", winning = "1p", melds = listOf("pon 999s")),
        // 三元牌只作眼。
        Fan.DragonTriplet to handOf(standing = "123m 456p 34s CC", winning = "5s", melds = listOf("pon 777s")),
        // 東圈南家的西風刻子。
        Fan.PrevailingWind to handOf(standing = "123m 456p 34s 88p", winning = "5s", melds = listOf("pon WWW")),
        Fan.SeatWind to handOf(standing = "123m 456p 34s 88p", winning = "5s", melds = listOf("pon WWW")),
        // 暗槓也算破壞門前清。
        Fan.ConcealedHand to handOf(standing = "123m 456p 34s 88p", winning = "5s", melds = listOf("ankan 7777s"), useFlowerTiles = false),
        // 使用花牌時不計門前清。
        Fan.ConcealedHand to handOf(standing = "123m 456p 34s 88p 777s", winning = "5s"),
        Fan.SelfDraw to handOf(standing = "123m 456p 34s 88p 777s", winning = "5s"),
        // 開槓後補到花再補的牌。
        Fan.KongReplacement to handOf(standing = "123m 456p 34s 88p", winning = "5s", melds = listOf("addedkan 7777s"), isTsumo = true),
        Fan.RobbingKong to handOf(standing = "123m 456p 34s 88p 777p", winning = "5s"),
        Fan.LastWallTile to handOf(standing = "123m 456p 34s 88p 777s", winning = "5s", isTsumo = true),
        // 四張花牌不是同一組。
        Fan.FlowerSet to handOf(standing = "123m 456p 34s 88p 777s", winning = "5s", flowers = listOf(1, 2, 3, 8)),
        // 南家的東、西、北花。
        Fan.SeatFlower to handOf(standing = "123m 456p 34s 88p 777s", winning = "5s", flowers = listOf(1, 3, 4, 5, 7, 8)),
        // 不使用花牌。
        Fan.NoFlowers to handOf(standing = "123m 456p 34s 88p 777s", winning = "5s", useFlowerTiles = false),
    )
}
