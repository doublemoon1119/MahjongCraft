package com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0

/** 規則名錄條目可共用的分類、牌組標籤與範例小標題翻譯鍵。 */
object RuleCatalogueEntryKeys {
    /** 各規則共用的「基本玩法」分類名稱。 */
    const val CATEGORY_BASICS: String = "mahjongcraft.rule_catalogue.category.basics"

    /** 牌組標籤：自己打過的牌（牌河）。 */
    const val GROUP_DISCARDS: String = "mahjongcraft.rule_catalogue.screen.group.discards"

    /** 牌組標籤：上家打出的牌。 */
    const val GROUP_LEFT_DISCARD: String = "mahjongcraft.rule_catalogue.screen.group.left_discard"

    /** 牌組標籤：別人打出的牌。 */
    const val GROUP_OTHER_DISCARD: String = "mahjongcraft.rule_catalogue.screen.group.other_discard"

    /** 牌組標籤：手上已有的牌。 */
    const val GROUP_IN_HAND: String = "mahjongcraft.rule_catalogue.screen.group.in_hand"

    /** 牌組標籤：吃完之後不能馬上打出的牌。 */
    const val GROUP_NO_DISCARD_AFTER_CHI: String = "mahjongcraft.rule_catalogue.screen.group.no_discard_after_chi"

    /** 牌組標籤：碰完之後不能馬上打出的牌。 */
    const val GROUP_NO_DISCARD_AFTER_PON: String = "mahjongcraft.rule_catalogue.screen.group.no_discard_after_pon"

    /** 範例小標題：吃。 */
    const val EXAMPLE_CHI: String = "mahjongcraft.rule_catalogue.screen.example.chi"

    /** 範例小標題：碰。 */
    const val EXAMPLE_PON: String = "mahjongcraft.rule_catalogue.screen.example.pon"

    /** 這裡所有的翻譯鍵。平台語系資源必須提供。 */
    val ALL: Set<String> = setOf(
        CATEGORY_BASICS, GROUP_DISCARDS, GROUP_LEFT_DISCARD, GROUP_OTHER_DISCARD, GROUP_IN_HAND,
        GROUP_NO_DISCARD_AFTER_CHI, GROUP_NO_DISCARD_AFTER_PON, EXAMPLE_CHI, EXAMPLE_PON,
    )
}
