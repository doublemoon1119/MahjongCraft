package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text

/** 四川麻將專屬文字的 translation key，統一放在 `mahjongcraft.sichuan.` 底下。番種名稱另見 [SichuanFanTranslationKeys]。 */
object SichuanTranslationKeys {
    /** 四川麻將的規則名稱。 */
    const val RULE_NAME: String = "mahjongcraft.sichuan.rule_name"

    /** 胡牌的操作卡名稱。 */
    const val ACTION_HU: String = "mahjongcraft.sichuan.action.hu"

    /** 胡牌的聊天訊息，帶胡的牌。 */
    const val ACTION_HU_MESSAGE: String = "mahjongcraft.sichuan.action.hu.message"

    /** 開局換三張的步驟名稱。 */
    const val DECISION_EXCHANGE_THREE: String = "mahjongcraft.sichuan.decision.exchange_three"

    /** 開局換三張的步驟說明。 */
    const val DECISION_EXCHANGE_THREE_DESCRIPTION: String = "mahjongcraft.sichuan.decision.exchange_three.description"

    /** 開局定缺的步驟名稱。 */
    const val DECISION_VOID_SUIT: String = "mahjongcraft.sichuan.decision.void_suit"

    /** 開局定缺的步驟說明。 */
    const val DECISION_VOID_SUIT_DESCRIPTION: String = "mahjongcraft.sichuan.decision.void_suit.description"

    /** 定缺選項：缺萬子。 */
    const val VOID_SUIT_CHARACTER: String = "mahjongcraft.sichuan.void_suit.character"

    /** 定缺選項：缺筒子。 */
    const val VOID_SUIT_DOT: String = "mahjongcraft.sichuan.void_suit.dot"

    /** 定缺選項：缺條子。 */
    const val VOID_SUIT_BAMBOO: String = "mahjongcraft.sichuan.void_suit.bamboo"

    /** 座位上的定缺標記，後面畫出那一門的牌面。 */
    const val VOID_SUIT_INDICATOR: String = "mahjongcraft.sichuan.void_suit.indicator"

    /** 牌牆摸完時手上還有定缺花色的牌的玩家狀態。 */
    const val SETTLEMENT_FLOWER_PIG: String = "mahjongcraft.sichuan.settlement.flower_pig"

    /** 牌牆摸完時的收付原因：查花豬。 */
    const val SETTLEMENT_FLOWER_PIG_CHECK: String = "mahjongcraft.sichuan.settlement.flower_pig_check"

    /** 牌牆摸完時的收付原因：查大叫。 */
    const val SETTLEMENT_NOT_READY_CHECK: String = "mahjongcraft.sichuan.settlement.not_ready_check"

    /** 牌牆摸完時的收付原因：退槓錢。 */
    const val SETTLEMENT_KAN_REFUND: String = "mahjongcraft.sichuan.settlement.kan_refund"

    /** 和牌時的收付原因：呼叫轉移，槓後打出的牌被和下時把槓錢轉給和牌者。 */
    const val SETTLEMENT_KAN_TRANSFER: String = "mahjongcraft.sichuan.settlement.kan_transfer"

    /** 槓牌當下的收付原因：刮風，明槓與加槓。 */
    const val SETTLEMENT_KAN_WIND: String = "mahjongcraft.sichuan.settlement.kan_wind"

    /** 槓牌當下的收付原因：下雨，暗槓。 */
    const val SETTLEMENT_KAN_RAIN: String = "mahjongcraft.sichuan.settlement.kan_rain"

    /** 流局結算時已聽牌玩家的身分。 */
    const val SETTLEMENT_READY: String = "mahjongcraft.sichuan.settlement.ready"

    /** 流局結算時沒有聽牌玩家的身分。 */
    const val SETTLEMENT_NOT_READY: String = "mahjongcraft.sichuan.settlement.not_ready"

    /** 局況資訊的局數行，帶從 1 起算的局數。 */
    const val ROUND_INFO_TITLE: String = "mahjongcraft.sichuan.round_info.title"

    /** 牌譜上已和的牌區的標題。 */
    const val HISTORY_TILE_AREA_WON_TILES: String = "mahjongcraft.sichuan.history_screen.tile_area.won_tiles"

    /** 結算面板的番數，帶番數。 */
    const val SETTLEMENT_FAN_COUNT: String = "mahjongcraft.sichuan.settlement.fan_count"

    /** 結算面板中直接以封頂計的番種後面的文字。 */
    const val SETTLEMENT_FAN_CAP: String = "mahjongcraft.sichuan.settlement.fan_cap"

    /** 和牌後本局繼續時自動整理桌面的步驟名稱。 */
    const val DECISION_AFTER_WIN: String = "mahjongcraft.sichuan.decision.after_win"

    /** 牌譜中和牌後整理步驟完成那一筆的文字。 */
    const val DECISION_AFTER_WIN_COMPLETED: String = "mahjongcraft.sichuan.decision.after_win.completed"

    /** 四川麻將沒有吃，自動拒絕鳴牌的名稱只提碰與槓。 */
    const val AUTOMATIC_CONTROL_DECLINE_CALLS: String = "mahjongcraft.sichuan.automatic_control.decline_calls"

    /** 自動拒絕鳴牌的說明，只提碰與明槓。 */
    const val AUTOMATIC_CONTROL_DECLINE_CALLS_DESCRIPTION: String = "mahjongcraft.sichuan.automatic_control.decline_calls.description"

    /** 聽牌提示：放過和牌後到下次摸牌前的狀態。 */
    const val HUD_PASSED_WIN: String = "mahjongcraft.sichuan.hud.passed_win"

    /** 聽牌提示：這張等待牌目前只能自摸。 */
    const val HUD_WIN_TSUMO_ONLY: String = "mahjongcraft.sichuan.hud.win_availability.tsumo_only"

    /** 聽牌提示：牌型成立但未達最低番數。 */
    const val HUD_WIN_BELOW_MINIMUM: String = "mahjongcraft.sichuan.hud.win_availability.below_minimum"

    /** 聽牌提示：目前不能用這張牌和牌。 */
    const val HUD_WIN_NOT_AVAILABLE: String = "mahjongcraft.sichuan.hud.win_availability.not_available"

    /** 對局數據中番種達成次數的標題。 */
    const val STATISTICS_PATTERNS: String = "mahjongcraft.sichuan.statistics.patterns"

    /** 本物件列出的全部 key，語系檔必須提供。 */
    val ALL: Set<String> = setOf(
        RULE_NAME,
        ACTION_HU,
        ACTION_HU_MESSAGE,
        DECISION_EXCHANGE_THREE,
        DECISION_EXCHANGE_THREE_DESCRIPTION,
        DECISION_VOID_SUIT,
        DECISION_VOID_SUIT_DESCRIPTION,
        VOID_SUIT_CHARACTER,
        VOID_SUIT_DOT,
        VOID_SUIT_BAMBOO,
        VOID_SUIT_INDICATOR,
        SETTLEMENT_FLOWER_PIG,
        SETTLEMENT_FLOWER_PIG_CHECK,
        SETTLEMENT_NOT_READY_CHECK,
        SETTLEMENT_KAN_REFUND,
        SETTLEMENT_KAN_TRANSFER,
        AUTOMATIC_CONTROL_DECLINE_CALLS,
        DECISION_AFTER_WIN,
        DECISION_AFTER_WIN_COMPLETED,
        AUTOMATIC_CONTROL_DECLINE_CALLS_DESCRIPTION,
        SETTLEMENT_KAN_WIND,
        SETTLEMENT_KAN_RAIN,
        SETTLEMENT_READY,
        SETTLEMENT_NOT_READY,
        ROUND_INFO_TITLE,
        HISTORY_TILE_AREA_WON_TILES,
        SETTLEMENT_FAN_COUNT,
        SETTLEMENT_FAN_CAP,
        HUD_PASSED_WIN,
        HUD_WIN_TSUMO_ONLY,
        HUD_WIN_BELOW_MINIMUM,
        HUD_WIN_NOT_AVAILABLE,
        STATISTICS_PATTERNS,
    )
}
