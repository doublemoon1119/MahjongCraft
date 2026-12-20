package com.doublemoon1119.mahjongcraft.flow.common.game.history

import kotlin.uuid.Uuid

/**
 * 一筆權威交易中，呈現端依序經過的一段桌面，見 [HistoryFact.TableStepsPresented]。
 *
 * @property result 相對前一段（第一段相對交易前）的可重建差異，或標示原因的完整檢查點。
 * @property presentations 相對前一段呈現有變化的牌。
 * @property sortedPlayerIds 這一段整理手牌的玩家：先前直接補進手牌、還沒理過的牌在這一段收進手牌。
 */
data class HistoryStepFrame(
    val result: HistoryTableResult,
    val presentations: Map<Uuid, HistoryTilePresentation> = emptyMap(),
    val sortedPlayerIds: Set<Uuid> = emptySet(),
) {
    /** 段落數量的限制。 */
    companion object {
        /** 一筆交易最多保存幾段。超過時整筆交易不保存段落，回放直接切換到交易後的桌況。 */
        const val MAX_PER_TRANSACTION: Int = 16
    }
}
