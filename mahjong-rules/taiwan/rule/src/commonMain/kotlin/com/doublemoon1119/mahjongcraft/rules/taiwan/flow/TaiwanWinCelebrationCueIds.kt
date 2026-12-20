package com.doublemoon1119.mahjongcraft.rules.taiwan.flow

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tai.TaiwanTaiType

/** 內建台灣麻將大牌的胡牌展示理由 ID，包含一般和牌的大牌台種與花胡。逐一明列，不由 [TaiwanTaiType] 的名稱推導。 */
object TaiwanWinCelebrationCueIds {
    /** 有展示的台種與展示理由 ID，依展示優先序由高到低排列。 */
    private val BIG_HAND_CUE_IDS: Map<TaiwanTaiType, String> = linkedMapOf(
        TaiwanTaiType.HeavenlyWin to MahjongCraftMetadata.id("taiwan/big_hand/heavenly_win"),
        TaiwanTaiType.EarthlyWin to MahjongCraftMetadata.id("taiwan/big_hand/earthly_win"),
        TaiwanTaiType.HumanWin to MahjongCraftMetadata.id("taiwan/big_hand/human_win"),
        TaiwanTaiType.BigWinds to MahjongCraftMetadata.id("taiwan/big_hand/big_winds"),
        TaiwanTaiType.AllHonors to MahjongCraftMetadata.id("taiwan/big_hand/all_honors"),
        TaiwanTaiType.EightFlowers to MahjongCraftMetadata.id("taiwan/big_hand/eight_flowers"),
        TaiwanTaiType.SevenFlowers to MahjongCraftMetadata.id("taiwan/big_hand/seven_flowers"),
        TaiwanTaiType.BigDragons to MahjongCraftMetadata.id("taiwan/big_hand/big_dragons"),
        TaiwanTaiType.LittleWinds to MahjongCraftMetadata.id("taiwan/big_hand/little_winds"),
        TaiwanTaiType.FullFlush to MahjongCraftMetadata.id("taiwan/big_hand/full_flush"),
        TaiwanTaiType.FiveConcealedTriplets to MahjongCraftMetadata.id("taiwan/big_hand/five_concealed_triplets"),
    )

    /** 有展示的台種，依展示優先序由高到低排列。 */
    val bigHandTypes: List<TaiwanTaiType> get() = BIG_HAND_CUE_IDS.keys.toList()

    /**
     * 取得台種的展示理由 ID。
     *
     * @param type 有展示的台種。
     * @return 展示理由 ID。
     */
    fun bigHand(type: TaiwanTaiType): String = BIG_HAND_CUE_IDS.getValue(type)
}
