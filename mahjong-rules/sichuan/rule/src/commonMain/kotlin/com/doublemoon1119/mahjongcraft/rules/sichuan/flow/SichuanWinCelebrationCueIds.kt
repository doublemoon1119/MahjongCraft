package com.doublemoon1119.mahjongcraft.rules.sichuan.flow

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType

/** 內建四川麻將大牌的胡牌展示理由 ID。逐一明列，不由 [SichuanFanType] 的名稱推導。 */
object SichuanWinCelebrationCueIds {
    /** 有展示的番種與展示理由 ID，依展示優先序由高到低排列。 */
    private val BIG_HAND_CUE_IDS: Map<SichuanFanType, String> = linkedMapOf(
        SichuanFanType.HEAVENLY_WIN to MahjongCraftMetadata.id("sichuan/big_hand/heavenly_win"),
        SichuanFanType.EARTHLY_WIN to MahjongCraftMetadata.id("sichuan/big_hand/earthly_win"),
        SichuanFanType.FULL_FLUSH_SEVEN_PAIRS to MahjongCraftMetadata.id("sichuan/big_hand/full_flush_seven_pairs"),
        SichuanFanType.TWO_FIVE_EIGHT_ALL_PUNGS to MahjongCraftMetadata.id("sichuan/big_hand/two_five_eight_all_pungs"),
    )

    /** 有展示的番種，依展示優先序由高到低排列。 */
    val bigHandTypes: List<SichuanFanType> get() = BIG_HAND_CUE_IDS.keys.toList()

    /**
     * 取得番種的展示理由 ID。
     *
     * @param type 有展示的番種。
     * @return 展示理由 ID。
     */
    fun bigHand(type: SichuanFanType): String = BIG_HAND_CUE_IDS.getValue(type)
}
