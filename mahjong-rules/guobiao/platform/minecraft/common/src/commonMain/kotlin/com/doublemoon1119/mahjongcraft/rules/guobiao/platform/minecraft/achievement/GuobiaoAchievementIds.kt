package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.achievement

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType

/** 內建國標麻將專屬的成果 ID。 */
object GuobiaoAchievementIds {
    /** 完成一場國標麻將。 */
    val MATCH_COMPLETED: String = MahjongCraftMetadata.id("guobiao/match_completed")

    /** 大四喜。 */
    val BIG_FOUR_WINDS: String = MahjongCraftMetadata.id("guobiao/big_four_winds")

    /** 大三元。 */
    val BIG_THREE_DRAGONS: String = MahjongCraftMetadata.id("guobiao/big_three_dragons")

    /** 綠一色。 */
    val ALL_GREEN: String = MahjongCraftMetadata.id("guobiao/all_green")

    /** 九蓮寶燈。 */
    val NINE_GATES: String = MahjongCraftMetadata.id("guobiao/nine_gates")

    /** 四槓。 */
    val FOUR_KONGS: String = MahjongCraftMetadata.id("guobiao/four_kongs")

    /** 連七對。 */
    val SEVEN_SHIFTED_PAIRS: String = MahjongCraftMetadata.id("guobiao/seven_shifted_pairs")

    /** 十三么。 */
    val THIRTEEN_ORPHANS: String = MahjongCraftMetadata.id("guobiao/thirteen_orphans")

    /** 清一色。 */
    val FULL_FLUSH: String = MahjongCraftMetadata.id("guobiao/full_flush")

    /** 七星不靠。 */
    val GREATER_HONORS_AND_KNITTED_TILES: String = MahjongCraftMetadata.id("guobiao/greater_honors_and_knitted_tiles")

    /** 組合龍。 */
    val KNITTED_STRAIGHT: String = MahjongCraftMetadata.id("guobiao/knitted_straight")

    /** 無番和。 */
    val CHICKEN_HAND: String = MahjongCraftMetadata.id("guobiao/chicken_hand")

    /** 和牌結算番種與對應成果。 */
    private val fanAchievements: Map<GuobiaoFanType, String> = mapOf(
        GuobiaoFanType.BigFourWinds to BIG_FOUR_WINDS,
        GuobiaoFanType.BigThreeDragons to BIG_THREE_DRAGONS,
        GuobiaoFanType.AllGreen to ALL_GREEN,
        GuobiaoFanType.NineGates to NINE_GATES,
        GuobiaoFanType.FourKongs to FOUR_KONGS,
        GuobiaoFanType.SevenShiftedPairs to SEVEN_SHIFTED_PAIRS,
        GuobiaoFanType.ThirteenOrphans to THIRTEEN_ORPHANS,
        GuobiaoFanType.FullFlush to FULL_FLUSH,
        GuobiaoFanType.GreaterHonorsAndKnittedTiles to GREATER_HONORS_AND_KNITTED_TILES,
        GuobiaoFanType.KnittedStraight to KNITTED_STRAIGHT,
        GuobiaoFanType.ChickenHand to CHICKEN_HAND,
    )

    /**
     * 查詢番種對應的成果。
     *
     * @param type 番種。
     * @return 成果 ID。沒有專屬成果時為 null。
     */
    fun forFan(type: GuobiaoFanType): String? = fanAchievements[type]
}
