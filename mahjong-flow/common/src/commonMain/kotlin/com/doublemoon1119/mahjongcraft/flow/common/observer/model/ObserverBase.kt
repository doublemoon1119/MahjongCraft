package com.doublemoon1119.mahjongcraft.flow.common.observer.model

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.HandReadinessSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.SpectatorHandAnalysis
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import kotlin.uuid.Uuid

/**
 * 觀察者視圖中場地的房間或對局內容。
 *
 * 同一個場地在同一時間只會是房間或對局其中之一。內容依觀察者產生，同一個場地的不同觀察者可能持有不同的實例。
 */
sealed interface ObserverBase {
    /** 觀察者看不到這個場地。場地本身是否有房間或對局不對他公開。 */
    data object Hidden : ObserverBase

    /** 觀察者看得到這個場地，而場地沒有房間也沒有對局。 */
    data object Vacant : ObserverBase

    /**
     * 等待階段的房間。
     *
     * @property room 依觀察者產生的房間快照。
     */
    data class Room(val room: RoomSnapshot) : ObserverBase

    /**
     * 進行中的對局。
     *
     * @property matchId 這份內容所屬的場次。同一個場地換場時不同，讓接收端分辨其他資料是否屬於目前這一場。
     * @property openingGeneration 這份內容所屬的開局世代。同一場在原地換上另一個開局時不同，讓接收端分辨其他資料是否屬於目前這個開局。
     * @property revision 這份內容所依據的權威對局版本，與對局動作更新使用同一組版本，讓接收端丟棄較舊的內容。
     * @property config 這一場的設定。
     * @property game 依觀看政策裁切過的對局快照。
     * @property ruleDecision 只向本人公開的規則選擇內容。沒有進行中的選擇步驟或無法提供時為 `null`。
     * @property handReadinessAnalysis 只向該局參與者本人公開的目前手牌分析。沒有聽牌、規則不支援或無法提供時為 `null`。
     * @property spectatorHandAnalysis 只向看得到各家手牌的旁觀者公開的各家聽牌與放銃牌。參與者、其他觀察者與無法提供時為 `null`。
     * @property aiPlayerIds 由 AI 操控的玩家。對所有觀察者相同。
     */
    data class Game(
        val matchId: Uuid,
        val openingGeneration: Long,
        val revision: Long,
        val config: GameConfig,
        val game: TableStateSnapshot,
        val ruleDecision: RuleDecisionSnapshot?,
        val handReadinessAnalysis: HandReadinessSnapshot?,
        val spectatorHandAnalysis: SpectatorHandAnalysis?,
        val aiPlayerIds: Set<Uuid>,
    ) : ObserverBase
}
