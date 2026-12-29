package com.doublemoon1119.mahjongcraft.format.protocol.message

import com.doublemoon1119.mahjongcraft.format.protocol.config.GameConfigDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.RoomSnapshotDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.RuleDecisionSnapshotDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.TableStateSnapshotDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 觀察者視圖中場地的內容：看不到、已移除、空場地、房間或對局。接收端整份替換。 */
@Serializable
@SerialName("observer_base")
sealed interface ObserverBaseDto {
    /** 觀察者看不到這個場地。接收端移除該場地的所有桌況。 */
    @Serializable
    @SerialName("hidden")
    data object Hidden : ObserverBaseDto

    /**
     * 場地的這一次登記已被移除。接收端清除本機以這個場地為範圍的資料；不屬於單一場地的資料（例如本人手牌排列紀錄、結算結果）
     * 不受影響。送出時同一場地的新登記可能已存在，之後的內容屬於新登記。
     *
     * 只由場地失效的交付送出，不由視圖投影產生。
     */
    @Serializable
    @SerialName("removed")
    data object Removed : ObserverBaseDto

    /** 觀察者看得到這個場地，而場地沒有房間也沒有對局。 */
    @Serializable
    @SerialName("vacant")
    data object Vacant : ObserverBaseDto

    /**
     * 等待中的房間。
     *
     * @property snapshot 依觀察者產生的房間快照。
     */
    @Serializable
    @SerialName("room")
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
     * @property spectatorHandAnalysis 只向看得到各家手牌的旁觀者公開的各家聽牌與放銃牌。沒有時為 `null`。
     */
    @Serializable
    @SerialName("game")
    data class Game(
        val matchId: String,
        val openingGeneration: Long,
        val revision: Long,
        val config: GameConfigDto,
        val snapshot: TableStateSnapshotDto,
        val aiPlayerIds: List<String>,
        val ruleDecision: RuleDecisionSnapshotDto?,
        val handReadinessAnalysis: HandReadinessAnalysisDto?,
        val spectatorHandAnalysis: SpectatorHandAnalysisDto?,
    ) : ObserverBaseDto
}
