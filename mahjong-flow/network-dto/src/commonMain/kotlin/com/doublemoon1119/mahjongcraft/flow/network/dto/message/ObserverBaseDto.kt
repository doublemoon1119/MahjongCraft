package com.doublemoon1119.mahjongcraft.flow.network.dto.message

import com.doublemoon1119.mahjongcraft.flow.network.dto.config.GameConfigDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.snapshot.RoomSnapshotDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.snapshot.RuleDecisionSnapshotDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.snapshot.TableStateSnapshotDto
import kotlinx.serialization.Serializable

/** 觀察者視圖中場地的房間或對局內容。接收端整份替換。 */
@Serializable
sealed interface ObserverBaseDto {
    /** 觀察者看不到這個場地。接收端移除該場地的所有桌況。 */
    @Serializable
    data object Hidden : ObserverBaseDto

    /** 觀察者看得到這個場地，而場地沒有房間也沒有對局。 */
    @Serializable
    data object Vacant : ObserverBaseDto

    /**
     * 等待中的房間。
     *
     * @property snapshot 依觀察者產生的房間快照。
     */
    @Serializable
    data class Room(val snapshot: RoomSnapshotDto) : ObserverBaseDto

    /**
     * 進行中的對局。
     *
     * @property matchId 對局所屬場次的 UUID 字串。
     * @property openingGeneration 對局所屬的開局世代。
     * @property revision 這份內容所依據的權威對局版本，與對局動作更新使用同一組版本。
     * @property config 這一場的設定。
     * @property snapshot 依觀看政策裁切過的對局快照。
     * @property aiPlayerIds 由 AI 操控的玩家 UUID 字串。
     * @property ruleDecision 只向本人公開的規則選擇內容。沒有時為 `null`。
     * @property handReadinessAnalysis 只向參與者本人公開的目前手牌分析。沒有時為 `null`。
     */
    @Serializable
    data class Game(
        val matchId: String,
        val openingGeneration: Long,
        val revision: Long,
        val config: GameConfigDto,
        val snapshot: TableStateSnapshotDto,
        val aiPlayerIds: List<String>,
        val ruleDecision: RuleDecisionSnapshotDto?,
        val handReadinessAnalysis: HandReadinessAnalysisDto?,
    ) : ObserverBaseDto
}
