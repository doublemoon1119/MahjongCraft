package com.doublemoon1119.mahjongcraft.rules.hongkong.flow

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongHandValueResult

/** 香港麻將例牌的食糊展示理由 ID。逐一明列，不由 [HongKongFanType] 的名稱推導。 */
object HongKongWinCelebrationCueIds {
    /** 例牌與展示理由 ID，依展示優先序由高到低排列。 */
    private val LIMIT_HAND_CUE_IDS: Map<HongKongFanType, String> = linkedMapOf(
        HongKongFanType.BigFourWinds to MahjongCraftMetadata.id("hongkong/limit_hand/big_four_winds"),
        HongKongFanType.SmallFourWinds to MahjongCraftMetadata.id("hongkong/limit_hand/small_four_winds"),
        HongKongFanType.AllHonors to MahjongCraftMetadata.id("hongkong/limit_hand/all_honors"),
        HongKongFanType.AllTerminals to MahjongCraftMetadata.id("hongkong/limit_hand/all_terminals"),
        HongKongFanType.FourConcealedTriplets to MahjongCraftMetadata.id("hongkong/limit_hand/four_concealed_triplets"),
        HongKongFanType.FourKongs to MahjongCraftMetadata.id("hongkong/limit_hand/four_kongs"),
        HongKongFanType.HeavenlyHand to MahjongCraftMetadata.id("hongkong/limit_hand/heavenly_hand"),
        HongKongFanType.EarthlyHand to MahjongCraftMetadata.id("hongkong/limit_hand/earthly_hand"),
        HongKongFanType.ThirteenOrphans to MahjongCraftMetadata.id("hongkong/limit_hand/thirteen_orphans"),
        HongKongFanType.ConsecutiveKongWin to MahjongCraftMetadata.id("hongkong/limit_hand/consecutive_kong_win"),
        HongKongFanType.NineGates to MahjongCraftMetadata.id("hongkong/limit_hand/nine_gates"),
        HongKongFanType.BigFlowerWin to MahjongCraftMetadata.id("hongkong/limit_hand/big_flower_win"),
    )

    /** 有展示的番種，依展示優先序由高到低排列。 */
    val limitHandTypes: List<HongKongFanType> get() = LIMIT_HAND_CUE_IDS.keys.toList()

    /**
     * 取得例牌的展示理由 ID。
     *
     * @param type 例牌番種，見 [limitHandTypes]。
     * @return 展示理由 ID。
     * @throws NoSuchElementException [type] 不是例牌時拋出。
     */
    fun limitHand(type: HongKongFanType): String = LIMIT_HAND_CUE_IDS.getValue(type)

    /**
     * 列出計番結果中所有例牌的展示理由 ID。
     *
     * @param value 計番結果。
     * @return 依優先序排列的展示理由 ID。沒有例牌時為空清單。
     */
    fun cuesOf(value: HongKongHandValueResult): List<String> {
        val types = value.fanResults.map { it.type }.toSet()
        return LIMIT_HAND_CUE_IDS.filterKeys { it in types }.values.toList()
    }
}
