package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.achievement

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType

/** 內建四川麻將專屬的成果 ID。 */
object SichuanAchievementIds {
    /** 完成一場四川麻將。 */
    val MATCH_COMPLETED: String = MahjongCraftMetadata.id("sichuan/match_completed")

    /** 清一色，清對與清七對也算。 */
    val FULL_FLUSH: String = MahjongCraftMetadata.id("sichuan/full_flush")

    /** 七對，清七對也算。 */
    val SEVEN_PAIRS: String = MahjongCraftMetadata.id("sichuan/seven_pairs")

    /** 帶么九。 */
    val TERMINALS_IN_ALL_SETS: String = MahjongCraftMetadata.id("sichuan/terminals_in_all_sets")

    /** 將對。 */
    val TWO_FIVE_EIGHT_ALL_PUNGS: String = MahjongCraftMetadata.id("sichuan/two_five_eight_all_pungs")

    /** 清對。 */
    val FULL_FLUSH_ALL_PUNGS: String = MahjongCraftMetadata.id("sichuan/full_flush_all_pungs")

    /** 清七對。 */
    val FULL_FLUSH_SEVEN_PAIRS: String = MahjongCraftMetadata.id("sichuan/full_flush_seven_pairs")

    /** 龍七對：七對或清七對，同時有根。結算不另列番種，顯示為七對與根。 */
    val DRAGON_SEVEN_PAIRS: String = MahjongCraftMetadata.id("sichuan/dragon_seven_pairs")

    /** 天胡。 */
    val HEAVENLY_WIN: String = MahjongCraftMetadata.id("sichuan/heavenly_win")

    /** 地胡。 */
    val EARTHLY_WIN: String = MahjongCraftMetadata.id("sichuan/earthly_win")

    /** 番種與它授予的成果。合成的牌型也授予所含牌型的成果，例如清七對也授予清一色與七對。 */
    private val fanAchievements: Map<SichuanFanType, Set<String>> = mapOf(
        SichuanFanType.FULL_FLUSH to setOf(FULL_FLUSH),
        SichuanFanType.SEVEN_PAIRS to setOf(SEVEN_PAIRS),
        SichuanFanType.TERMINALS_IN_ALL_SETS to setOf(TERMINALS_IN_ALL_SETS),
        SichuanFanType.TWO_FIVE_EIGHT_ALL_PUNGS to setOf(TWO_FIVE_EIGHT_ALL_PUNGS),
        SichuanFanType.FULL_FLUSH_ALL_PUNGS to setOf(FULL_FLUSH_ALL_PUNGS, FULL_FLUSH),
        SichuanFanType.FULL_FLUSH_SEVEN_PAIRS to setOf(FULL_FLUSH_SEVEN_PAIRS, FULL_FLUSH, SEVEN_PAIRS),
        SichuanFanType.HEAVENLY_WIN to setOf(HEAVENLY_WIN),
        SichuanFanType.EARTHLY_WIN to setOf(EARTHLY_WIN),
    )

    /**
     * 查詢一次和牌成立的番種所授予的成果。
     *
     * @param types 這次和牌成立的番種。
     * @return 授予的成果。沒有專屬成果時為空集合。
     */
    fun forFans(types: Set<SichuanFanType>): Set<String> {
        val achievements = types.flatMapTo(linkedSetOf()) { fanAchievements[it].orEmpty() }
        val sevenPairs = SichuanFanType.SEVEN_PAIRS in types || SichuanFanType.FULL_FLUSH_SEVEN_PAIRS in types
        if (sevenPairs && SichuanFanType.ROOT in types) achievements += DRAGON_SEVEN_PAIRS
        return achievements
    }
}
