package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.text

import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.GuobiaoWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType

/** 國標麻將番種名稱的 translation key，放在 `mahjongcraft.guobiao.fan.` 底下。 */
object GuobiaoFanTranslationKeys {
    /** 番種名稱 key 的前綴。 */
    const val PREFIX: String = "mahjongcraft.guobiao.fan."

    /** 每個番種的名稱 key，依番種宣告順序排列。 */
    private val KEYS: Map<GuobiaoFanType, String> = mapOf(
        GuobiaoFanType.BigFourWinds to "mahjongcraft.guobiao.fan.big_four_winds",
        GuobiaoFanType.BigThreeDragons to "mahjongcraft.guobiao.fan.big_three_dragons",
        GuobiaoFanType.AllGreen to "mahjongcraft.guobiao.fan.all_green",
        GuobiaoFanType.NineGates to "mahjongcraft.guobiao.fan.nine_gates",
        GuobiaoFanType.FourKongs to "mahjongcraft.guobiao.fan.four_kongs",
        GuobiaoFanType.SevenShiftedPairs to "mahjongcraft.guobiao.fan.seven_shifted_pairs",
        GuobiaoFanType.ThirteenOrphans to "mahjongcraft.guobiao.fan.thirteen_orphans",
        GuobiaoFanType.AllTerminals to "mahjongcraft.guobiao.fan.all_terminals",
        GuobiaoFanType.LittleFourWinds to "mahjongcraft.guobiao.fan.little_four_winds",
        GuobiaoFanType.LittleThreeDragons to "mahjongcraft.guobiao.fan.little_three_dragons",
        GuobiaoFanType.AllHonors to "mahjongcraft.guobiao.fan.all_honors",
        GuobiaoFanType.FourConcealedPungs to "mahjongcraft.guobiao.fan.four_concealed_pungs",
        GuobiaoFanType.PureTerminalChows to "mahjongcraft.guobiao.fan.pure_terminal_chows",
        GuobiaoFanType.QuadrupleChow to "mahjongcraft.guobiao.fan.quadruple_chow",
        GuobiaoFanType.FourPureShiftedPungs to "mahjongcraft.guobiao.fan.four_pure_shifted_pungs",
        GuobiaoFanType.FourPureShiftedChows to "mahjongcraft.guobiao.fan.four_pure_shifted_chows",
        GuobiaoFanType.ThreeKongs to "mahjongcraft.guobiao.fan.three_kongs",
        GuobiaoFanType.AllTerminalsAndHonors to "mahjongcraft.guobiao.fan.all_terminals_and_honors",
        GuobiaoFanType.SevenPairs to "mahjongcraft.guobiao.fan.seven_pairs",
        GuobiaoFanType.GreaterHonorsAndKnittedTiles to "mahjongcraft.guobiao.fan.greater_honors_and_knitted_tiles",
        GuobiaoFanType.AllEvenPungs to "mahjongcraft.guobiao.fan.all_even_pungs",
        GuobiaoFanType.FullFlush to "mahjongcraft.guobiao.fan.full_flush",
        GuobiaoFanType.PureTripleChow to "mahjongcraft.guobiao.fan.pure_triple_chow",
        GuobiaoFanType.PureShiftedPungs to "mahjongcraft.guobiao.fan.pure_shifted_pungs",
        GuobiaoFanType.UpperTiles to "mahjongcraft.guobiao.fan.upper_tiles",
        GuobiaoFanType.MiddleTiles to "mahjongcraft.guobiao.fan.middle_tiles",
        GuobiaoFanType.LowerTiles to "mahjongcraft.guobiao.fan.lower_tiles",
        GuobiaoFanType.PureStraight to "mahjongcraft.guobiao.fan.pure_straight",
        GuobiaoFanType.ThreeSuitedTerminalChows to "mahjongcraft.guobiao.fan.three_suited_terminal_chows",
        GuobiaoFanType.PureShiftedChows to "mahjongcraft.guobiao.fan.pure_shifted_chows",
        GuobiaoFanType.AllFives to "mahjongcraft.guobiao.fan.all_fives",
        GuobiaoFanType.TriplePung to "mahjongcraft.guobiao.fan.triple_pung",
        GuobiaoFanType.ThreeConcealedPungs to "mahjongcraft.guobiao.fan.three_concealed_pungs",
        GuobiaoFanType.LesserHonorsAndKnittedTiles to "mahjongcraft.guobiao.fan.lesser_honors_and_knitted_tiles",
        GuobiaoFanType.KnittedStraight to "mahjongcraft.guobiao.fan.knitted_straight",
        GuobiaoFanType.UpperFour to "mahjongcraft.guobiao.fan.upper_four",
        GuobiaoFanType.LowerFour to "mahjongcraft.guobiao.fan.lower_four",
        GuobiaoFanType.BigThreeWinds to "mahjongcraft.guobiao.fan.big_three_winds",
        GuobiaoFanType.MixedStraight to "mahjongcraft.guobiao.fan.mixed_straight",
        GuobiaoFanType.ReversibleTiles to "mahjongcraft.guobiao.fan.reversible_tiles",
        GuobiaoFanType.MixedTripleChow to "mahjongcraft.guobiao.fan.mixed_triple_chow",
        GuobiaoFanType.MixedShiftedPungs to "mahjongcraft.guobiao.fan.mixed_shifted_pungs",
        GuobiaoFanType.ChickenHand to "mahjongcraft.guobiao.fan.chicken_hand",
        GuobiaoFanType.LastTileDraw to "mahjongcraft.guobiao.fan.last_tile_draw",
        GuobiaoFanType.LastTileClaim to "mahjongcraft.guobiao.fan.last_tile_claim",
        GuobiaoFanType.OutWithReplacementTile to "mahjongcraft.guobiao.fan.out_with_replacement_tile",
        GuobiaoFanType.RobbingTheKong to "mahjongcraft.guobiao.fan.robbing_the_kong",
        GuobiaoFanType.AllPungs to "mahjongcraft.guobiao.fan.all_pungs",
        GuobiaoFanType.HalfFlush to "mahjongcraft.guobiao.fan.half_flush",
        GuobiaoFanType.MixedShiftedChows to "mahjongcraft.guobiao.fan.mixed_shifted_chows",
        GuobiaoFanType.AllTypes to "mahjongcraft.guobiao.fan.all_types",
        GuobiaoFanType.MeldedHand to "mahjongcraft.guobiao.fan.melded_hand",
        GuobiaoFanType.TwoConcealedKongs to "mahjongcraft.guobiao.fan.two_concealed_kongs",
        GuobiaoFanType.TwoDragonPungs to "mahjongcraft.guobiao.fan.two_dragon_pungs",
        GuobiaoFanType.MeldedAndConcealedKongs to "mahjongcraft.guobiao.fan.melded_and_concealed_kongs",
        GuobiaoFanType.OutsideHand to "mahjongcraft.guobiao.fan.outside_hand",
        GuobiaoFanType.FullyConcealedHand to "mahjongcraft.guobiao.fan.fully_concealed_hand",
        GuobiaoFanType.TwoMeldedKongs to "mahjongcraft.guobiao.fan.two_melded_kongs",
        GuobiaoFanType.LastTile to "mahjongcraft.guobiao.fan.last_tile",
        GuobiaoFanType.DragonPung to "mahjongcraft.guobiao.fan.dragon_pung",
        GuobiaoFanType.PrevalentWind to "mahjongcraft.guobiao.fan.prevalent_wind",
        GuobiaoFanType.SeatWind to "mahjongcraft.guobiao.fan.seat_wind",
        GuobiaoFanType.ConcealedHand to "mahjongcraft.guobiao.fan.concealed_hand",
        GuobiaoFanType.AllChows to "mahjongcraft.guobiao.fan.all_chows",
        GuobiaoFanType.TileHog to "mahjongcraft.guobiao.fan.tile_hog",
        GuobiaoFanType.DoublePung to "mahjongcraft.guobiao.fan.double_pung",
        GuobiaoFanType.TwoConcealedPungs to "mahjongcraft.guobiao.fan.two_concealed_pungs",
        GuobiaoFanType.ConcealedKong to "mahjongcraft.guobiao.fan.concealed_kong",
        GuobiaoFanType.AllSimples to "mahjongcraft.guobiao.fan.all_simples",
        GuobiaoFanType.PureDoubleChow to "mahjongcraft.guobiao.fan.pure_double_chow",
        GuobiaoFanType.MixedDoubleChow to "mahjongcraft.guobiao.fan.mixed_double_chow",
        GuobiaoFanType.ShortStraight to "mahjongcraft.guobiao.fan.short_straight",
        GuobiaoFanType.TwoTerminalChows to "mahjongcraft.guobiao.fan.two_terminal_chows",
        GuobiaoFanType.PungOfTerminalsOrHonors to "mahjongcraft.guobiao.fan.pung_of_terminals_or_honors",
        GuobiaoFanType.MeldedKong to "mahjongcraft.guobiao.fan.melded_kong",
        GuobiaoFanType.OneVoidedSuit to "mahjongcraft.guobiao.fan.one_voided_suit",
        GuobiaoFanType.NoHonors to "mahjongcraft.guobiao.fan.no_honors",
        GuobiaoFanType.EdgeWait to "mahjongcraft.guobiao.fan.edge_wait",
        GuobiaoFanType.ClosedWait to "mahjongcraft.guobiao.fan.closed_wait",
        GuobiaoFanType.SingleWait to "mahjongcraft.guobiao.fan.single_wait",
        GuobiaoFanType.SelfDrawn to "mahjongcraft.guobiao.fan.self_drawn",
        GuobiaoFanType.FlowerTile to "mahjongcraft.guobiao.fan.flower_tile",
    )

    /** 全部番種名稱 key，語系檔必須剛好提供這些。 */
    val ALL: Set<String> = KEYS.values.toSet()

    /**
     * 取得番種的名稱 key。
     *
     * @param type 番種。
     * @return 名稱 key。
     */
    fun keyFor(type: GuobiaoFanType): String = KEYS.getValue(type)

    /**
     * 取得結算條目的名稱 key。
     *
     * @param entryId 結算條目 ID。
     * @return 名稱 key。不是國標麻將番種時為 null。
     */
    fun keyForEntry(entryId: String): String? = GuobiaoWinSettlementIds.fanType(entryId)?.let(KEYS::getValue)
}
