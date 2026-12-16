package com.doublemoon1119.mahjongcraft.flow.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.PlayerDecisionTimer

/**
 * 一位玩家目前的決策與它的計時器。
 *
 * 欄位在計時器存活期間不變，所以兩次讀到相等的值代表同一個計時器。
 *
 * @property decision 計時器屬於的決策，含場次。
 * @property timer 該次決策的基本思考時間與保留思考時間計時器。
 * @property loadGeneration 建立計時器的交易讀到的權威狀態載入代數。只有同一代數的對局可以沿用、結算或顯示它。
 */
data class ActiveDecisionTimer(
    val decision: PlayerDecisionIdentity,
    val timer: PlayerDecisionTimer,
    val loadGeneration: Long,
)
