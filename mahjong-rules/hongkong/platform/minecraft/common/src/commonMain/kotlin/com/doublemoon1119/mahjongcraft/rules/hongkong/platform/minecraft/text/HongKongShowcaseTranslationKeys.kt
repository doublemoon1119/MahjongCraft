package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.text

/** 香港麻將例牌展示標題的 translation key，放在 `mahjongcraft.hongkong.showcase.` 底下。 */
object HongKongShowcaseTranslationKeys {
    /** 大四喜的展示標題。 */
    const val BIG_FOUR_WINDS: String = "mahjongcraft.hongkong.showcase.big_four_winds"

    /** 小四喜的展示標題。 */
    const val SMALL_FOUR_WINDS: String = "mahjongcraft.hongkong.showcase.small_four_winds"

    /** 全番子的展示標題。 */
    const val ALL_HONORS: String = "mahjongcraft.hongkong.showcase.all_honors"

    /** 清么九的展示標題。 */
    const val ALL_TERMINALS: String = "mahjongcraft.hongkong.showcase.all_terminals"

    /** 坎坎糊的展示標題。 */
    const val FOUR_CONCEALED_TRIPLETS: String = "mahjongcraft.hongkong.showcase.four_concealed_triplets"

    /** 十八羅漢的展示標題。 */
    const val FOUR_KONGS: String = "mahjongcraft.hongkong.showcase.four_kongs"

    /** 天糊的展示標題。 */
    const val HEAVENLY_HAND: String = "mahjongcraft.hongkong.showcase.heavenly_hand"

    /** 地糊的展示標題。 */
    const val EARTHLY_HAND: String = "mahjongcraft.hongkong.showcase.earthly_hand"

    /** 十三么的展示標題。 */
    const val THIRTEEN_ORPHANS: String = "mahjongcraft.hongkong.showcase.thirteen_orphans"

    /** 槓上槓自摸的展示標題。 */
    const val CONSECUTIVE_KONG_WIN: String = "mahjongcraft.hongkong.showcase.consecutive_kong_win"

    /** 九子連環的展示標題。 */
    const val NINE_GATES: String = "mahjongcraft.hongkong.showcase.nine_gates"

    /** 大花糊的展示標題。 */
    const val BIG_FLOWER_WIN: String = "mahjongcraft.hongkong.showcase.big_flower_win"

    /** Minecraft 語系資源必須提供的全部香港麻將展示標題 key。 */
    val ALL: Set<String> = setOf(
        BIG_FOUR_WINDS,
        SMALL_FOUR_WINDS,
        ALL_HONORS,
        ALL_TERMINALS,
        FOUR_CONCEALED_TRIPLETS,
        FOUR_KONGS,
        HEAVENLY_HAND,
        EARTHLY_HAND,
        THIRTEEN_ORPHANS,
        CONSECUTIVE_KONG_WIN,
        NINE_GATES,
        BIG_FLOWER_WIN,
    )
}
