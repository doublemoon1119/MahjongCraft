package com.doublemoon1119.mahjongcraft.rules.guobiao.flow

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType

/** 國標麻將和牌結算詳情使用的穩定識別碼。 */
object GuobiaoWinSettlementIds {
    /** 贏家補出的花牌欄位。 */
    val FLOWERS_FIELD: String = MahjongCraftMetadata.id("guobiao/win_settlement/flowers")

    /** 番種與番數列表欄位。 */
    val FAN_FIELD: String = MahjongCraftMetadata.id("guobiao/win_settlement/fan")

    /** 包含花牌的總番數欄位。 */
    val FAN_TOTAL_FIELD: String = MahjongCraftMetadata.id("guobiao/win_settlement/fan_total")

    /** 番數單位。 */
    val FAN_UNIT: String = MahjongCraftMetadata.id("guobiao/unit/fan")

    /** 每個番種的條目 ID。 */
    private val FAN_IDS: Map<GuobiaoFanType, String> = mapOf(
        GuobiaoFanType.BigFourWinds to MahjongCraftMetadata.id("guobiao/fan/big_four_winds"),
        GuobiaoFanType.BigThreeDragons to MahjongCraftMetadata.id("guobiao/fan/big_three_dragons"),
        GuobiaoFanType.AllGreen to MahjongCraftMetadata.id("guobiao/fan/all_green"),
        GuobiaoFanType.NineGates to MahjongCraftMetadata.id("guobiao/fan/nine_gates"),
        GuobiaoFanType.FourKongs to MahjongCraftMetadata.id("guobiao/fan/four_kongs"),
        GuobiaoFanType.SevenShiftedPairs to MahjongCraftMetadata.id("guobiao/fan/seven_shifted_pairs"),
        GuobiaoFanType.ThirteenOrphans to MahjongCraftMetadata.id("guobiao/fan/thirteen_orphans"),
        GuobiaoFanType.AllTerminals to MahjongCraftMetadata.id("guobiao/fan/all_terminals"),
        GuobiaoFanType.LittleFourWinds to MahjongCraftMetadata.id("guobiao/fan/little_four_winds"),
        GuobiaoFanType.LittleThreeDragons to MahjongCraftMetadata.id("guobiao/fan/little_three_dragons"),
        GuobiaoFanType.AllHonors to MahjongCraftMetadata.id("guobiao/fan/all_honors"),
        GuobiaoFanType.FourConcealedPungs to MahjongCraftMetadata.id("guobiao/fan/four_concealed_pungs"),
        GuobiaoFanType.PureTerminalChows to MahjongCraftMetadata.id("guobiao/fan/pure_terminal_chows"),
        GuobiaoFanType.QuadrupleChow to MahjongCraftMetadata.id("guobiao/fan/quadruple_chow"),
        GuobiaoFanType.FourPureShiftedPungs to MahjongCraftMetadata.id("guobiao/fan/four_pure_shifted_pungs"),
        GuobiaoFanType.FourPureShiftedChows to MahjongCraftMetadata.id("guobiao/fan/four_pure_shifted_chows"),
        GuobiaoFanType.ThreeKongs to MahjongCraftMetadata.id("guobiao/fan/three_kongs"),
        GuobiaoFanType.AllTerminalsAndHonors to MahjongCraftMetadata.id("guobiao/fan/all_terminals_and_honors"),
        GuobiaoFanType.SevenPairs to MahjongCraftMetadata.id("guobiao/fan/seven_pairs"),
        GuobiaoFanType.GreaterHonorsAndKnittedTiles to MahjongCraftMetadata.id("guobiao/fan/greater_honors_and_knitted_tiles"),
        GuobiaoFanType.AllEvenPungs to MahjongCraftMetadata.id("guobiao/fan/all_even_pungs"),
        GuobiaoFanType.FullFlush to MahjongCraftMetadata.id("guobiao/fan/full_flush"),
        GuobiaoFanType.PureTripleChow to MahjongCraftMetadata.id("guobiao/fan/pure_triple_chow"),
        GuobiaoFanType.PureShiftedPungs to MahjongCraftMetadata.id("guobiao/fan/pure_shifted_pungs"),
        GuobiaoFanType.UpperTiles to MahjongCraftMetadata.id("guobiao/fan/upper_tiles"),
        GuobiaoFanType.MiddleTiles to MahjongCraftMetadata.id("guobiao/fan/middle_tiles"),
        GuobiaoFanType.LowerTiles to MahjongCraftMetadata.id("guobiao/fan/lower_tiles"),
        GuobiaoFanType.PureStraight to MahjongCraftMetadata.id("guobiao/fan/pure_straight"),
        GuobiaoFanType.ThreeSuitedTerminalChows to MahjongCraftMetadata.id("guobiao/fan/three_suited_terminal_chows"),
        GuobiaoFanType.PureShiftedChows to MahjongCraftMetadata.id("guobiao/fan/pure_shifted_chows"),
        GuobiaoFanType.AllFives to MahjongCraftMetadata.id("guobiao/fan/all_fives"),
        GuobiaoFanType.TriplePung to MahjongCraftMetadata.id("guobiao/fan/triple_pung"),
        GuobiaoFanType.ThreeConcealedPungs to MahjongCraftMetadata.id("guobiao/fan/three_concealed_pungs"),
        GuobiaoFanType.LesserHonorsAndKnittedTiles to MahjongCraftMetadata.id("guobiao/fan/lesser_honors_and_knitted_tiles"),
        GuobiaoFanType.KnittedStraight to MahjongCraftMetadata.id("guobiao/fan/knitted_straight"),
        GuobiaoFanType.UpperFour to MahjongCraftMetadata.id("guobiao/fan/upper_four"),
        GuobiaoFanType.LowerFour to MahjongCraftMetadata.id("guobiao/fan/lower_four"),
        GuobiaoFanType.BigThreeWinds to MahjongCraftMetadata.id("guobiao/fan/big_three_winds"),
        GuobiaoFanType.MixedStraight to MahjongCraftMetadata.id("guobiao/fan/mixed_straight"),
        GuobiaoFanType.ReversibleTiles to MahjongCraftMetadata.id("guobiao/fan/reversible_tiles"),
        GuobiaoFanType.MixedTripleChow to MahjongCraftMetadata.id("guobiao/fan/mixed_triple_chow"),
        GuobiaoFanType.MixedShiftedPungs to MahjongCraftMetadata.id("guobiao/fan/mixed_shifted_pungs"),
        GuobiaoFanType.ChickenHand to MahjongCraftMetadata.id("guobiao/fan/chicken_hand"),
        GuobiaoFanType.LastTileDraw to MahjongCraftMetadata.id("guobiao/fan/last_tile_draw"),
        GuobiaoFanType.LastTileClaim to MahjongCraftMetadata.id("guobiao/fan/last_tile_claim"),
        GuobiaoFanType.OutWithReplacementTile to MahjongCraftMetadata.id("guobiao/fan/out_with_replacement_tile"),
        GuobiaoFanType.RobbingTheKong to MahjongCraftMetadata.id("guobiao/fan/robbing_the_kong"),
        GuobiaoFanType.AllPungs to MahjongCraftMetadata.id("guobiao/fan/all_pungs"),
        GuobiaoFanType.HalfFlush to MahjongCraftMetadata.id("guobiao/fan/half_flush"),
        GuobiaoFanType.MixedShiftedChows to MahjongCraftMetadata.id("guobiao/fan/mixed_shifted_chows"),
        GuobiaoFanType.AllTypes to MahjongCraftMetadata.id("guobiao/fan/all_types"),
        GuobiaoFanType.MeldedHand to MahjongCraftMetadata.id("guobiao/fan/melded_hand"),
        GuobiaoFanType.TwoConcealedKongs to MahjongCraftMetadata.id("guobiao/fan/two_concealed_kongs"),
        GuobiaoFanType.TwoDragonPungs to MahjongCraftMetadata.id("guobiao/fan/two_dragon_pungs"),
        GuobiaoFanType.MeldedAndConcealedKongs to MahjongCraftMetadata.id("guobiao/fan/melded_and_concealed_kongs"),
        GuobiaoFanType.OutsideHand to MahjongCraftMetadata.id("guobiao/fan/outside_hand"),
        GuobiaoFanType.FullyConcealedHand to MahjongCraftMetadata.id("guobiao/fan/fully_concealed_hand"),
        GuobiaoFanType.TwoMeldedKongs to MahjongCraftMetadata.id("guobiao/fan/two_melded_kongs"),
        GuobiaoFanType.LastTile to MahjongCraftMetadata.id("guobiao/fan/last_tile"),
        GuobiaoFanType.DragonPung to MahjongCraftMetadata.id("guobiao/fan/dragon_pung"),
        GuobiaoFanType.PrevalentWind to MahjongCraftMetadata.id("guobiao/fan/prevalent_wind"),
        GuobiaoFanType.SeatWind to MahjongCraftMetadata.id("guobiao/fan/seat_wind"),
        GuobiaoFanType.ConcealedHand to MahjongCraftMetadata.id("guobiao/fan/concealed_hand"),
        GuobiaoFanType.AllChows to MahjongCraftMetadata.id("guobiao/fan/all_chows"),
        GuobiaoFanType.TileHog to MahjongCraftMetadata.id("guobiao/fan/tile_hog"),
        GuobiaoFanType.DoublePung to MahjongCraftMetadata.id("guobiao/fan/double_pung"),
        GuobiaoFanType.TwoConcealedPungs to MahjongCraftMetadata.id("guobiao/fan/two_concealed_pungs"),
        GuobiaoFanType.ConcealedKong to MahjongCraftMetadata.id("guobiao/fan/concealed_kong"),
        GuobiaoFanType.AllSimples to MahjongCraftMetadata.id("guobiao/fan/all_simples"),
        GuobiaoFanType.PureDoubleChow to MahjongCraftMetadata.id("guobiao/fan/pure_double_chow"),
        GuobiaoFanType.MixedDoubleChow to MahjongCraftMetadata.id("guobiao/fan/mixed_double_chow"),
        GuobiaoFanType.ShortStraight to MahjongCraftMetadata.id("guobiao/fan/short_straight"),
        GuobiaoFanType.TwoTerminalChows to MahjongCraftMetadata.id("guobiao/fan/two_terminal_chows"),
        GuobiaoFanType.PungOfTerminalsOrHonors to MahjongCraftMetadata.id("guobiao/fan/pung_of_terminals_or_honors"),
        GuobiaoFanType.MeldedKong to MahjongCraftMetadata.id("guobiao/fan/melded_kong"),
        GuobiaoFanType.OneVoidedSuit to MahjongCraftMetadata.id("guobiao/fan/one_voided_suit"),
        GuobiaoFanType.NoHonors to MahjongCraftMetadata.id("guobiao/fan/no_honors"),
        GuobiaoFanType.EdgeWait to MahjongCraftMetadata.id("guobiao/fan/edge_wait"),
        GuobiaoFanType.ClosedWait to MahjongCraftMetadata.id("guobiao/fan/closed_wait"),
        GuobiaoFanType.SingleWait to MahjongCraftMetadata.id("guobiao/fan/single_wait"),
        GuobiaoFanType.SelfDrawn to MahjongCraftMetadata.id("guobiao/fan/self_drawn"),
        GuobiaoFanType.FlowerTile to MahjongCraftMetadata.id("guobiao/fan/flower_tile"),
    )

    /** 由條目 ID 反查番種。 */
    private val FAN_BY_ID: Map<String, GuobiaoFanType> = FAN_IDS.entries.associate { (type, id) -> id to type }

    /**
     * 取得番種的條目 ID。
     *
     * @param type 番種。
     * @return 番種的 namespaced 條目 ID。
     */
    fun fan(type: GuobiaoFanType): String = FAN_IDS.getValue(type)

    /**
     * 由條目 ID 取得番種。
     *
     * @param id 條目 ID。
     * @return 對應的番種。不是番種的條目時為 null。
     */
    fun fanType(id: String): GuobiaoFanType? = FAN_BY_ID[id]
}
