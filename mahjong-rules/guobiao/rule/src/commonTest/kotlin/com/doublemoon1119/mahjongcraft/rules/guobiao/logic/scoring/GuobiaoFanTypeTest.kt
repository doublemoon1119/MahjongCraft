package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType as Fan

/** 每個番種成立與差一點成立的牌例。 */
class GuobiaoFanTypeTest {
    /** 以標準起和番數計番。 */
    private val calculator = GuobiaoHandValueCalculator()

    /** 每個番種都有一副成立的牌，且整副牌的番種與預期完全相同。 */
    @Test
    fun `every fan type is scored by a hand with exactly the expected fans`() {
        assertEquals(Fan.entries.toSet(), scoringHands.map { it.type }.toSet(), "Every fan type needs a scoring hand")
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
    }

    /** 手牌與副露的排列順序不影響計番。 */
    @Test
    fun `tile and meld order does not change the scored fans`() {
        scoringHands.forEach { (type, context, _) ->
            val reversed = context.copy(hand = context.hand.copy(tiles = context.hand.tiles.reversed(), melds = context.hand.melds.reversed()))
            assertEquals(calculator.calculate(context), calculator.calculate(reversed), "Hand for $type")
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
        val context: GuobiaoHandValueContext,
        val expected: List<Fan>,
    )

    /** 依番種宣告順序排列的成立牌例。 */
    private val scoringHands: List<ScoringHand> = listOf(
        ScoringHand(Fan.BigFourWinds, handOf("NN55m", "N", listOf("pon EEE", "pon SSS", "pon WWW")), listOf(Fan.BigFourWinds, Fan.HalfFlush)),
        ScoringHand(Fan.BigThreeDragons, handOf("BB123m99p", "B", listOf("pon CCC", "pon FFF")), listOf(Fan.BigThreeDragons, Fan.OutsideHand, Fan.OneVoidedSuit)),
        ScoringHand(Fan.AllGreen, handOf("FFF8833s", "8s", listOf("chi 234s", "pon 666s")), listOf(Fan.AllGreen, Fan.DragonPung)),
        ScoringHand(Fan.NineGates, handOf("1112345678999m", "5m"), listOf(Fan.NineGates, Fan.TwoConcealedPungs, Fan.PungOfTerminalsOrHonors)),
        ScoringHand(Fan.FourKongs, handOf("3m", "3m", listOf("kan 2222m", "kan 5555p", "ankan 7777s", "kan NNNN")), listOf(Fan.FourKongs, Fan.PungOfTerminalsOrHonors)),
        ScoringHand(Fan.SevenShiftedPairs, handOf("2233445566778m", "8m"), listOf(Fan.SevenShiftedPairs, Fan.AllSimples)),
        ScoringHand(Fan.ThirteenOrphans, handOf("19m19p19sESWNCFB", "1m"), listOf(Fan.ThirteenOrphans)),
        ScoringHand(Fan.AllTerminals, handOf("99p99s", "9p", listOf("pon 111m", "pon 999m", "pon 111p")), listOf(Fan.AllTerminals)),
        ScoringHand(Fan.LittleFourWinds, handOf("WWWNN23m", "1m", listOf("pon EEE", "pon SSS")), listOf(Fan.LittleFourWinds, Fan.HalfFlush, Fan.OutsideHand, Fan.PrevalentWind, Fan.SeatWind)),
        ScoringHand(Fan.LittleThreeDragons, handOf("FFFBB56m", "7m", listOf("pon CCC", "chi 456p")), listOf(Fan.LittleThreeDragons, Fan.OneVoidedSuit)),
        ScoringHand(Fan.AllHonors, handOf("FFNN", "F", listOf("pon EEE", "pon SSS", "pon CCC")), listOf(Fan.AllHonors, Fan.TwoDragonPungs, Fan.PrevalentWind, Fan.SeatWind)),
        ScoringHand(Fan.FourConcealedPungs, handOf("222555m888p3377s", "3s", isTsumo = true), listOf(Fan.FourConcealedPungs, Fan.AllSimples, Fan.SelfDrawn)),
        ScoringHand(Fan.PureTerminalChows, handOf("1122335778899m", "5m"), listOf(Fan.PureTerminalChows, Fan.ConcealedHand, Fan.SingleWait)),
        ScoringHand(Fan.QuadrupleChow, handOf("22334m99p", "4m", listOf("chi 234m", "chi 234m")), listOf(Fan.QuadrupleChow, Fan.AllChows, Fan.OneVoidedSuit)),
        ScoringHand(Fan.FourPureShiftedPungs, handOf("55m99p", "5m", listOf("pon 222m", "pon 333m", "pon 444m")), listOf(Fan.FourPureShiftedPungs, Fan.OneVoidedSuit, Fan.NoHonors)),
        ScoringHand(Fan.FourPureShiftedChows, handOf("45mEE", "6m", listOf("chi 123m", "chi 234m", "chi 345m")), listOf(Fan.FourPureShiftedChows, Fan.HalfFlush)),
        ScoringHand(Fan.ThreeKongs, handOf("34m99p", "5m", listOf("kan 2222m", "kan 5555p", "kan 8888s")), listOf(Fan.ThreeKongs, Fan.NoHonors)),
        ScoringHand(Fan.AllTerminalsAndHonors, handOf("11p99s", "1p", listOf("pon 111m", "pon 999m", "pon NNN")), listOf(Fan.AllTerminalsAndHonors, Fan.DoublePung)),
        ScoringHand(Fan.SevenPairs, handOf("1133m2244p5577sN", "N"), listOf(Fan.SevenPairs)),
        ScoringHand(Fan.GreaterHonorsAndKnittedTiles, handOf("147m25p3sESWNCFB", "6s"), listOf(Fan.GreaterHonorsAndKnittedTiles)),
        ScoringHand(Fan.AllEvenPungs, handOf("88m22s", "8m", listOf("pon 222m", "pon 444p", "pon 666s")), listOf(Fan.AllEvenPungs)),
        ScoringHand(Fan.FullFlush, handOf("99956m11m", "4m", listOf("chi 234m", "pon 777m")), listOf(Fan.FullFlush, Fan.PungOfTerminalsOrHonors)),
        ScoringHand(Fan.PureTripleChow, handOf("23p99mNNN", "4p", listOf("chi 234p", "chi 234p")), listOf(Fan.PureTripleChow, Fan.PungOfTerminalsOrHonors, Fan.OneVoidedSuit)),
        ScoringHand(Fan.PureShiftedPungs, handOf("66sEE123m", "6s", listOf("pon 444s", "pon 555s")), listOf(Fan.PureShiftedPungs, Fan.OneVoidedSuit)),
        ScoringHand(Fan.UpperTiles, handOf("9988s", "9s", listOf("chi 789m", "chi 789p", "pon 777s")), listOf(Fan.UpperTiles, Fan.MixedDoubleChow, Fan.PungOfTerminalsOrHonors)),
        ScoringHand(Fan.MiddleTiles, handOf("55p55s", "5p", listOf("chi 456m", "pon 444p", "pon 666s")), listOf(Fan.MiddleTiles)),
        ScoringHand(Fan.LowerTiles, handOf("3311s", "3s", listOf("chi 123m", "chi 123p", "pon 222s")), listOf(Fan.LowerTiles, Fan.MixedDoubleChow)),
        ScoringHand(Fan.PureStraight, handOf("78mNNN55p", "9m", listOf("chi 123m", "chi 456m")), listOf(Fan.PureStraight, Fan.PungOfTerminalsOrHonors, Fan.OneVoidedSuit)),
        ScoringHand(Fan.ThreeSuitedTerminalChows, handOf("78p55s", "9p", listOf("chi 123m", "chi 789m", "chi 123p")), listOf(Fan.ThreeSuitedTerminalChows)),
        ScoringHand(Fan.PureShiftedChows, handOf("56m888s22p", "7m", listOf("chi 123m", "chi 345m")), listOf(Fan.PureShiftedChows, Fan.NoHonors)),
        ScoringHand(Fan.AllFives, handOf("34m55p", "5m", listOf("chi 456m", "chi 567p", "pon 555s")), listOf(Fan.AllFives)),
        ScoringHand(Fan.TriplePung, handOf("22s456mNN", "2s", listOf("pon 222m", "pon 222p")), listOf(Fan.TriplePung)),
        ScoringHand(Fan.ThreeConcealedPungs, handOf("777p44433s66m", "3s", listOf("chi 234m"), isTsumo = true), listOf(Fan.ThreeConcealedPungs, Fan.AllSimples, Fan.SelfDrawn)),
        ScoringHand(Fan.LesserHonorsAndKnittedTiles, handOf("147m258p36sESWNC", "F"), listOf(Fan.LesserHonorsAndKnittedTiles)),
        ScoringHand(Fan.KnittedStraight, handOf("147m25811p36sNNN", "9s"), listOf(Fan.KnittedStraight, Fan.ConcealedHand, Fan.PungOfTerminalsOrHonors)),
        ScoringHand(Fan.UpperFour, handOf("99s88p", "9s", listOf("chi 678m", "chi 789p", "pon 666s")), listOf(Fan.UpperFour, Fan.PungOfTerminalsOrHonors)),
        ScoringHand(Fan.LowerFour, handOf("11s33p", "1s", listOf("chi 123m", "chi 234p", "pon 444s")), listOf(Fan.LowerFour, Fan.PungOfTerminalsOrHonors)),
        ScoringHand(Fan.BigThreeWinds, handOf("45m99p", "6m", listOf("pon EEE", "pon SSS", "pon NNN")), listOf(Fan.BigThreeWinds, Fan.PrevalentWind, Fan.SeatWind, Fan.OneVoidedSuit)),
        ScoringHand(Fan.MixedStraight, handOf("78sNNN55m", "9s", listOf("chi 123m", "chi 456p")), listOf(Fan.MixedStraight, Fan.PungOfTerminalsOrHonors)),
        ScoringHand(Fan.ReversibleTiles, handOf("55p44s", "5p", listOf("chi 123p", "pon 222s", "pon 888s")), listOf(Fan.ReversibleTiles, Fan.NoHonors)),
        ScoringHand(Fan.MixedTripleChow, handOf("23s99mNNN", "4s", listOf("chi 234m", "chi 234p")), listOf(Fan.MixedTripleChow, Fan.PungOfTerminalsOrHonors)),
        ScoringHand(Fan.MixedShiftedPungs, handOf("44s789mEE", "4s", listOf("pon 222m", "pon 333p")), listOf(Fan.MixedShiftedPungs)),
        ScoringHand(Fan.ChickenHand, handOf("45sNN", "3s", listOf("chi 234m", "chi 678p", "pon 888s")), listOf(Fan.ChickenHand)),
        ScoringHand(Fan.LastTileDraw, handOf("45sNN", "3s", listOf("chi 234m", "chi 678p", "pon 888s"), isTsumo = true, situation = GuobiaoWinSituation(isLastWallTile = true)), listOf(Fan.LastTileDraw)),
        ScoringHand(Fan.LastTileClaim, handOf("45sNN", "3s", listOf("chi 234m", "chi 678p", "pon 888s"), situation = GuobiaoWinSituation(isLastWallTile = true)), listOf(Fan.LastTileClaim)),
        ScoringHand(Fan.OutWithReplacementTile, handOf("45sNN", "3s", listOf("chi 234m", "chi 678p", "kan 8888s"), isTsumo = true, situation = GuobiaoWinSituation(isReplacementWin = true)), listOf(Fan.OutWithReplacementTile, Fan.MeldedKong)),
        ScoringHand(Fan.RobbingTheKong, handOf("45sNN", "3s", listOf("chi 234m", "chi 678p", "pon 888s"), situation = GuobiaoWinSituation(isRobbingKong = true)), listOf(Fan.RobbingTheKong)),
        ScoringHand(Fan.AllPungs, handOf("77mNN", "7m", listOf("pon 222m", "pon 555p", "pon 888s")), listOf(Fan.AllPungs)),
        ScoringHand(Fan.HalfFlush, handOf("NNN56mBB", "4m", listOf("chi 234m", "pon 777m")), listOf(Fan.HalfFlush, Fan.PungOfTerminalsOrHonors)),
        ScoringHand(Fan.MixedShiftedChows, handOf("45s888mNN", "6s", listOf("chi 234m", "chi 345p")), listOf(Fan.MixedShiftedChows)),
        ScoringHand(Fan.AllTypes, handOf("45sNNNCC", "3s", listOf("chi 234m", "chi 678p")), listOf(Fan.AllTypes, Fan.PungOfTerminalsOrHonors)),
        ScoringHand(Fan.MeldedHand, handOf("N", "N", listOf("chi 234m", "chi 678p", "pon 888s", "chi 345s")), listOf(Fan.MeldedHand)),
        ScoringHand(Fan.TwoConcealedKongs, handOf("45s678mNN", "3s", listOf("ankan 2222m", "ankan 7777p")), listOf(Fan.TwoConcealedKongs, Fan.ConcealedHand)),
        ScoringHand(Fan.TwoDragonPungs, handOf("45s678m99p", "3s", listOf("pon CCC", "pon FFF")), listOf(Fan.TwoDragonPungs)),
        ScoringHand(Fan.MeldedAndConcealedKongs, handOf("45s678mNN", "3s", listOf("kan 2222m", "ankan 7777p")), listOf(Fan.MeldedAndConcealedKongs)),
        ScoringHand(Fan.OutsideHand, handOf("11s99m", "1s", listOf("chi 123m", "chi 789p", "pon NNN")), listOf(Fan.OutsideHand, Fan.PungOfTerminalsOrHonors, Fan.PungOfTerminalsOrHonors)),
        ScoringHand(Fan.FullyConcealedHand, handOf("234m678p88845sNN", "3s", isTsumo = true), listOf(Fan.FullyConcealedHand)),
        ScoringHand(Fan.TwoMeldedKongs, handOf("45s678mNN", "3s", listOf("kan 2222m", "addedkan 7777p")), listOf(Fan.TwoMeldedKongs)),
        ScoringHand(Fan.LastTile, handOf("45sNN", "3s", listOf("chi 234m", "chi 678p", "pon 888s"), situation = GuobiaoWinSituation(isLastOfItsKind = true)), listOf(Fan.LastTile)),
        ScoringHand(Fan.DragonPung, handOf("45sCCC99m", "3s", listOf("chi 234m", "chi 678p")), listOf(Fan.DragonPung)),
        ScoringHand(Fan.PrevalentWind, handOf("45sEEE99m", "3s", listOf("chi 234m", "chi 678p")), listOf(Fan.PrevalentWind)),
        ScoringHand(Fan.SeatWind, handOf("45sSSS99m", "3s", listOf("chi 234m", "chi 678p")), listOf(Fan.SeatWind)),
        ScoringHand(Fan.ConcealedHand, handOf("234m678p88845sNN", "3s"), listOf(Fan.ConcealedHand)),
        ScoringHand(Fan.AllChows, handOf("45s456m99p", "3s", listOf("chi 234m", "chi 678p")), listOf(Fan.AllChows)),
        ScoringHand(Fan.TileHog, handOf("45s678pNN", "3s", listOf("chi 234m", "pon 444m")), listOf(Fan.TileHog)),
        ScoringHand(Fan.DoublePung, handOf("45s678mNN", "3s", listOf("pon 222m", "pon 222p")), listOf(Fan.DoublePung)),
        ScoringHand(Fan.TwoConcealedPungs, handOf("777p88845sNN", "3s", listOf("chi 234m")), listOf(Fan.TwoConcealedPungs)),
        ScoringHand(Fan.ConcealedKong, handOf("678m45sNN", "3s", listOf("chi 234m", "ankan 7777p")), listOf(Fan.ConcealedKong)),
        ScoringHand(Fan.AllSimples, handOf("45s55m", "3s", listOf("chi 234m", "chi 678p", "pon 888s")), listOf(Fan.AllSimples)),
        ScoringHand(Fan.PureDoubleChow, handOf("78pNN", "6p", listOf("chi 234m", "chi 234m", "pon 888s")), listOf(Fan.PureDoubleChow)),
        ScoringHand(Fan.MixedDoubleChow, handOf("78pNN", "6p", listOf("chi 234m", "chi 234p", "pon 888s")), listOf(Fan.MixedDoubleChow)),
        ScoringHand(Fan.ShortStraight, handOf("78pNN", "6p", listOf("chi 234m", "chi 567m", "pon 888s")), listOf(Fan.ShortStraight)),
        ScoringHand(Fan.TwoTerminalChows, handOf("56pNN", "4p", listOf("chi 123m", "chi 789m", "pon 888s")), listOf(Fan.TwoTerminalChows)),
        ScoringHand(Fan.PungOfTerminalsOrHonors, handOf("45sNN", "3s", listOf("chi 234m", "chi 678p", "pon 999s")), listOf(Fan.PungOfTerminalsOrHonors)),
        ScoringHand(Fan.MeldedKong, handOf("45sNN", "3s", listOf("chi 234m", "chi 678p", "kan 8888s")), listOf(Fan.MeldedKong)),
        ScoringHand(Fan.OneVoidedSuit, handOf("34pNN", "5p", listOf("chi 234m", "chi 678m", "pon 888p")), listOf(Fan.OneVoidedSuit)),
        ScoringHand(Fan.NoHonors, handOf("45s99m", "3s", listOf("chi 234m", "chi 678p", "pon 888s")), listOf(Fan.NoHonors)),
        ScoringHand(Fan.EdgeWait, handOf("12sNN", "3s", listOf("chi 234m", "chi 678p", "pon 888s")), listOf(Fan.EdgeWait)),
        ScoringHand(Fan.ClosedWait, handOf("46sNN", "5s", listOf("chi 234m", "chi 678p", "pon 888s")), listOf(Fan.ClosedWait)),
        ScoringHand(Fan.SingleWait, handOf("345sN", "N", listOf("chi 234m", "chi 678p", "pon 888s")), listOf(Fan.SingleWait)),
        ScoringHand(Fan.SelfDrawn, handOf("45sNN", "3s", listOf("chi 234m", "chi 678p", "pon 888s"), isTsumo = true), listOf(Fan.SelfDrawn)),
        ScoringHand(Fan.FlowerTile, handOf("45sNN", "3s", listOf("chi 234m", "chi 678p", "pon 888s"), flowers = listOf(Tile.Extension(GuobiaoTileTypes.PLUM))), listOf(Fan.ChickenHand, Fan.FlowerTile)),
    )

    /** 差一點就成立的牌例。 */
    private val nearMisses: List<Pair<Fan, GuobiaoHandValueContext>> = listOf(
        Fan.BigFourWinds to handOf("WWWNN23m", "1m", listOf("pon EEE", "pon SSS")),
        Fan.BigThreeDragons to handOf("FFFBB56m", "7m", listOf("pon CCC", "chi 456p")),
        Fan.AllGreen to handOf("FFF8855s", "8s", listOf("chi 234s", "pon 666s")),
        Fan.NineGates to handOf("1112345678899m", "9m"),
        Fan.FourKongs to handOf("3m", "3m", listOf("kan 2222m", "kan 5555p", "ankan 7777s", "pon NNN")),
        Fan.SevenShiftedPairs to handOf("1122334455668m", "8m"),
        Fan.AllTerminals to handOf("11p99s", "1p", listOf("pon 111m", "pon 999m", "pon NNN")),
        Fan.LittleFourWinds to handOf("WWWCC23m", "1m", listOf("pon EEE", "pon SSS")),
        Fan.LittleThreeDragons to handOf("FFFNN56m", "7m", listOf("pon CCC", "chi 456p")),
        Fan.AllHonors to handOf("FF11m", "F", listOf("pon EEE", "pon SSS", "pon CCC")),
        Fan.FourConcealedPungs to handOf("222555m888p3377s", "3s"),
        Fan.PureTerminalChows to handOf("112233778899m5p", "5p"),
        Fan.QuadrupleChow to handOf("23m99p567s", "4m", listOf("chi 234m", "chi 234m")),
        Fan.FourPureShiftedPungs to handOf("66m99p", "6m", listOf("pon 222m", "pon 333m", "pon 444m")),
        Fan.FourPureShiftedChows to handOf("56mEE", "7m", listOf("chi 123m", "chi 234m", "chi 345m")),
        Fan.ThreeKongs to handOf("34m99p", "5m", listOf("kan 2222m", "kan 5555p", "pon 888s")),
        Fan.AllTerminalsAndHonors to handOf("22p99s", "2p", listOf("pon 111m", "pon 999m", "pon NNN")),
        Fan.GreaterHonorsAndKnittedTiles to handOf("147m258p36sESWNC", "F"),
        Fan.AllEvenPungs to handOf("88m33s", "8m", listOf("pon 222m", "pon 444p", "pon 666s")),
        Fan.FullFlush to handOf("NNN56mBB", "4m", listOf("chi 234m", "pon 777m")),
        Fan.PureTripleChow to handOf("34p99mNNN", "5p", listOf("chi 234p", "chi 234p")),
        Fan.PureShiftedPungs to handOf("77sEE123m", "7s", listOf("pon 444s", "pon 555s")),
        Fan.UpperTiles to handOf("9988s", "9s", listOf("chi 678m", "chi 789p", "pon 777s")),
        Fan.MiddleTiles to handOf("55p77s", "5p", listOf("chi 456m", "pon 444p", "pon 666s")),
        Fan.LowerTiles to handOf("3344s", "3s", listOf("chi 123m", "chi 123p", "pon 222s")),
        Fan.PureStraight to handOf("78pNNN55p", "9p", listOf("chi 123m", "chi 456m")),
        Fan.ThreeSuitedTerminalChows to handOf("78p55m", "9p", listOf("chi 123m", "chi 789m", "chi 123p")),
        Fan.PureShiftedChows to handOf("67m888s22p", "8m", listOf("chi 123m", "chi 345m")),
        Fan.AllFives to handOf("34m66p", "5m", listOf("chi 456m", "chi 567p", "pon 555s")),
        Fan.TriplePung to handOf("33s456mNN", "3s", listOf("pon 222m", "pon 222p")),
        Fan.ThreeConcealedPungs to handOf("777p44433s66m", "3s", listOf("chi 234m")),
        Fan.LesserHonorsAndKnittedTiles to handOf("147m25p3sESWNCFB", "6s"),
        Fan.UpperFour to handOf("99s88p", "9s", listOf("chi 567m", "chi 789p", "pon 666s")),
        Fan.LowerFour to handOf("11s33p", "1s", listOf("chi 123m", "chi 345p", "pon 444s")),
        Fan.BigThreeWinds to handOf("45m99p", "6m", listOf("pon EEE", "pon SSS", "pon CCC")),
        Fan.MixedStraight to handOf("78mNNN55m", "9m", listOf("chi 123m", "chi 456p")),
        Fan.ReversibleTiles to handOf("66p44s", "6p", listOf("chi 123p", "pon 222s", "pon 888s")),
        Fan.MixedTripleChow to handOf("34s99mNNN", "5s", listOf("chi 234m", "chi 234p")),
        Fan.MixedShiftedPungs to handOf("55s789mEE", "5s", listOf("pon 222m", "pon 333p")),
        Fan.AllPungs to handOf("89mNN", "7m", listOf("pon 222m", "pon 555p", "pon 888s")),
        Fan.HalfFlush to handOf("NNN56mBB", "4m", listOf("chi 234m", "pon 777p")),
        Fan.MixedShiftedChows to handOf("56s888mNN", "7s", listOf("chi 234m", "chi 345p")),
        Fan.AllTypes to handOf("45sNNNEE", "3s", listOf("chi 234m", "chi 678p")),
        Fan.MeldedHand to handOf("N", "N", listOf("chi 234m", "chi 678p", "ankan 8888s", "chi 345s")),
        Fan.OutsideHand to handOf("22s99m", "2s", listOf("chi 123m", "chi 789p", "pon NNN")),
        Fan.FullyConcealedHand to handOf("678p88845sNN", "3s", listOf("chi 234m"), isTsumo = true),
        Fan.ConcealedHand to handOf("678p88845sNN", "3s", listOf("chi 234m")),
        Fan.AllChows to handOf("45s456mNN", "3s", listOf("chi 234m", "chi 678p")),
        Fan.TileHog to handOf("45s678pNN", "3s", listOf("chi 234m", "kan 5555m")),
        Fan.DoublePung to handOf("45s678mNN", "3s", listOf("pon 222m", "pon 333p")),
        Fan.TwoConcealedPungs to handOf("777p34588sNN", "8s", listOf("chi 234m")),
        Fan.AllSimples to handOf("45s99m", "3s", listOf("chi 234m", "chi 678p", "pon 888s")),
        Fan.PungOfTerminalsOrHonors to handOf("45sEEE99m", "3s", listOf("chi 234m", "chi 678p")),
        Fan.OneVoidedSuit to handOf("NNN56mBB", "4m", listOf("chi 234m", "pon 777m")),
        Fan.EdgeWait to handOf("12345sNN", "3s", listOf("chi 678p", "pon 888s")),
        Fan.ClosedWait to handOf("45567sNN", "6s", listOf("chi 678p", "pon 888s")),
        Fan.SingleWait to handOf("3456s", "3s", listOf("chi 234m", "chi 678p", "pon 888s")),
    )
}
