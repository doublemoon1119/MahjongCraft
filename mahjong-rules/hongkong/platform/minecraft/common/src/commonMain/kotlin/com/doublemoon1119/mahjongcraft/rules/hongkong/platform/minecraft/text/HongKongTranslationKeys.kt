package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.text

/** 香港麻將專屬文字的 translation key，放在 `mahjongcraft.hongkong.` 底下。 */
object HongKongTranslationKeys {
    /** 規則名稱。 */
    const val RULE_NAME: String = "mahjongcraft.hongkong.rule_name"

    /** 上牌動作的名稱。 */
    const val ACTION_CHOW: String = "mahjongcraft.hongkong.action.chow"

    /** 上牌動作的訊息，帶牌名。 */
    const val ACTION_CHOW_MESSAGE: String = "mahjongcraft.hongkong.action.chow.message"

    /** 食別人打出的牌的動作名稱。 */
    const val ACTION_WIN: String = "mahjongcraft.hongkong.action.win"

    /** 食別人打出的牌的訊息，帶牌名。 */
    const val ACTION_WIN_MESSAGE: String = "mahjongcraft.hongkong.action.win.message"

    /** 補花動作的名稱。 */
    const val ACTION_REVEAL_FLOWER: String = "mahjongcraft.hongkong.action.reveal_flower"

    /** 補花動作的說明。 */
    const val ACTION_REVEAL_FLOWER_DESCRIPTION: String = "mahjongcraft.hongkong.action.reveal_flower.description"

    /** 詢問是否花糊的步驟名稱。 */
    const val DECISION_FLOWER_WIN: String = "mahjongcraft.hongkong.decision.flower_win"

    /** 詢問是否花糊的步驟說明。 */
    const val DECISION_FLOWER_WIN_DESCRIPTION: String = "mahjongcraft.hongkong.decision.flower_win.description"

    /** 春的牌名。 */
    const val TILE_SPRING: String = "mahjongcraft.hongkong.tile.spring"

    /** 夏的牌名。 */
    const val TILE_SUMMER: String = "mahjongcraft.hongkong.tile.summer"

    /** 秋的牌名。 */
    const val TILE_AUTUMN: String = "mahjongcraft.hongkong.tile.autumn"

    /** 冬的牌名。 */
    const val TILE_WINTER: String = "mahjongcraft.hongkong.tile.winter"

    /** 梅的牌名。 */
    const val TILE_PLUM: String = "mahjongcraft.hongkong.tile.plum"

    /** 蘭的牌名。 */
    const val TILE_ORCHID: String = "mahjongcraft.hongkong.tile.orchid"

    /** 菊的牌名。 */
    const val TILE_CHRYSANTHEMUM: String = "mahjongcraft.hongkong.tile.chrysanthemum"

    /** 竹的牌名。 */
    const val TILE_BAMBOO: String = "mahjongcraft.hongkong.tile.bamboo"

    /** 圈風與局數，帶圈風與局數。 */
    const val ROUND_INFO_TITLE: String = "mahjongcraft.hongkong.round_info.title"

    /** 莊家連莊次數，帶次數。 */
    const val ROUND_INFO_DEALER_STREAK: String = "mahjongcraft.hongkong.round_info.dealer_streak"

    /** 桌面局況面板的圈風，帶圈風。 */
    const val ROUND_INFO_TABLE_WIND: String = "mahjongcraft.hongkong.round_info.table_wind"

    /** 桌面局況面板的局數，帶局數。 */
    const val ROUND_INFO_TABLE_HAND: String = "mahjongcraft.hongkong.round_info.table_hand"

    /** 聽牌提示：可以食糊。 */
    const val HUD_WIN_AVAILABLE: String = "mahjongcraft.hongkong.hud.win_availability.available"

    /** 聽牌提示：自摸才達到起糊番數。 */
    const val HUD_WIN_TSUMO_ONLY: String = "mahjongcraft.hongkong.hud.win_availability.tsumo_only"

    /** 聽牌提示：沒有達到起糊番數。 */
    const val HUD_WIN_BELOW_MINIMUM: String = "mahjongcraft.hongkong.hud.win_availability.below_minimum"

    /** 聽牌提示：放過這張牌，摸牌前不能食。 */
    const val HUD_WIN_PASSED: String = "mahjongcraft.hongkong.hud.win_availability.passed"

    /** 補花後沒有牌可補的流局原因。 */
    const val EXHAUSTIVE_DRAW_NO_REPLACEMENT_TILE: String = "mahjongcraft.hongkong.exhaustive_draw.no_replacement_tile"

    /** 花糊的結果名稱。 */
    const val OUTCOME_FLOWER_WIN: String = "mahjongcraft.hongkong.outcome.flower_win"

    /** 結算面板花牌列的標題。 */
    const val SETTLEMENT_FLOWERS: String = "mahjongcraft.hongkong.settlement.flowers"

    /** 花糊時最後亮出的花牌的標題。 */
    const val SETTLEMENT_WINNING_FLOWER: String = "mahjongcraft.hongkong.settlement.winning_flower"

    /** 結算面板的番數，帶番數。 */
    const val SETTLEMENT_FAN_COUNT: String = "mahjongcraft.hongkong.settlement.fan_count"

    /** 牌譜上花牌區的標題。 */
    const val HISTORY_TILE_AREA_FLOWERS: String = "mahjongcraft.hongkong.history_screen.tile_area.flowers"

    /** 牌譜上補花紀錄的用語。 */
    const val HISTORY_REPLACEMENT: String = "mahjongcraft.hongkong.history_screen.replacement"

    /** 本物件列出的全部 key，語系檔必須提供。 */
    val ALL: Set<String> = setOf(
        RULE_NAME,
        ACTION_CHOW,
        ACTION_CHOW_MESSAGE,
        ACTION_WIN,
        ACTION_WIN_MESSAGE,
        ACTION_REVEAL_FLOWER,
        ACTION_REVEAL_FLOWER_DESCRIPTION,
        DECISION_FLOWER_WIN,
        DECISION_FLOWER_WIN_DESCRIPTION,
        TILE_SPRING,
        TILE_SUMMER,
        TILE_AUTUMN,
        TILE_WINTER,
        TILE_PLUM,
        TILE_ORCHID,
        TILE_CHRYSANTHEMUM,
        TILE_BAMBOO,
        ROUND_INFO_TITLE,
        ROUND_INFO_DEALER_STREAK,
        ROUND_INFO_TABLE_WIND,
        ROUND_INFO_TABLE_HAND,
        HUD_WIN_AVAILABLE,
        HUD_WIN_TSUMO_ONLY,
        HUD_WIN_BELOW_MINIMUM,
        HUD_WIN_PASSED,
        EXHAUSTIVE_DRAW_NO_REPLACEMENT_TILE,
        OUTCOME_FLOWER_WIN,
        SETTLEMENT_FLOWERS,
        SETTLEMENT_WINNING_FLOWER,
        SETTLEMENT_FAN_COUNT,
        HISTORY_TILE_AREA_FLOWERS,
        HISTORY_REPLACEMENT,
    )
}
