package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft

/** 國標麻將宣告語音的 Minecraft sound ID。 */
object GuobiaoGameActionVoiceSoundIds {
    /** 吃牌語音。 */
    const val CHI: String = "mahjongcraft:voice.guobiao.chi"

    /** 碰牌語音。 */
    const val PON: String = "mahjongcraft:voice.guobiao.pon"

    /** 槓牌語音。 */
    const val KAN: String = "mahjongcraft:voice.guobiao.kan"

    /** 和別人打出的牌的語音。 */
    const val HU: String = "mahjongcraft:voice.guobiao.hu"

    /** 自摸語音。 */
    const val TSUMO: String = "mahjongcraft:voice.guobiao.tsumo"

    /** 補花語音。 */
    const val FLOWER: String = "mahjongcraft:voice.guobiao.flower"

    /** 全部國標麻將宣告語音 ID。 */
    val ALL: List<String> = listOf(CHI, PON, KAN, HU, TSUMO, FLOWER)
}
