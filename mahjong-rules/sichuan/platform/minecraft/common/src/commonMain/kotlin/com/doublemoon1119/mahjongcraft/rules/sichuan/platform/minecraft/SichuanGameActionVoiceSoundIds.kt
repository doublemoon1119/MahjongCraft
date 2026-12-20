package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft

/** 四川麻將宣告語音的 Minecraft sound ID。 */
object SichuanGameActionVoiceSoundIds {
    /** 碰牌語音。 */
    const val PON: String = "mahjongcraft:voice.sichuan.pon"

    /** 槓牌語音。 */
    const val KAN: String = "mahjongcraft:voice.sichuan.kan"

    /** 胡別人打出的牌的語音。 */
    const val HU: String = "mahjongcraft:voice.sichuan.hu"

    /** 自摸語音。 */
    const val TSUMO: String = "mahjongcraft:voice.sichuan.tsumo"

    /** 全部四川麻將宣告語音 ID。 */
    val ALL: List<String> = listOf(PON, KAN, HU, TSUMO)
}
