package com.doublemoon1119.mahjongcraft.rules.guobiao.flow

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType

/** 國標麻將大牌的和牌展示理由 ID，包含全部 88 番與 64 番的番種。逐一明列，不由 [GuobiaoFanType] 的名稱推導。 */
object GuobiaoWinCelebrationCueIds {
    /** 有展示的番種與展示理由 ID，依展示優先序由高到低排列。 */
    private val BIG_HAND_CUE_IDS: Map<GuobiaoFanType, String> = linkedMapOf(
        GuobiaoFanType.BigFourWinds to MahjongCraftMetadata.id("guobiao/big_hand/big_four_winds"),
        GuobiaoFanType.BigThreeDragons to MahjongCraftMetadata.id("guobiao/big_hand/big_three_dragons"),
        GuobiaoFanType.AllGreen to MahjongCraftMetadata.id("guobiao/big_hand/all_green"),
        GuobiaoFanType.NineGates to MahjongCraftMetadata.id("guobiao/big_hand/nine_gates"),
        GuobiaoFanType.FourKongs to MahjongCraftMetadata.id("guobiao/big_hand/four_kongs"),
        GuobiaoFanType.SevenShiftedPairs to MahjongCraftMetadata.id("guobiao/big_hand/seven_shifted_pairs"),
        GuobiaoFanType.ThirteenOrphans to MahjongCraftMetadata.id("guobiao/big_hand/thirteen_orphans"),
        GuobiaoFanType.AllTerminals to MahjongCraftMetadata.id("guobiao/big_hand/all_terminals"),
        GuobiaoFanType.LittleFourWinds to MahjongCraftMetadata.id("guobiao/big_hand/little_four_winds"),
        GuobiaoFanType.LittleThreeDragons to MahjongCraftMetadata.id("guobiao/big_hand/little_three_dragons"),
        GuobiaoFanType.AllHonors to MahjongCraftMetadata.id("guobiao/big_hand/all_honors"),
        GuobiaoFanType.FourConcealedPungs to MahjongCraftMetadata.id("guobiao/big_hand/four_concealed_pungs"),
        GuobiaoFanType.PureTerminalChows to MahjongCraftMetadata.id("guobiao/big_hand/pure_terminal_chows"),
    )

    /** 有展示的番種，依展示優先序由高到低排列。 */
    val bigHandTypes: List<GuobiaoFanType> get() = BIG_HAND_CUE_IDS.keys.toList()

    /**
     * 取得番種的展示理由 ID。
     *
     * @param type 有展示的番種。
     * @return 展示理由 ID。
     */
    fun bigHand(type: GuobiaoFanType): String = BIG_HAND_CUE_IDS.getValue(type)
}
