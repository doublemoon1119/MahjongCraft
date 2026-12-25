package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft

/** 香港麻將房間設定欄位與選項的完整 ID。選項放在所屬欄位的路徑底下。 */
object HongKongGameConfigIds {
    /** 局數欄位。 */
    const val GAME_LENGTH: String = "mahjongcraft:hongkong/config/game_length"

    /** 打 1 局的選項。 */
    const val GAME_LENGTH_1: String = "mahjongcraft:hongkong/config/game_length/1"

    /** 打 4 局的選項。 */
    const val GAME_LENGTH_4: String = "mahjongcraft:hongkong/config/game_length/4"

    /** 打 8 局的選項。 */
    const val GAME_LENGTH_8: String = "mahjongcraft:hongkong/config/game_length/8"

    /** 打 16 局的選項。 */
    const val GAME_LENGTH_16: String = "mahjongcraft:hongkong/config/game_length/16"

    /** 起糊番數欄位。 */
    const val MINIMUM_FAN: String = "mahjongcraft:hongkong/config/minimum_fan"

    /** 使用花牌欄位。 */
    const val USE_FLOWER_TILES: String = "mahjongcraft:hongkong/config/use_flower_tiles"

    /** 多人食糊欄位。 */
    const val MULTIPLE_WINNERS: String = "mahjongcraft:hongkong/config/multiple_winners"

    /** 包牌欄位。 */
    const val LIABILITY: String = "mahjongcraft:hongkong/config/liability"

    /** 連莊欄位。 */
    const val DEALER_REPEATS: String = "mahjongcraft:hongkong/config/dealer_repeats"

    /** 出銃付法欄位。 */
    const val DISCARD_PAYMENT: String = "mahjongcraft:hongkong/config/discard_payment"

    /** 全銃的選項。 */
    const val DISCARD_PAYMENT_DISCARDER_ONLY: String = "mahjongcraft:hongkong/config/discard_payment/discarder_only"

    /** 半銃的選項。 */
    const val DISCARD_PAYMENT_SHARED: String = "mahjongcraft:hongkong/config/discard_payment/shared"

    /** 番數倍率欄位。 */
    const val POINT_SCALE: String = "mahjongcraft:hongkong/config/point_scale"

    /** 半辣上的選項。 */
    const val POINT_SCALE_HALF_SPICY: String = "mahjongcraft:hongkong/config/point_scale/half_spicy"

    /** 辣辣上的選項。 */
    const val POINT_SCALE_FULL_SPICY: String = "mahjongcraft:hongkong/config/point_scale/full_spicy"
}
