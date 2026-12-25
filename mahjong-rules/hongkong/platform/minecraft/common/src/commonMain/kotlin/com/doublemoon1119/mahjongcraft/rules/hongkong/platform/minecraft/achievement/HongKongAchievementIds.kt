package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.achievement

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType

/** 內建香港麻將專屬的成果 ID。 */
object HongKongAchievementIds {
    /** 完成一場香港麻將。 */
    val MATCH_COMPLETED: String = MahjongCraftMetadata.id("hongkong/match_completed")

    /** 大四喜。 */
    val BIG_FOUR_WINDS: String = MahjongCraftMetadata.id("hongkong/big_four_winds")

    /** 全番子。 */
    val ALL_HONORS: String = MahjongCraftMetadata.id("hongkong/all_honors")

    /** 清么九。 */
    val ALL_TERMINALS: String = MahjongCraftMetadata.id("hongkong/all_terminals")

    /** 坎坎糊。 */
    val FOUR_CONCEALED_TRIPLETS: String = MahjongCraftMetadata.id("hongkong/four_concealed_triplets")

    /** 十八羅漢。 */
    val FOUR_KONGS: String = MahjongCraftMetadata.id("hongkong/four_kongs")

    /** 十三么。 */
    val THIRTEEN_ORPHANS: String = MahjongCraftMetadata.id("hongkong/thirteen_orphans")

    /** 九子連環。 */
    val NINE_GATES: String = MahjongCraftMetadata.id("hongkong/nine_gates")

    /** 大花糊。 */
    val BIG_FLOWER_WIN: String = MahjongCraftMetadata.id("hongkong/big_flower_win")

    /** 清一色。 */
    val FULL_FLUSH: String = MahjongCraftMetadata.id("hongkong/full_flush")

    /** 大三元。 */
    val BIG_THREE_DRAGONS: String = MahjongCraftMetadata.id("hongkong/big_three_dragons")

    /** 小花糊。 */
    val SMALL_FLOWER_WIN: String = MahjongCraftMetadata.id("hongkong/small_flower_win")

    /** 食糊結算番種與對應成果。 */
    private val fanAchievements: Map<HongKongFanType, String> = mapOf(
        HongKongFanType.BigFourWinds to BIG_FOUR_WINDS,
        HongKongFanType.AllHonors to ALL_HONORS,
        HongKongFanType.AllTerminals to ALL_TERMINALS,
        HongKongFanType.FourConcealedTriplets to FOUR_CONCEALED_TRIPLETS,
        HongKongFanType.FourKongs to FOUR_KONGS,
        HongKongFanType.ThirteenOrphans to THIRTEEN_ORPHANS,
        HongKongFanType.NineGates to NINE_GATES,
        HongKongFanType.BigFlowerWin to BIG_FLOWER_WIN,
        HongKongFanType.FullFlush to FULL_FLUSH,
        HongKongFanType.BigThreeDragons to BIG_THREE_DRAGONS,
        HongKongFanType.SmallFlowerWin to SMALL_FLOWER_WIN,
    )

    /**
     * 查詢番種對應的成果。
     *
     * @param type 番種。
     * @return 成果 ID。沒有專屬成果時為 null。
     */
    fun forFan(type: HongKongFanType): String? = fanAchievements[type]
}
