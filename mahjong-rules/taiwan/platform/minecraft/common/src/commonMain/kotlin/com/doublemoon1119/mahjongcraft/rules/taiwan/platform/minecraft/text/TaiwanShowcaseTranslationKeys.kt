package com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.text

/** 台灣麻將大牌 showcase 標題的 translation key 單一來源，放在 `mahjongcraft.taiwan.showcase.` 底下。 */
object TaiwanShowcaseTranslationKeys {
    const val HEAVENLY_WIN: String = "mahjongcraft.taiwan.showcase.heavenly_win"
    const val EARTHLY_WIN: String = "mahjongcraft.taiwan.showcase.earthly_win"
    const val HUMAN_WIN: String = "mahjongcraft.taiwan.showcase.human_win"
    const val BIG_WINDS: String = "mahjongcraft.taiwan.showcase.big_winds"
    const val ALL_HONORS: String = "mahjongcraft.taiwan.showcase.all_honors"
    const val EIGHT_FLOWERS: String = "mahjongcraft.taiwan.showcase.eight_flowers"
    const val SEVEN_FLOWERS: String = "mahjongcraft.taiwan.showcase.seven_flowers"
    const val BIG_DRAGONS: String = "mahjongcraft.taiwan.showcase.big_dragons"
    const val LITTLE_WINDS: String = "mahjongcraft.taiwan.showcase.little_winds"
    const val FULL_FLUSH: String = "mahjongcraft.taiwan.showcase.full_flush"
    const val FIVE_CONCEALED_TRIPLETS: String = "mahjongcraft.taiwan.showcase.five_concealed_triplets"

    /** Minecraft 語系資源必須提供的全部台灣麻將 showcase key。 */
    val ALL: Set<String> = setOf(
        HEAVENLY_WIN,
        EARTHLY_WIN,
        HUMAN_WIN,
        BIG_WINDS,
        ALL_HONORS,
        EIGHT_FLOWERS,
        SEVEN_FLOWERS,
        BIG_DRAGONS,
        LITTLE_WINDS,
        FULL_FLUSH,
        FIVE_CONCEALED_TRIPLETS,
    )
}
