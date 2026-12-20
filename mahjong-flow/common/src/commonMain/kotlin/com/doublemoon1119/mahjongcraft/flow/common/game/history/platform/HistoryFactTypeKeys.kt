package com.doublemoon1119.mahjongcraft.flow.common.game.history.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi

/**
 * 歷史事實在跨層傳遞時使用的穩定種類識別碼。
 *
 * 這些值供歷史讀模型與序列化邊界共同辨識內建事實。未知種類如何處理由各讀取入口決定。
 */
@MahjongCraftPlatformApi
object HistoryFactTypeKeys {
    /** 對局建立事實的種類識別碼。 */
    const val MATCH_STARTED: String = "match_started"

    /** 新局建立事實的種類識別碼。 */
    const val ROUND_STARTED: String = "round_started"

    /** 開局程序單輪擲骰事實的種類識別碼。 */
    const val DICE_ROLLED: String = "dice_rolled"

    /** 規則選擇步驟開始事實的種類識別碼。 */
    const val RULE_DECISION_STARTED: String = "rule_decision_started"

    /** 玩家提交規則選擇事實的種類識別碼。 */
    const val RULE_DECISION_SUBMITTED: String = "rule_decision_submitted"

    /** 自動完成規則選擇事實的種類識別碼。 */
    const val RULE_DECISION_AUTOMATIC_RESOLVED: String = "rule_decision_automatic_resolved"

    /** 規則流程完成一輪公開換牌的事實種類識別碼。 */
    const val TILE_REPLACEMENT_ROUND_RESOLVED: String = "tile_replacement_round_resolved"

    /** 玩家動作接受事實的種類識別碼。 */
    const val ACTION_ACCEPTED: String = "action_accepted"

    /** 動作即時收付事實的種類識別碼。 */
    const val ACTION_SCORED: String = "action_scored"

    /** 多方反應裁定事實的種類識別碼。 */
    const val REACTION_RESOLVED: String = "reaction_resolved"

    /** 本局完成事實的種類識別碼。 */
    const val ROUND_COMPLETED: String = "round_completed"

    /** 整局合計事實的種類識別碼。 */
    const val ROUND_TOTAL_SETTLED: String = "round_total_settled"

    /** 和牌結算事實的種類識別碼。 */
    const val WIN_SETTLED: String = "win_settled"

    /** 整場對局完成事實的種類識別碼。 */
    const val MATCH_COMPLETED: String = "match_completed"

    /** 整場對局中途終止事實的種類識別碼。 */
    const val MATCH_ABORTED: String = "match_aborted"

    /** 和牌後續流程裁定事實的種類識別碼。 */
    const val WIN_CONTINUATION_RESOLVED: String = "win_continuation_resolved"

    /** 規則效果完成事實的種類識別碼。 */
    const val RULE_EFFECT_RESOLVED: String = "rule_effect_resolved"

    /** 桌況變更結果事實的種類識別碼。 */
    const val TABLE_CHANGED: String = "table_changed"

    /** 牌張呈現變化事實的種類識別碼。 */
    const val TILE_PRESENTATION_CHANGED: String = "tile_presentation_changed"

    /** 分段呈現事實的種類識別碼。 */
    const val TABLE_STEPS_PRESENTED: String = "table_steps_presented"

    /** 對局返回房間事實的種類識別碼。 */
    const val RETURNED_TO_ROOM: String = "returned_to_room"
}
