package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text

/** 四川麻將大牌 showcase 標題的 translation key 單一來源，放在 `mahjongcraft.sichuan.showcase.` 底下。 */
object SichuanShowcaseTranslationKeys {
    const val HEAVENLY_WIN: String = "mahjongcraft.sichuan.showcase.heavenly_win"
    const val EARTHLY_WIN: String = "mahjongcraft.sichuan.showcase.earthly_win"
    const val FULL_FLUSH_SEVEN_PAIRS: String = "mahjongcraft.sichuan.showcase.full_flush_seven_pairs"
    const val TWO_FIVE_EIGHT_ALL_PUNGS: String = "mahjongcraft.sichuan.showcase.two_five_eight_all_pungs"

    /** Minecraft 語系資源必須提供的全部四川麻將 showcase key。 */
    val ALL: Set<String> = setOf(
        HEAVENLY_WIN,
        EARTHLY_WIN,
        FULL_FLUSH_SEVEN_PAIRS,
        TWO_FIVE_EIGHT_ALL_PUNGS,
    )
}
