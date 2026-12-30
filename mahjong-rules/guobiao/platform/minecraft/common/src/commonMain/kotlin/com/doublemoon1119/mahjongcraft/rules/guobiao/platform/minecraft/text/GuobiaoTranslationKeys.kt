package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.text

/** 國標麻將專屬文字的 translation key，放在 `mahjongcraft.guobiao.` 底下。 */
object GuobiaoTranslationKeys {
    /** 規則名稱。 */
    const val RULE_NAME: String = "mahjongcraft.guobiao.rule_name"

    /** 補花動作的名稱。 */
    const val ACTION_REVEAL_FLOWER: String = "mahjongcraft.guobiao.action.reveal_flower"

    /** 補花動作的說明。 */
    const val ACTION_REVEAL_FLOWER_DESCRIPTION: String = "mahjongcraft.guobiao.action.reveal_flower.description"

    /** 自動補花的名稱。 */
    const val AUTOMATIC_CONTROL_REPLACE_FLOWERS: String = "mahjongcraft.guobiao.automatic_control.auto_replace_flowers"

    /** 自動補花的說明。 */
    const val AUTOMATIC_CONTROL_REPLACE_FLOWERS_DESCRIPTION: String = "mahjongcraft.guobiao.automatic_control.auto_replace_flowers.description"

    /** 開局選擇要不要補花的步驟名稱。 */
    const val DECISION_OPENING_FLOWERS: String = "mahjongcraft.guobiao.decision.opening_flowers"

    /** 開局選擇要不要補花的步驟說明。 */
    const val DECISION_OPENING_FLOWERS_DESCRIPTION: String = "mahjongcraft.guobiao.decision.opening_flowers.description"

    /** 開局把手上的花牌全部補掉的選項。 */
    const val DECISION_REPLACE_ALL_FLOWERS: String = "mahjongcraft.guobiao.decision.replace_all_flowers"

    /** 開局只補一張花牌的選項。 */
    const val DECISION_REPLACE_ONE_FLOWER: String = "mahjongcraft.guobiao.decision.replace_one_flower"

    /** 把花牌留在手上的選項。 */
    const val DECISION_KEEP_FLOWERS: String = "mahjongcraft.guobiao.decision.keep_flowers"

    /** 局況面板的圈風與局數，帶圈風與局數。 */
    const val ROUND_INFO_TITLE: String = "mahjongcraft.guobiao.round_info.title"

    /** 桌面局況面板的圈風，帶圈風。 */
    const val ROUND_INFO_TABLE_WIND: String = "mahjongcraft.guobiao.round_info.table_wind"

    /** 桌面局況面板的局數，帶局數。 */
    const val ROUND_INFO_TABLE_HAND: String = "mahjongcraft.guobiao.round_info.table_hand"

    /** 聽牌提示：自摸才達到起和番數。 */
    const val HUD_WIN_TSUMO_ONLY: String = "mahjongcraft.guobiao.hud.win_availability.tsumo_only"

    /** 聽牌提示：沒有達到起和番數。 */
    const val HUD_WIN_BELOW_MINIMUM: String = "mahjongcraft.guobiao.hud.win_availability.below_minimum"

    /** 補花後沒有牌可補的流局原因。 */
    const val EXHAUSTIVE_DRAW_NO_REPLACEMENT_TILE: String = "mahjongcraft.guobiao.exhaustive_draw.no_replacement_tile"

    /** 結算面板花牌列的標題。 */
    const val SETTLEMENT_FLOWERS: String = "mahjongcraft.guobiao.settlement.flowers"

    /** 結算面板的番數，帶番數。 */
    const val SETTLEMENT_FAN_COUNT: String = "mahjongcraft.guobiao.settlement.fan_count"

    /** 牌譜上花牌區的標題。 */
    const val HISTORY_TILE_AREA_FLOWERS: String = "mahjongcraft.guobiao.history_screen.tile_area.flowers"

    /** 牌譜上補花紀錄的用語。 */
    const val HISTORY_REPLACEMENT: String = "mahjongcraft.guobiao.history_screen.replacement"

    /** 對局數據中番種達成次數的標題。 */
    const val STATISTICS_PATTERNS: String = "mahjongcraft.guobiao.statistics.patterns"

    /** 本物件列出的全部 key，語系檔必須提供。 */
    val ALL: Set<String> = setOf(
        RULE_NAME,
        ACTION_REVEAL_FLOWER,
        ACTION_REVEAL_FLOWER_DESCRIPTION,
        AUTOMATIC_CONTROL_REPLACE_FLOWERS,
        AUTOMATIC_CONTROL_REPLACE_FLOWERS_DESCRIPTION,
        DECISION_OPENING_FLOWERS,
        DECISION_OPENING_FLOWERS_DESCRIPTION,
        DECISION_REPLACE_ALL_FLOWERS,
        DECISION_REPLACE_ONE_FLOWER,
        DECISION_KEEP_FLOWERS,
        ROUND_INFO_TITLE,
        ROUND_INFO_TABLE_WIND,
        ROUND_INFO_TABLE_HAND,
        HUD_WIN_TSUMO_ONLY,
        HUD_WIN_BELOW_MINIMUM,
        EXHAUSTIVE_DRAW_NO_REPLACEMENT_TILE,
        SETTLEMENT_FLOWERS,
        SETTLEMENT_FAN_COUNT,
        HISTORY_TILE_AREA_FLOWERS,
        HISTORY_REPLACEMENT,
        STATISTICS_PATTERNS,
    )
}
