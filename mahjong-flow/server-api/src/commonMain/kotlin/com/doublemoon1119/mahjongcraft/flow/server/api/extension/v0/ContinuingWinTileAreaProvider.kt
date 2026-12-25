package com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective

/**
 * [WinRoundContinuationResolver] 可選擇一併實作：和牌後本局繼續時，把和下的牌移到贏家面前的牌區。
 *
 * - 只在同一個 resolver 判定 [WinRoundDirective.ContinueRound] 時生效。本局就此結束，或沒有實作這個介面時，牌留在原處。
 * - 移牌由對局流程執行，排在和牌特效之後、下一位摸牌之前。攤開的贏家手牌在牌移到之後才蓋起來。
 * - 搶槓等在宣告時被和走的牌，直接從宣告的位置移到贏家面前，不先回到手牌。
 * - [RuleDecisionTiming.WIN_CONTINUES] 的規則選擇在移牌之前建立（[RuleDecisionResolver.begin] 看到的牌還在原處），
 *   移牌之後才能提交與解析（[RuleDecisionResolver.resolve] 看到的牌已在贏家面前）。
 * - 只有一張實體牌。牌原本就在其中一位贏家那裡時（例如自摸）留給他，否則放在從持有者下家起算的第一位贏家面前。
 * - 從牌河移走時，牌河留下已取走的紀錄。
 */
interface ContinuingWinTileAreaProvider {
    /** 贏家放和牌張的牌區識別碼，使用 `namespace:path` 格式。新的牌接在區域內原有的牌之後。 */
    val wonTileAreaId: String
}
