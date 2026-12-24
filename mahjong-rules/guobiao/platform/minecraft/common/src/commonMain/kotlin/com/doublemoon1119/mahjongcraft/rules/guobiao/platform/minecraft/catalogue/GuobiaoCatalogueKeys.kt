package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.catalogue

import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType

/** 國標麻將圖鑑的分頁名稱、說明、牌例與不適用原因的翻譯鍵。 */
internal object GuobiaoCatalogueKeys {
    /** 每種番數的名稱，依番數由高到低排列，用作分頁名稱與條目標籤。 */
    val FAN_VALUES: Map<Int, String> = mapOf(
        88 to "mahjongcraft.guobiao.rule_catalogue.fan_value.88",
        64 to "mahjongcraft.guobiao.rule_catalogue.fan_value.64",
        48 to "mahjongcraft.guobiao.rule_catalogue.fan_value.48",
        32 to "mahjongcraft.guobiao.rule_catalogue.fan_value.32",
        24 to "mahjongcraft.guobiao.rule_catalogue.fan_value.24",
        16 to "mahjongcraft.guobiao.rule_catalogue.fan_value.16",
        12 to "mahjongcraft.guobiao.rule_catalogue.fan_value.12",
        8 to "mahjongcraft.guobiao.rule_catalogue.fan_value.8",
        6 to "mahjongcraft.guobiao.rule_catalogue.fan_value.6",
        5 to "mahjongcraft.guobiao.rule_catalogue.fan_value.5",
        4 to "mahjongcraft.guobiao.rule_catalogue.fan_value.4",
        2 to "mahjongcraft.guobiao.rule_catalogue.fan_value.2",
        1 to "mahjongcraft.guobiao.rule_catalogue.fan_value.1",
    )

    /** 這場對局沒有使用花牌。 */
    const val FLOWERS_UNAVAILABLE: String = "mahjongcraft.guobiao.rule_catalogue.unavailable.flowers"

    /** 「和牌條件」牌例的小標題。 */
    const val EXAMPLE_STANDARD: String = "mahjongcraft.guobiao.rule_catalogue.example.standard"

    /** 自摸牌牆最後一張牌時的牌例說明。 */
    const val EXAMPLE_LAST_DRAW: String = "mahjongcraft.guobiao.rule_catalogue.example.last_draw"

    /** 和最後一張捨牌時的牌例說明。 */
    const val EXAMPLE_LAST_CLAIM: String = "mahjongcraft.guobiao.rule_catalogue.example.last_claim"

    /** 槓上開花的牌例說明。 */
    const val EXAMPLE_REPLACEMENT_WIN: String = "mahjongcraft.guobiao.rule_catalogue.example.replacement"

    /** 搶槓和的牌例說明。 */
    const val EXAMPLE_ROBBING_KONG: String = "mahjongcraft.guobiao.rule_catalogue.example.robbing"

    /** 自摸的牌例說明。 */
    const val EXAMPLE_SELF_DRAW: String = "mahjongcraft.guobiao.rule_catalogue.example.self_draw"

    /** 和絕張的牌例說明。 */
    const val EXAMPLE_LAST_OF_KIND: String = "mahjongcraft.guobiao.rule_catalogue.example.last_of_kind"

    /** 圈風刻的牌例說明。 */
    const val EXAMPLE_ROUND_WIND: String = "mahjongcraft.guobiao.rule_catalogue.example.round_wind"

    /** 門風刻的牌例說明。 */
    const val EXAMPLE_SEAT_WIND: String = "mahjongcraft.guobiao.rule_catalogue.example.seat_wind"

    /** 和別人打出的牌時的牌例說明。 */
    const val EXAMPLE_DISCARD: String = "mahjongcraft.guobiao.rule_catalogue.example.discard"

    /** 每個番種的說明。 */
    val FAN_DESCRIPTIONS: Map<GuobiaoFanType, String> = mapOf(
        GuobiaoFanType.BigFourWinds to "mahjongcraft.guobiao.rule_catalogue.fan.big_four_winds.description",
        GuobiaoFanType.BigThreeDragons to "mahjongcraft.guobiao.rule_catalogue.fan.big_three_dragons.description",
        GuobiaoFanType.AllGreen to "mahjongcraft.guobiao.rule_catalogue.fan.all_green.description",
        GuobiaoFanType.NineGates to "mahjongcraft.guobiao.rule_catalogue.fan.nine_gates.description",
        GuobiaoFanType.FourKongs to "mahjongcraft.guobiao.rule_catalogue.fan.four_kongs.description",
        GuobiaoFanType.SevenShiftedPairs to "mahjongcraft.guobiao.rule_catalogue.fan.seven_shifted_pairs.description",
        GuobiaoFanType.ThirteenOrphans to "mahjongcraft.guobiao.rule_catalogue.fan.thirteen_orphans.description",
        GuobiaoFanType.AllTerminals to "mahjongcraft.guobiao.rule_catalogue.fan.all_terminals.description",
        GuobiaoFanType.LittleFourWinds to "mahjongcraft.guobiao.rule_catalogue.fan.little_four_winds.description",
        GuobiaoFanType.LittleThreeDragons to "mahjongcraft.guobiao.rule_catalogue.fan.little_three_dragons.description",
        GuobiaoFanType.AllHonors to "mahjongcraft.guobiao.rule_catalogue.fan.all_honors.description",
        GuobiaoFanType.FourConcealedPungs to "mahjongcraft.guobiao.rule_catalogue.fan.four_concealed_pungs.description",
        GuobiaoFanType.PureTerminalChows to "mahjongcraft.guobiao.rule_catalogue.fan.pure_terminal_chows.description",
        GuobiaoFanType.QuadrupleChow to "mahjongcraft.guobiao.rule_catalogue.fan.quadruple_chow.description",
        GuobiaoFanType.FourPureShiftedPungs to "mahjongcraft.guobiao.rule_catalogue.fan.four_pure_shifted_pungs.description",
        GuobiaoFanType.FourPureShiftedChows to "mahjongcraft.guobiao.rule_catalogue.fan.four_pure_shifted_chows.description",
        GuobiaoFanType.ThreeKongs to "mahjongcraft.guobiao.rule_catalogue.fan.three_kongs.description",
        GuobiaoFanType.AllTerminalsAndHonors to "mahjongcraft.guobiao.rule_catalogue.fan.all_terminals_and_honors.description",
        GuobiaoFanType.SevenPairs to "mahjongcraft.guobiao.rule_catalogue.fan.seven_pairs.description",
        GuobiaoFanType.GreaterHonorsAndKnittedTiles to "mahjongcraft.guobiao.rule_catalogue.fan.greater_honors_and_knitted_tiles.description",
        GuobiaoFanType.AllEvenPungs to "mahjongcraft.guobiao.rule_catalogue.fan.all_even_pungs.description",
        GuobiaoFanType.FullFlush to "mahjongcraft.guobiao.rule_catalogue.fan.full_flush.description",
        GuobiaoFanType.PureTripleChow to "mahjongcraft.guobiao.rule_catalogue.fan.pure_triple_chow.description",
        GuobiaoFanType.PureShiftedPungs to "mahjongcraft.guobiao.rule_catalogue.fan.pure_shifted_pungs.description",
        GuobiaoFanType.UpperTiles to "mahjongcraft.guobiao.rule_catalogue.fan.upper_tiles.description",
        GuobiaoFanType.MiddleTiles to "mahjongcraft.guobiao.rule_catalogue.fan.middle_tiles.description",
        GuobiaoFanType.LowerTiles to "mahjongcraft.guobiao.rule_catalogue.fan.lower_tiles.description",
        GuobiaoFanType.PureStraight to "mahjongcraft.guobiao.rule_catalogue.fan.pure_straight.description",
        GuobiaoFanType.ThreeSuitedTerminalChows to "mahjongcraft.guobiao.rule_catalogue.fan.three_suited_terminal_chows.description",
        GuobiaoFanType.PureShiftedChows to "mahjongcraft.guobiao.rule_catalogue.fan.pure_shifted_chows.description",
        GuobiaoFanType.AllFives to "mahjongcraft.guobiao.rule_catalogue.fan.all_fives.description",
        GuobiaoFanType.TriplePung to "mahjongcraft.guobiao.rule_catalogue.fan.triple_pung.description",
        GuobiaoFanType.ThreeConcealedPungs to "mahjongcraft.guobiao.rule_catalogue.fan.three_concealed_pungs.description",
        GuobiaoFanType.LesserHonorsAndKnittedTiles to "mahjongcraft.guobiao.rule_catalogue.fan.lesser_honors_and_knitted_tiles.description",
        GuobiaoFanType.KnittedStraight to "mahjongcraft.guobiao.rule_catalogue.fan.knitted_straight.description",
        GuobiaoFanType.UpperFour to "mahjongcraft.guobiao.rule_catalogue.fan.upper_four.description",
        GuobiaoFanType.LowerFour to "mahjongcraft.guobiao.rule_catalogue.fan.lower_four.description",
        GuobiaoFanType.BigThreeWinds to "mahjongcraft.guobiao.rule_catalogue.fan.big_three_winds.description",
        GuobiaoFanType.MixedStraight to "mahjongcraft.guobiao.rule_catalogue.fan.mixed_straight.description",
        GuobiaoFanType.ReversibleTiles to "mahjongcraft.guobiao.rule_catalogue.fan.reversible_tiles.description",
        GuobiaoFanType.MixedTripleChow to "mahjongcraft.guobiao.rule_catalogue.fan.mixed_triple_chow.description",
        GuobiaoFanType.MixedShiftedPungs to "mahjongcraft.guobiao.rule_catalogue.fan.mixed_shifted_pungs.description",
        GuobiaoFanType.ChickenHand to "mahjongcraft.guobiao.rule_catalogue.fan.chicken_hand.description",
        GuobiaoFanType.LastTileDraw to "mahjongcraft.guobiao.rule_catalogue.fan.last_tile_draw.description",
        GuobiaoFanType.LastTileClaim to "mahjongcraft.guobiao.rule_catalogue.fan.last_tile_claim.description",
        GuobiaoFanType.OutWithReplacementTile to "mahjongcraft.guobiao.rule_catalogue.fan.out_with_replacement_tile.description",
        GuobiaoFanType.RobbingTheKong to "mahjongcraft.guobiao.rule_catalogue.fan.robbing_the_kong.description",
        GuobiaoFanType.AllPungs to "mahjongcraft.guobiao.rule_catalogue.fan.all_pungs.description",
        GuobiaoFanType.HalfFlush to "mahjongcraft.guobiao.rule_catalogue.fan.half_flush.description",
        GuobiaoFanType.MixedShiftedChows to "mahjongcraft.guobiao.rule_catalogue.fan.mixed_shifted_chows.description",
        GuobiaoFanType.AllTypes to "mahjongcraft.guobiao.rule_catalogue.fan.all_types.description",
        GuobiaoFanType.MeldedHand to "mahjongcraft.guobiao.rule_catalogue.fan.melded_hand.description",
        GuobiaoFanType.TwoConcealedKongs to "mahjongcraft.guobiao.rule_catalogue.fan.two_concealed_kongs.description",
        GuobiaoFanType.TwoDragonPungs to "mahjongcraft.guobiao.rule_catalogue.fan.two_dragon_pungs.description",
        GuobiaoFanType.MeldedAndConcealedKongs to "mahjongcraft.guobiao.rule_catalogue.fan.melded_and_concealed_kongs.description",
        GuobiaoFanType.OutsideHand to "mahjongcraft.guobiao.rule_catalogue.fan.outside_hand.description",
        GuobiaoFanType.FullyConcealedHand to "mahjongcraft.guobiao.rule_catalogue.fan.fully_concealed_hand.description",
        GuobiaoFanType.TwoMeldedKongs to "mahjongcraft.guobiao.rule_catalogue.fan.two_melded_kongs.description",
        GuobiaoFanType.LastTile to "mahjongcraft.guobiao.rule_catalogue.fan.last_tile.description",
        GuobiaoFanType.DragonPung to "mahjongcraft.guobiao.rule_catalogue.fan.dragon_pung.description",
        GuobiaoFanType.PrevalentWind to "mahjongcraft.guobiao.rule_catalogue.fan.prevalent_wind.description",
        GuobiaoFanType.SeatWind to "mahjongcraft.guobiao.rule_catalogue.fan.seat_wind.description",
        GuobiaoFanType.ConcealedHand to "mahjongcraft.guobiao.rule_catalogue.fan.concealed_hand.description",
        GuobiaoFanType.AllChows to "mahjongcraft.guobiao.rule_catalogue.fan.all_chows.description",
        GuobiaoFanType.TileHog to "mahjongcraft.guobiao.rule_catalogue.fan.tile_hog.description",
        GuobiaoFanType.DoublePung to "mahjongcraft.guobiao.rule_catalogue.fan.double_pung.description",
        GuobiaoFanType.TwoConcealedPungs to "mahjongcraft.guobiao.rule_catalogue.fan.two_concealed_pungs.description",
        GuobiaoFanType.ConcealedKong to "mahjongcraft.guobiao.rule_catalogue.fan.concealed_kong.description",
        GuobiaoFanType.AllSimples to "mahjongcraft.guobiao.rule_catalogue.fan.all_simples.description",
        GuobiaoFanType.PureDoubleChow to "mahjongcraft.guobiao.rule_catalogue.fan.pure_double_chow.description",
        GuobiaoFanType.MixedDoubleChow to "mahjongcraft.guobiao.rule_catalogue.fan.mixed_double_chow.description",
        GuobiaoFanType.ShortStraight to "mahjongcraft.guobiao.rule_catalogue.fan.short_straight.description",
        GuobiaoFanType.TwoTerminalChows to "mahjongcraft.guobiao.rule_catalogue.fan.two_terminal_chows.description",
        GuobiaoFanType.PungOfTerminalsOrHonors to "mahjongcraft.guobiao.rule_catalogue.fan.pung_of_terminals_or_honors.description",
        GuobiaoFanType.MeldedKong to "mahjongcraft.guobiao.rule_catalogue.fan.melded_kong.description",
        GuobiaoFanType.OneVoidedSuit to "mahjongcraft.guobiao.rule_catalogue.fan.one_voided_suit.description",
        GuobiaoFanType.NoHonors to "mahjongcraft.guobiao.rule_catalogue.fan.no_honors.description",
        GuobiaoFanType.EdgeWait to "mahjongcraft.guobiao.rule_catalogue.fan.edge_wait.description",
        GuobiaoFanType.ClosedWait to "mahjongcraft.guobiao.rule_catalogue.fan.closed_wait.description",
        GuobiaoFanType.SingleWait to "mahjongcraft.guobiao.rule_catalogue.fan.single_wait.description",
        GuobiaoFanType.SelfDrawn to "mahjongcraft.guobiao.rule_catalogue.fan.self_drawn.description",
        GuobiaoFanType.FlowerTile to "mahjongcraft.guobiao.rule_catalogue.fan.flower_tile.description",
    )
}
