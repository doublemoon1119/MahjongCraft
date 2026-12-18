package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft

/** 四川麻將房間設定欄位、選項與玩法的完整 ID。選項放在所屬欄位的路徑底下。 */
object SichuanGameConfigIds {
    /** 玩法欄位，只透過選擇玩法改變。 */
    const val VARIANT: String = "mahjongcraft:sichuan/config/variant"

    /** 換三張玩法的欄位值。 */
    const val VARIANT_THREE_TILE_EXCHANGE: String = "mahjongcraft:sichuan/config/variant/three_tile_exchange"

    /** 棄三張玩法的欄位值。 */
    const val VARIANT_DISCARD_THREE: String = "mahjongcraft:sichuan/config/variant/discard_three"

    /** 不換三張玩法的欄位值。 */
    const val VARIANT_NO_EXCHANGE: String = "mahjongcraft:sichuan/config/variant/no_exchange"

    /** 換三張玩法，也是標準玩法。 */
    const val THREE_TILE_EXCHANGE_VARIANT: String = "mahjongcraft:sichuan/config/three_tile_exchange_variant"

    /** 棄三張玩法。 */
    const val DISCARD_THREE_VARIANT: String = "mahjongcraft:sichuan/config/discard_three_variant"

    /** 不換三張玩法。 */
    const val NO_EXCHANGE_VARIANT: String = "mahjongcraft:sichuan/config/no_exchange_variant"

    /** 局數欄位。 */
    const val GAME_LENGTH: String = "mahjongcraft:sichuan/config/game_length"

    /** 打 1 局的選項。 */
    const val GAME_LENGTH_1: String = "mahjongcraft:sichuan/config/game_length/1"

    /** 打 4 局的選項。 */
    const val GAME_LENGTH_4: String = "mahjongcraft:sichuan/config/game_length/4"

    /** 打 8 局的選項。 */
    const val GAME_LENGTH_8: String = "mahjongcraft:sichuan/config/game_length/8"

    /** 打 16 局的選項。 */
    const val GAME_LENGTH_16: String = "mahjongcraft:sichuan/config/game_length/16"

    /** 和牌後玩法欄位。 */
    const val AFTER_WIN: String = "mahjongcraft:sichuan/config/after_win"

    /** 血戰到底選項。 */
    const val AFTER_WIN_BLOOD_BATTLE: String = "mahjongcraft:sichuan/config/after_win/blood_battle"

    /** 血流成河選項。 */
    const val AFTER_WIN_BLOOD_FLOW: String = "mahjongcraft:sichuan/config/after_win/blood_flow"

    /** 一人和牌即結束選項。 */
    const val AFTER_WIN_ROUND_ENDS: String = "mahjongcraft:sichuan/config/after_win/round_ends"

    /** 換牌方向欄位。 */
    const val EXCHANGE_DIRECTION: String = "mahjongcraft:sichuan/config/exchange_direction"

    /** 依骰子決定方向的選項。 */
    const val EXCHANGE_DIRECTION_RANDOM: String = "mahjongcraft:sichuan/config/exchange_direction/random"

    /** 交給下家的選項。 */
    const val EXCHANGE_DIRECTION_NEXT: String = "mahjongcraft:sichuan/config/exchange_direction/next"

    /** 交給對家的選項。 */
    const val EXCHANGE_DIRECTION_OPPOSITE: String = "mahjongcraft:sichuan/config/exchange_direction/opposite"

    /** 交給上家的選項。 */
    const val EXCHANGE_DIRECTION_PREVIOUS: String = "mahjongcraft:sichuan/config/exchange_direction/previous"

    /** 定缺欄位。 */
    const val VOID_SUIT: String = "mahjongcraft:sichuan/config/void_suit"

    /** 七對欄位。 */
    const val SEVEN_PAIRS: String = "mahjongcraft:sichuan/config/seven_pairs"

    /** 天胡地胡欄位。 */
    const val HEAVENLY_AND_EARTHLY_WINS: String = "mahjongcraft:sichuan/config/heavenly_and_earthly_wins"

    /** 放過和牌限制欄位。 */
    const val PASSED_WIN_RESTRICTION: String = "mahjongcraft:sichuan/config/passed_win_restriction"

    /** 呼叫轉移欄位。 */
    const val KAN_TRANSFER: String = "mahjongcraft:sichuan/config/kan_transfer"

    /** 查花豬欄位。 */
    const val FLOWER_PIG_CHECK: String = "mahjongcraft:sichuan/config/flower_pig_check"

    /** 查大叫欄位。 */
    const val NOT_READY_CHECK: String = "mahjongcraft:sichuan/config/not_ready_check"

    /** 流局退槓錢欄位。 */
    const val KAN_REFUND: String = "mahjongcraft:sichuan/config/kan_refund"

    /** 底分欄位。 */
    const val BASE_SCORE: String = "mahjongcraft:sichuan/config/base_score"

    /** 封頂番數欄位。 */
    const val FAN_CAP: String = "mahjongcraft:sichuan/config/fan_cap"

    /** 自摸加成欄位。 */
    const val SELF_DRAW_BONUS: String = "mahjongcraft:sichuan/config/self_draw_bonus"

    /** 自摸加底的選項。 */
    const val SELF_DRAW_BONUS_ADD_BASE: String = "mahjongcraft:sichuan/config/self_draw_bonus/add_base"

    /** 自摸加番的選項。 */
    const val SELF_DRAW_BONUS_ADD_FAN: String = "mahjongcraft:sichuan/config/self_draw_bonus/add_fan"

    /** 起始分數欄位。 */
    const val INITIAL_SCORE: String = "mahjongcraft:sichuan/config/initial_score"
}
