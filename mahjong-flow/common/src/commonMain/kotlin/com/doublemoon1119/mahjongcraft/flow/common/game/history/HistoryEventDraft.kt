package com.doublemoon1119.mahjongcraft.flow.common.game.history

import kotlin.uuid.Uuid

/**
 * 在權威交易內產生、尚未指派序號與時間戳的歷史事件。
 *
 * @property actorPlayerId 發起動作的玩家。系統或規則事件為 null。
 * @property fact 已提交的權威事實。
 * @property extensionDataUnavailable 這筆事實需要的擴充附加資料（例如和牌詳情）解析失敗，以空資料代替。
 * 只在提交當下的事件投影中使用，不寫進牌譜。
 */
data class HistoryEventDraft(
    val actorPlayerId: Uuid?,
    val fact: HistoryFact,
    val extensionDataUnavailable: Boolean = false,
)
