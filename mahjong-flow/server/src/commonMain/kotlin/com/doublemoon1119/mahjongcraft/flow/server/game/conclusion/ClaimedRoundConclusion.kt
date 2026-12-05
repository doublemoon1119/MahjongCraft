package com.doublemoon1119.mahjongcraft.flow.server.game.conclusion

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.logic.table.TableState

/**
 * 登記範圍內被採用、新掛上本局收尾待完成流程的一筆寫入。
 *
 * @property credential 這筆寫入掛上的待完成流程。
 * @property previousTableState 這筆寫入的交易讀到的桌況。接續 [PendingGameTransition.BeginRoundEndDecision] 時作為流局呈現的起點。
 */
data class ClaimedRoundConclusion(
    val credential: RoundConclusionCredential,
    val previousTableState: TableState,
)
