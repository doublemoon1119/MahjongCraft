package com.doublemoon1119.mahjongcraft.flow.common.observer.model

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.HandReadinessSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import kotlin.uuid.Uuid

/**
 * 一位觀察者目前應該看到的權威狀態內容。
 *
 * 同一個識別碼在同一時間只會是房間或對局其中之一。兩者都不存在時以 `null` 表示，不另設狀態。內容依
 * 觀察者產生，因此同一個識別碼的不同觀察者可能持有不同的實例。
 */
sealed interface ObserverSnapshot {
    /**
     * 等待階段的房間內容。
     *
     * @property room 依觀察者產生的房間快照。
     */
    data class OfRoom(val room: RoomSnapshot) : ObserverSnapshot

    /**
     * 進行中的對局內容。
     *
     * @property game 依觀看政策裁切過的對局快照。
     * @property revision 產生這份內容的權威對局版本，用來判斷收到的內容是否比手上的新。共同內容的來源（場次、桌況、AI 操控的玩家、
     *   對局設定、本局結算摘要與整場是否結束）改變時換成更大的版本。只改尚未收齊的規則選擇這類資料時版本不變，
     *   因此版本相同的內容仍可能帶有不同的 [ruleDecision]。
     * @property ruleDecision 只向本人公開的規則選擇內容。沒有進行中的選擇步驟時為 `null`。
     * @property handReadinessAnalysis 只向該局參與者本人公開的目前手牌分析。沒有聽牌或規則不支援時為 `null`。
     * @property aiPlayerIds 由 AI 操控的玩家。對所有觀察者相同。
     */
    data class OfGame(
        val game: TableStateSnapshot,
        val revision: Long,
        val ruleDecision: RuleDecisionSnapshot?,
        val handReadinessAnalysis: HandReadinessSnapshot? = null,
        val aiPlayerIds: Set<Uuid> = emptySet(),
    ) : ObserverSnapshot
}
