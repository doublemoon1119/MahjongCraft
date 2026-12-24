package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.text

/** 國標麻將大牌展示標題的 translation key，放在 `mahjongcraft.guobiao.showcase.` 底下。 */
object GuobiaoShowcaseTranslationKeys {
    /** 大四喜的展示標題。 */
    const val BIG_FOUR_WINDS: String = "mahjongcraft.guobiao.showcase.big_four_winds"

    /** 大三元的展示標題。 */
    const val BIG_THREE_DRAGONS: String = "mahjongcraft.guobiao.showcase.big_three_dragons"

    /** 綠一色的展示標題。 */
    const val ALL_GREEN: String = "mahjongcraft.guobiao.showcase.all_green"

    /** 九蓮寶燈的展示標題。 */
    const val NINE_GATES: String = "mahjongcraft.guobiao.showcase.nine_gates"

    /** 四槓的展示標題。 */
    const val FOUR_KONGS: String = "mahjongcraft.guobiao.showcase.four_kongs"

    /** 連七對的展示標題。 */
    const val SEVEN_SHIFTED_PAIRS: String = "mahjongcraft.guobiao.showcase.seven_shifted_pairs"

    /** 十三么的展示標題。 */
    const val THIRTEEN_ORPHANS: String = "mahjongcraft.guobiao.showcase.thirteen_orphans"

    /** 清么九的展示標題。 */
    const val ALL_TERMINALS: String = "mahjongcraft.guobiao.showcase.all_terminals"

    /** 小四喜的展示標題。 */
    const val LITTLE_FOUR_WINDS: String = "mahjongcraft.guobiao.showcase.little_four_winds"

    /** 小三元的展示標題。 */
    const val LITTLE_THREE_DRAGONS: String = "mahjongcraft.guobiao.showcase.little_three_dragons"

    /** 字一色的展示標題。 */
    const val ALL_HONORS: String = "mahjongcraft.guobiao.showcase.all_honors"

    /** 四暗刻的展示標題。 */
    const val FOUR_CONCEALED_PUNGS: String = "mahjongcraft.guobiao.showcase.four_concealed_pungs"

    /** 一色雙龍會的展示標題。 */
    const val PURE_TERMINAL_CHOWS: String = "mahjongcraft.guobiao.showcase.pure_terminal_chows"

    /** Minecraft 語系資源必須提供的全部國標麻將展示標題 key。 */
    val ALL: Set<String> = setOf(
        BIG_FOUR_WINDS,
        BIG_THREE_DRAGONS,
        ALL_GREEN,
        NINE_GATES,
        FOUR_KONGS,
        SEVEN_SHIFTED_PAIRS,
        THIRTEEN_ORPHANS,
        ALL_TERMINALS,
        LITTLE_FOUR_WINDS,
        LITTLE_THREE_DRAGONS,
        ALL_HONORS,
        FOUR_CONCEALED_PUNGS,
        PURE_TERMINAL_CHOWS,
    )
}
