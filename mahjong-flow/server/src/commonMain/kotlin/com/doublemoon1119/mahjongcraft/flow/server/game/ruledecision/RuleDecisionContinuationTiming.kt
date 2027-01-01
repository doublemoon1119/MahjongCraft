package com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase

/**
 * 上一個動作套用之後、牌局接續之前詢問規則的時間點。桌況要與開窗或拒絕動作在同一筆交易讀到。
 *
 * @param tableState 目前桌況。
 * @return 等待目前玩家摸牌時為 [RuleDecisionTiming.BEFORE_DRAW]，其他階段為 [RuleDecisionTiming.DRAW_FOLLOW_UP]。
 */
internal fun continuationTiming(tableState: TableState): RuleDecisionTiming = if (tableState.turnPhase == TurnPhase.AwaitingDraw) RuleDecisionTiming.BEFORE_DRAW else RuleDecisionTiming.DRAW_FOLLOW_UP
