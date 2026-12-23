package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan

/**
 * 移除因其他番種成立而不再另計的番種。
 *
 * @param fans 成立的番種，重複成立時重複列出。
 * @return 可以同時計入的番種。
 */
internal fun withoutExcludedFans(fans: List<GuobiaoFanType>): List<GuobiaoFanType> {
    val excluded = fans.flatMap { EXCLUDED_FANS[it].orEmpty() }.toSet()
    return fans.filterNot { it in excluded }
}

/**
 * 各番種成立時不再另計的番種。
 *
 * 不求人、么九刻、箭刻，以及同類中只取一個的番種由各自的判定處理，不列在這裡。
 */
private val EXCLUDED_FANS: Map<GuobiaoFanType, Set<GuobiaoFanType>> = mapOf(
    GuobiaoFanType.BigFourWinds to setOf(GuobiaoFanType.BigThreeWinds, GuobiaoFanType.AllPungs, GuobiaoFanType.PrevalentWind, GuobiaoFanType.SeatWind),
    GuobiaoFanType.AllGreen to setOf(GuobiaoFanType.HalfFlush),
    GuobiaoFanType.NineGates to setOf(GuobiaoFanType.FullFlush, GuobiaoFanType.NoHonors),
    GuobiaoFanType.FourKongs to setOf(GuobiaoFanType.AllPungs, GuobiaoFanType.SingleWait),
    GuobiaoFanType.SevenShiftedPairs to setOf(GuobiaoFanType.SevenPairs, GuobiaoFanType.FullFlush, GuobiaoFanType.NoHonors),
    GuobiaoFanType.AllTerminals to setOf(GuobiaoFanType.AllPungs, GuobiaoFanType.OutsideHand, GuobiaoFanType.DoublePung, GuobiaoFanType.NoHonors),
    GuobiaoFanType.LittleFourWinds to setOf(GuobiaoFanType.BigThreeWinds),
    GuobiaoFanType.AllHonors to setOf(GuobiaoFanType.AllPungs, GuobiaoFanType.OutsideHand),
    GuobiaoFanType.FourConcealedPungs to setOf(GuobiaoFanType.AllPungs),
    GuobiaoFanType.PureTerminalChows to setOf(GuobiaoFanType.FullFlush, GuobiaoFanType.AllChows, GuobiaoFanType.NoHonors),
    GuobiaoFanType.QuadrupleChow to setOf(GuobiaoFanType.TileHog),
    GuobiaoFanType.FourPureShiftedPungs to setOf(GuobiaoFanType.AllPungs),
    GuobiaoFanType.AllTerminalsAndHonors to setOf(GuobiaoFanType.AllPungs, GuobiaoFanType.OutsideHand),
    GuobiaoFanType.AllEvenPungs to setOf(GuobiaoFanType.AllPungs, GuobiaoFanType.AllSimples, GuobiaoFanType.NoHonors),
    GuobiaoFanType.FullFlush to setOf(GuobiaoFanType.NoHonors),
    GuobiaoFanType.UpperTiles to setOf(GuobiaoFanType.UpperFour, GuobiaoFanType.NoHonors),
    GuobiaoFanType.MiddleTiles to setOf(GuobiaoFanType.AllSimples, GuobiaoFanType.NoHonors),
    GuobiaoFanType.LowerTiles to setOf(GuobiaoFanType.LowerFour, GuobiaoFanType.NoHonors),
    GuobiaoFanType.ThreeSuitedTerminalChows to setOf(GuobiaoFanType.AllChows, GuobiaoFanType.NoHonors),
    GuobiaoFanType.AllFives to setOf(GuobiaoFanType.AllSimples, GuobiaoFanType.NoHonors),
    GuobiaoFanType.UpperFour to setOf(GuobiaoFanType.NoHonors),
    GuobiaoFanType.LowerFour to setOf(GuobiaoFanType.NoHonors),
    GuobiaoFanType.ReversibleTiles to setOf(GuobiaoFanType.OneVoidedSuit),
    GuobiaoFanType.LastTileDraw to setOf(GuobiaoFanType.SelfDrawn),
    GuobiaoFanType.OutWithReplacementTile to setOf(GuobiaoFanType.SelfDrawn),
    GuobiaoFanType.RobbingTheKong to setOf(GuobiaoFanType.LastTile),
    GuobiaoFanType.MeldedHand to setOf(GuobiaoFanType.SingleWait),
    GuobiaoFanType.TwoConcealedKongs to setOf(GuobiaoFanType.TwoConcealedPungs),
    GuobiaoFanType.AllChows to setOf(GuobiaoFanType.NoHonors),
    GuobiaoFanType.AllSimples to setOf(GuobiaoFanType.NoHonors),
)
