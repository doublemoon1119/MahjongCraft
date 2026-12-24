package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.catalogue

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueExample
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueTileGroup
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueTileGroupRole
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.catalogueTiles
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes

/**
 * 取得番種的牌例。
 *
 * 除了花牌，每個番種都是一副完整的和牌，且不含花牌就達到標準的起和番數。沒有另外說明時，圈風是東、門風是南，
 * 和別人打出的牌。
 *
 * @param type 番種。
 * @return 牌例。
 */
internal fun guobiaoCatalogueExample(type: GuobiaoFanType): RuleCatalogueExample = when (type) {
    GuobiaoFanType.BigFourWinds -> hand("E E E S S S W W W N N N m5", winning = "m5")
    GuobiaoFanType.BigThreeDragons -> hand("R R R G G G Wh Wh Wh m1 m2 p9 p9", winning = "m3")
    GuobiaoFanType.AllGreen -> hand("s2 s2 s3 s3 s4 s4 s6 s6 s6 G G G s8", winning = "s8")
    GuobiaoFanType.NineGates -> hand("s1 s1 s1 s2 s3 s4 s5 s6 s7 s8 s9 s9 s9", winning = "s5")
    GuobiaoFanType.FourKongs -> hand(
        tiles = "m3",
        winning = "m3",
        melds = listOf(openKong("m1 m1 m1 m1"), openKong("p5 p5 p5 p5"), concealedKong("s9 s9 s9 s9"), openKong("E E E E")),
    )
    GuobiaoFanType.SevenShiftedPairs -> hand("p2 p2 p3 p3 p4 p4 p5 p5 p6 p6 p7 p7 p8", winning = "p8")
    GuobiaoFanType.ThirteenOrphans -> hand("m1 m9 p1 p9 s1 s9 E S W N R G Wh", winning = "m1")
    GuobiaoFanType.AllTerminals -> hand("m1 m1 m1 m9 m9 m9 p1 p1 p1 p9 p9 p9 s1", winning = "s1")
    GuobiaoFanType.LittleFourWinds -> hand("E E E S S S W W W N N p1 p2", winning = "p3")
    GuobiaoFanType.LittleThreeDragons -> hand("R R R G G G Wh Wh m2 m3 m4 s6 s7", winning = "s8")
    GuobiaoFanType.AllHonors -> hand("E E E S S S R R R G G Wh Wh", winning = "Wh")
    GuobiaoFanType.FourConcealedPungs -> hand("m2 m2 m2 m5 m5 m5 p8 p8 p8 s3 s3 s3 p7", winning = "p7")
    GuobiaoFanType.PureTerminalChows -> hand("p1 p1 p2 p2 p3 p3 p7 p7 p8 p8 p9 p5 p5", winning = "p9")
    GuobiaoFanType.QuadrupleChow -> hand("m2 m2 m2 m2 m3 m3 m3 m3 m4 m4 m4 m4 p8", winning = "p8")
    GuobiaoFanType.FourPureShiftedPungs -> hand("s3 s3 s3 s4 s4 s4 s5 s5 s5 s6 s6 s6 m9", winning = "m9")
    GuobiaoFanType.FourPureShiftedChows -> hand("p1 p2 p3 p2 p3 p4 p3 p4 p5 p5 p6 E E", winning = "p4")
    GuobiaoFanType.ThreeKongs -> hand(
        tiles = "s3 s4 m5 m5",
        winning = "s5",
        melds = listOf(openKong("m2 m2 m2 m2"), concealedKong("p6 p6 p6 p6"), openKong("s8 s8 s8 s8")),
    )
    GuobiaoFanType.AllTerminalsAndHonors -> hand("m1 m1 m1 p9 p9 p9 E E E R R R s9", winning = "s9")
    GuobiaoFanType.SevenPairs -> hand("m2 m2 m5 m5 m8 m8 p3 p3 p7 p7 s4 s4 s9", winning = "s9")
    GuobiaoFanType.GreaterHonorsAndKnittedTiles -> hand("m1 m4 m7 p5 p8 s3 E S W N R G Wh", winning = "s6")
    GuobiaoFanType.AllEvenPungs -> hand("m2 m2 m2 m4 m4 m4 p6 p6 p6 p8 p8 p8 s2", winning = "s2")
    GuobiaoFanType.FullFlush -> hand("m1 m1 m1 m2 m3 m4 m5 m6 m7 m9 m9 m7 m8", winning = "m6")
    GuobiaoFanType.PureTripleChow -> hand(
        tiles = "p3 p4 p5 p3 p4 p5 s6 s7 m2 m2",
        winning = "s8",
        melds = listOf(open("p3 p4 p5")),
    )
    GuobiaoFanType.PureShiftedPungs -> hand("s4 s4 s4 s5 s5 s5 s6 s6 s6 m2 m3 p9 p9", winning = "m1")
    GuobiaoFanType.UpperTiles -> hand("m7 m8 m9 p7 p8 p9 s7 s7 s7 s9 s9 s7 s8", winning = "s9")
    GuobiaoFanType.MiddleTiles -> hand("m4 m5 m6 p4 p5 p6 s4 s4 s4 p5 p5 s5 s6", winning = "s4")
    GuobiaoFanType.LowerTiles -> hand("m1 m2 m3 p1 p2 p3 s2 s2 s2 p1 p1 s1 s2", winning = "s3")
    GuobiaoFanType.PureStraight -> hand("p1 p2 p3 p4 p5 p6 p7 p8 p9 m4 m5 S S", winning = "m6")
    GuobiaoFanType.ThreeSuitedTerminalChows -> hand("m1 m2 m3 m7 m8 m9 p1 p2 p3 p7 p8 s5 s5", winning = "p9")
    GuobiaoFanType.PureShiftedChows -> hand("s1 s2 s3 s3 s4 s5 s5 s6 R R R m8 m8", winning = "s7")
    GuobiaoFanType.AllFives -> hand("m3 m4 m5 p4 p5 p6 s5 s5 s5 s6 s7 p5 p5", winning = "s5")
    GuobiaoFanType.TriplePung -> hand("m6 m6 m6 p6 p6 p6 s6 s6 s6 p1 p2 N N", winning = "p3")
    GuobiaoFanType.ThreeConcealedPungs -> hand("m2 m2 m2 p5 p5 p5 s7 s7 s7 s4 s5 m9 m9", winning = "s6")
    GuobiaoFanType.LesserHonorsAndKnittedTiles -> hand("m1 m4 m7 p2 p5 p8 s3 s6 E S W N R", winning = "G")
    GuobiaoFanType.KnittedStraight -> hand("m1 m4 m7 p2 p5 p8 s3 s6 s9 s8 s8 p4 p5", winning = "p6")
    GuobiaoFanType.UpperFour -> hand("m6 m7 m8 p7 p8 p9 s6 s6 s6 s9 s9 p7 p8", winning = "p6")
    GuobiaoFanType.LowerFour -> hand("m1 m2 m3 p2 p3 p4 s1 s1 s1 s4 s4 p2 p3", winning = "p4")
    GuobiaoFanType.BigThreeWinds -> hand("E E E S S S W W W p5 p6 m8 m8", winning = "p7")
    GuobiaoFanType.MixedStraight -> hand("m1 m2 m3 p4 p5 p6 s7 s8 m8 m8 m8 E E", winning = "s9")
    GuobiaoFanType.ReversibleTiles -> hand("p1 p2 p3 p3 p4 p5 s4 s5 s6 s8 s8 Wh Wh", winning = "s8")
    GuobiaoFanType.MixedTripleChow -> hand("m4 m5 m6 p4 p5 p6 s5 s6 p9 p9 p9 E E", winning = "s4")
    GuobiaoFanType.MixedShiftedPungs -> hand("m3 m3 m3 p4 p4 p4 s5 s5 s5 s7 s8 p1 p1", winning = "s9")
    GuobiaoFanType.ChickenHand -> hand(
        tiles = "m6 m7 m8 p5 p6 s8 s8 s8 N N",
        winning = "p4",
        melds = listOf(open("m2 m3 m4")),
    )
    GuobiaoFanType.LastTileDraw -> hand(
        tiles = "m2 m3 m4 p5 p6 p7 s6 s7 s8 p2 p2 s4 s5",
        winning = "s3",
        descriptionKey = GuobiaoCatalogueKeys.EXAMPLE_LAST_DRAW,
    )
    GuobiaoFanType.LastTileClaim -> hand(
        tiles = "m2 m3 m4 p5 p6 p7 s6 s7 s8 p2 p2 s4 s5",
        winning = "s3",
        descriptionKey = GuobiaoCatalogueKeys.EXAMPLE_LAST_CLAIM,
    )
    GuobiaoFanType.OutWithReplacementTile -> hand(
        tiles = "p5 p6 p7 s6 s7 s8 p2 p2 s4 s5",
        winning = "s3",
        melds = listOf(concealedKong("m3 m3 m3 m3")),
        descriptionKey = GuobiaoCatalogueKeys.EXAMPLE_REPLACEMENT_WIN,
    )
    GuobiaoFanType.RobbingTheKong -> hand(
        tiles = "m2 m3 m4 p5 p6 p7 s6 s7 s8 p2 p2 s4 s5",
        winning = "s3",
        descriptionKey = GuobiaoCatalogueKeys.EXAMPLE_ROBBING_KONG,
    )
    GuobiaoFanType.AllPungs -> hand(
        tiles = "m9 m9 N N",
        winning = "m9",
        melds = listOf(open("m2 m2 m2"), open("p8 p8 p8"), open("G G G")),
    )
    GuobiaoFanType.HalfFlush -> hand("m1 m2 m3 m5 m6 m7 m9 m9 E E E m4 m5", winning = "m3")
    GuobiaoFanType.MixedShiftedChows -> hand("m2 m3 m4 p3 p4 p5 s5 s6 m8 m8 m8 p2 p2", winning = "s4")
    GuobiaoFanType.AllTypes -> hand("m1 m2 m3 p5 p6 s7 s8 s9 E E E R R", winning = "p7")
    GuobiaoFanType.MeldedHand -> hand(
        tiles = "s9",
        winning = "s9",
        melds = listOf(open("m1 m2 m3"), open("p7 p7 p7"), open("s4 s5 s6"), open("R R R")),
    )
    GuobiaoFanType.TwoConcealedKongs -> hand(
        tiles = "p2 p3 p4 s4 s5 m8 m8",
        winning = "s6",
        melds = listOf(concealedKong("m3 m3 m3 m3"), concealedKong("p7 p7 p7 p7")),
    )
    GuobiaoFanType.TwoDragonPungs -> hand("R R R G G G m2 m3 m4 p6 p7 s9 s9", winning = "p5")
    GuobiaoFanType.MeldedAndConcealedKongs -> hand(
        tiles = "m5 m6 p5 p6 p7 s2 s2",
        winning = "m7",
        melds = listOf(openKong("s4 s4 s4 s4"), concealedKong("E E E E")),
    )
    GuobiaoFanType.OutsideHand -> hand("m1 m2 m3 p7 p8 p9 s9 s9 s9 s1 s2 E E", winning = "s3")
    GuobiaoFanType.FullyConcealedHand -> hand(
        tiles = "m2 m3 m4 p5 p6 p7 s6 s7 s8 p2 p2 s4 s5",
        winning = "s3",
        descriptionKey = GuobiaoCatalogueKeys.EXAMPLE_SELF_DRAW,
    )
    GuobiaoFanType.TwoMeldedKongs -> hand(
        tiles = "p3 p4 s5 s6 s7 s8 s8",
        winning = "p5",
        melds = listOf(openKong("E E E E"), openKong("R R R R")),
    )
    GuobiaoFanType.LastTile -> hand(
        tiles = "m2 m3 m4 p5 p6 p7 s6 s7 s8 p2 p2 s4 s5",
        winning = "s3",
        descriptionKey = GuobiaoCatalogueKeys.EXAMPLE_LAST_OF_KIND,
    )
    GuobiaoFanType.DragonPung -> hand("m1 m2 m3 p4 p5 p6 s7 s8 R R R m9 m9", winning = "s9")
    GuobiaoFanType.PrevalentWind -> hand(
        tiles = "m1 m2 m3 p4 p5 p6 s7 s8 E E E m9 m9",
        winning = "s9",
        descriptionKey = GuobiaoCatalogueKeys.EXAMPLE_ROUND_WIND,
    )
    GuobiaoFanType.SeatWind -> hand(
        tiles = "m1 m2 m3 p4 p5 p6 s7 s8 S S S m9 m9",
        winning = "s9",
        descriptionKey = GuobiaoCatalogueKeys.EXAMPLE_SEAT_WIND,
    )
    GuobiaoFanType.ConcealedHand -> hand(
        tiles = "m1 m2 m3 p4 p5 p6 s7 s8 m5 m5 m5 p8 p8",
        winning = "s9",
        descriptionKey = GuobiaoCatalogueKeys.EXAMPLE_DISCARD,
    )
    GuobiaoFanType.AllChows -> hand("m1 m2 m3 p4 p5 p6 s7 s8 p2 p3 p4 m6 m6", winning = "s9")
    GuobiaoFanType.TileHog -> hand("m1 m2 m3 m3 m3 m3 p4 p5 p6 s7 s8 E E", winning = "s9")
    GuobiaoFanType.DoublePung -> hand("m7 m7 m7 p7 p7 p7 s3 s4 s5 s6 s7 s2 s2", winning = "s8")
    GuobiaoFanType.TwoConcealedPungs -> hand("p3 p3 p3 p7 p7 p7 p1 p2 p3 p4 p5 E E", winning = "p6")
    GuobiaoFanType.ConcealedKong -> hand(
        tiles = "m1 m2 m3 p4 p5 p6 s7 s8 E E",
        winning = "s9",
        melds = listOf(concealedKong("m6 m6 m6 m6")),
    )
    GuobiaoFanType.AllSimples -> hand("m2 m3 m4 p3 p4 p5 s5 s6 s7 s7 s7 p2 p2", winning = "s4")
    GuobiaoFanType.PureDoubleChow -> hand("m1 m1 m2 m2 m3 m3 p4 p5 p6 s7 s8 E E", winning = "s9")
    GuobiaoFanType.MixedDoubleChow -> hand("m1 m2 m3 p4 p5 p6 s7 s8 p1 p2 p3 E E", winning = "s9")
    GuobiaoFanType.ShortStraight -> hand("m1 m2 m3 m4 m5 m6 p2 p3 p4 s3 s4 E E", winning = "s5")
    GuobiaoFanType.TwoTerminalChows -> hand("m1 m2 m3 m7 m8 m4 m4 m4 R R R E E", winning = "m9")
    GuobiaoFanType.PungOfTerminalsOrHonors -> hand("m1 m2 m3 p4 p5 p6 s7 s8 m9 m9 m9 E E", winning = "s9")
    GuobiaoFanType.MeldedKong -> hand(
        tiles = "m1 m2 m3 p4 p5 p6 s7 s8 E E",
        winning = "s9",
        melds = listOf(openKong("m6 m6 m6 m6")),
    )
    GuobiaoFanType.OneVoidedSuit -> hand("R R R G G G m2 m3 m4 p6 p7 p9 p9", winning = "p5")
    GuobiaoFanType.NoHonors -> hand("m1 m2 m3 p4 p5 p6 s7 s8 s6 s6 s6 m5 m5", winning = "s9")
    GuobiaoFanType.EdgeWait -> hand("m1 m2 p4 p5 p6 s7 s8 s9 s6 s6 s6 E E", winning = "m3")
    GuobiaoFanType.ClosedWait -> hand("m1 m3 p4 p5 p6 s7 s8 s9 s6 s6 s6 E E", winning = "m2")
    GuobiaoFanType.SingleWait -> hand("m1 m2 m3 p4 p5 p6 s7 s8 s9 s6 s6 s6 E", winning = "E")
    GuobiaoFanType.SelfDrawn -> hand(
        tiles = "p4 p5 p6 s7 s8 s6 s6 s6 E E",
        winning = "s9",
        melds = listOf(open("m1 m2 m3")),
        descriptionKey = GuobiaoCatalogueKeys.EXAMPLE_SELF_DRAW,
    )
    GuobiaoFanType.FlowerTile -> guobiaoFlowersExample()
}

/**
 * 列出全部花牌。
 *
 * @return 八張花牌的示意。
 */
internal fun guobiaoFlowersExample(): RuleCatalogueExample = RuleCatalogueExample(
    completeHand = false,
    groups = listOf(RuleCatalogueTileGroup(RuleCatalogueTileGroupRole.ILLUSTRATION, GuobiaoTileTypes.ALL.map { TileFaceView(Tile.Extension(it)) })),
)

/**
 * 建立一副完整和牌的牌例。牌的寫法見 [catalogueTiles]。
 *
 * @param tiles 不含和牌張的手牌。
 * @param winning 和牌張。
 * @param melds 副露。
 * @param descriptionKey 和牌情境的說明翻譯鍵。不需要說明時為 null。
 * @return 牌例。
 */
private fun hand(
    tiles: String,
    winning: String,
    melds: List<RuleCatalogueTileGroup> = emptyList(),
    descriptionKey: String? = null,
): RuleCatalogueExample = RuleCatalogueExample(
    completeHand = true,
    groups = listOf(RuleCatalogueTileGroup(RuleCatalogueTileGroupRole.HAND, catalogueTiles(tiles))) +
        melds +
        RuleCatalogueTileGroup(RuleCatalogueTileGroupRole.WINNING_TILE, catalogueTiles(winning)),
    descriptionTranslationKey = descriptionKey,
)

/** 建立一副吃或碰，牌為 [tiles]。 */
private fun open(tiles: String): RuleCatalogueTileGroup = RuleCatalogueTileGroup(RuleCatalogueTileGroupRole.OPEN_MELD, catalogueTiles(tiles))

/** 建立一副明槓，牌為 [tiles]。 */
private fun openKong(tiles: String): RuleCatalogueTileGroup = RuleCatalogueTileGroup(RuleCatalogueTileGroupRole.OPEN_KAN, catalogueTiles(tiles))

/** 建立一副暗槓，牌為 [tiles]。 */
private fun concealedKong(tiles: String): RuleCatalogueTileGroup = RuleCatalogueTileGroup(RuleCatalogueTileGroupRole.CLOSED_KAN, catalogueTiles(tiles))
