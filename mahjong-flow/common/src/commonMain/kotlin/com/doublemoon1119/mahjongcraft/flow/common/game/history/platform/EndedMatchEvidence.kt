package com.doublemoon1119.mahjongcraft.flow.common.game.history.platform

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.uuid.Uuid

/**
 * 正式對局終局提交時記下的牌譜查詢證據，只在本次載入有效。
 *
 * @property participantIds 該場全部參與者，包含 AI。
 * @property decision 終局提交時該場的記錄資格。沒有決定時為 null。
 */
@MahjongCraftPlatformApi
data class EndedMatchEvidence(
    val participantIds: Set<Uuid>,
    val decision: HistoryRecordingDecision?,
)
