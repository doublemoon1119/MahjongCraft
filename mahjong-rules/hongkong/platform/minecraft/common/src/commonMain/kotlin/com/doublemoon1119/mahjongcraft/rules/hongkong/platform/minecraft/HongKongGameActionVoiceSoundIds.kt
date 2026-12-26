package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft

/** 香港麻將宣告語音的 Minecraft sound ID。 */
object HongKongGameActionVoiceSoundIds {
    /** 上牌語音。 */
    const val CHI: String = "mahjongcraft:voice.hongkong.chi"

    /** 碰牌語音。 */
    const val PON: String = "mahjongcraft:voice.hongkong.pon"

    /** 槓牌語音。 */
    const val KAN: String = "mahjongcraft:voice.hongkong.kan"

    /** 食別人打出的牌的語音。 */
    const val HU: String = "mahjongcraft:voice.hongkong.hu"

    /** 自摸語音。 */
    const val TSUMO: String = "mahjongcraft:voice.hongkong.tsumo"

    /** 補花語音。 */
    const val FLOWER: String = "mahjongcraft:voice.hongkong.flower"

    /** 全部香港麻將宣告語音 ID。 */
    val ALL: List<String> = listOf(CHI, PON, KAN, HU, TSUMO, FLOWER)
}
