package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.catalogue

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.base.TileTypeId
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueExample
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueTileGroup
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.RuleCatalogueTileGroupRole
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.catalogueTiles
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes

/**
 * 取得番種的牌例。
 *
 * 除了只看花牌的番種，每個番種都是一副完整的食糊牌，且達到標準的起糊番數。沒有另外說明時，圈風是東、門風是南，
 * 食別人打出的牌，而且沒有摸到花牌。
 *
 * @param type 番種。
 * @return 牌例。
 */
internal fun hongKongCatalogueExample(type: HongKongFanType): RuleCatalogueExample = when (type) {
    HongKongFanType.BigFourWinds -> hand("E E E S S S W W W N N N m5", winning = "m5")
    HongKongFanType.SmallFourWinds -> hand("E E E S S S W W W N N p1 p2", winning = "p3")
    HongKongFanType.AllHonors -> hand("E E E S S S R R R G G Wh Wh", winning = "Wh")
    HongKongFanType.AllTerminals -> hand("m1 m1 m1 m9 m9 m9 p1 p1 p1 p9 p9 p9 s1", winning = "s1")
    HongKongFanType.FourConcealedTriplets -> hand("m2 m2 m2 m5 m5 m5 p8 p8 p8 s3 s3 s3 p7", winning = "p7")
    HongKongFanType.FourKongs -> hand(
        tiles = "m3",
        winning = "m3",
        melds = listOf(openKong("m1 m1 m1 m1"), openKong("p5 p5 p5 p5"), concealedKong("s9 s9 s9 s9"), openKong("E E E E")),
    )
    HongKongFanType.HeavenlyHand -> hand(READY_HAND, winning = "s3", descriptionKey = HongKongCatalogueKeys.EXAMPLE_HEAVENLY)
    HongKongFanType.EarthlyHand -> hand(READY_HAND, winning = "s3", descriptionKey = HongKongCatalogueKeys.EXAMPLE_EARTHLY)
    HongKongFanType.ThirteenOrphans -> hand("m1 m9 p1 p9 s1 s9 E S W N R G Wh", winning = "m1")
    HongKongFanType.ConsecutiveKongWin -> hand(
        tiles = "s6 s7 s8 p2 p2 s4 s5",
        winning = "s3",
        melds = listOf(concealedKong("m3 m3 m3 m3"), openKong("p8 p8 p8 p8")),
        descriptionKey = HongKongCatalogueKeys.EXAMPLE_CONSECUTIVE_KONGS,
    )
    HongKongFanType.NineGates -> hand("s1 s1 s1 s2 s3 s4 s5 s6 s7 s8 s9 s9 s9", winning = "s5")
    HongKongFanType.BigFlowerWin -> hongKongFlowersExample(HongKongTileTypes.ALL)
    HongKongFanType.FullFlush -> hand("m1 m1 m1 m2 m3 m4 m5 m6 m7 m9 m9 m7 m8", winning = "m6")
    HongKongFanType.BigThreeDragons -> hand("R R R G G G Wh Wh Wh m1 m2 p9 p9", winning = "m3")
    HongKongFanType.HalfFlush -> hand("m1 m2 m3 m5 m6 m7 m9 m9 E E E m4 m5", winning = "m3")
    HongKongFanType.AllTriplets -> hand(
        tiles = "m9 m9 N N",
        winning = "m9",
        melds = listOf(open("m2 m2 m2"), open("p8 p8 p8"), open("G G G")),
    )
    HongKongFanType.SmallThreeDragons -> hand("R R R G G G Wh Wh m2 m3 m4 s6 s7", winning = "s8")
    HongKongFanType.SmallFlowerWin -> hongKongFlowersExample(HongKongTileTypes.ALL.dropLast(1))
    HongKongFanType.AllSequences,
    HongKongFanType.SelfDraw,
    HongKongFanType.NoFlowers,
    -> hand(READY_HAND, winning = "s3", descriptionKey = HongKongCatalogueKeys.EXAMPLE_SELF_DRAW)
    HongKongFanType.MixedTerminals -> hand(
        tiles = "m9 m9 N N",
        winning = "m9",
        melds = listOf(open("m1 m1 m1"), open("p9 p9 p9"), open("G G G")),
    )
    HongKongFanType.DragonTriplet -> hand(
        tiles = "m1 m2 m3 p4 p5 p6 s7 s8 R R R m9 m9",
        winning = "s9",
        descriptionKey = HongKongCatalogueKeys.EXAMPLE_SELF_DRAW,
    )
    HongKongFanType.PrevailingWind -> hand(
        tiles = "m1 m2 m3 p4 p5 p6 s7 s8 E E E m9 m9",
        winning = "s9",
        descriptionKey = HongKongCatalogueKeys.EXAMPLE_ROUND_WIND,
    )
    HongKongFanType.SeatWind -> hand(
        tiles = "m1 m2 m3 p4 p5 p6 s7 s8 S S S m9 m9",
        winning = "s9",
        descriptionKey = HongKongCatalogueKeys.EXAMPLE_SEAT_WIND,
    )
    HongKongFanType.ConcealedHand -> hand(READY_HAND, winning = "s3", descriptionKey = HongKongCatalogueKeys.EXAMPLE_WITHOUT_FLOWERS)
    HongKongFanType.KongReplacement -> hand(
        tiles = "p5 p6 p7 s6 s7 s8 p2 p2 s4 s5",
        winning = "s3",
        melds = listOf(concealedKong("m3 m3 m3 m3")),
        descriptionKey = HongKongCatalogueKeys.EXAMPLE_REPLACEMENT_WIN,
    )
    HongKongFanType.RobbingKong -> hand(READY_HAND, winning = "s3", descriptionKey = HongKongCatalogueKeys.EXAMPLE_ROBBING_KONG)
    HongKongFanType.LastWallTile -> hand(READY_HAND, winning = "s3", descriptionKey = HongKongCatalogueKeys.EXAMPLE_LAST_DRAW)
    HongKongFanType.FlowerSet -> hongKongFlowersExample(HongKongTileTypes.SEASONS)
    HongKongFanType.SeatFlower -> hongKongFlowersExample(
        flowers = listOf(HongKongTileTypes.SUMMER, HongKongTileTypes.ORCHID),
        descriptionKey = HongKongCatalogueKeys.EXAMPLE_SEAT_FLOWERS,
    )
}

/** 聽三索的平糊。 */
private const val READY_HAND: String = "m2 m3 m4 p5 p6 p7 s6 s7 s8 p2 p2 s4 s5"

/**
 * 列出花牌。
 *
 * @param flowers 要列出的花牌。
 * @param descriptionKey 說明翻譯鍵。不需要說明時為 null。
 * @return 花牌的示意。
 */
internal fun hongKongFlowersExample(flowers: List<TileTypeId>, descriptionKey: String? = null): RuleCatalogueExample = RuleCatalogueExample(
    completeHand = false,
    groups = listOf(RuleCatalogueTileGroup(RuleCatalogueTileGroupRole.ILLUSTRATION, flowers.map { TileFaceView(Tile.Extension(it)) })),
    descriptionTranslationKey = descriptionKey,
)

/**
 * 建立一副完整食糊的牌例。牌的寫法見 [catalogueTiles]。
 *
 * @param tiles 不含食糊的牌的手牌。
 * @param winning 食糊的牌。
 * @param melds 副露。
 * @param descriptionKey 食糊情境的說明翻譯鍵。不需要說明時為 null。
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

/** 建立一副上或碰，牌為 [tiles]。 */
private fun open(tiles: String): RuleCatalogueTileGroup = RuleCatalogueTileGroup(RuleCatalogueTileGroupRole.OPEN_MELD, catalogueTiles(tiles))

/** 建立一副明槓，牌為 [tiles]。 */
private fun openKong(tiles: String): RuleCatalogueTileGroup = RuleCatalogueTileGroup(RuleCatalogueTileGroupRole.OPEN_KAN, catalogueTiles(tiles))

/** 建立一副暗槓，牌為 [tiles]。 */
private fun concealedKong(tiles: String): RuleCatalogueTileGroup = RuleCatalogueTileGroup(RuleCatalogueTileGroupRole.CLOSED_KAN, catalogueTiles(tiles))
