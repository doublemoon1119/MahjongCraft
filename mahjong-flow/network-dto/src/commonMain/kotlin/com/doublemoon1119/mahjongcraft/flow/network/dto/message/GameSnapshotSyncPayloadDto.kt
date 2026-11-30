package com.doublemoon1119.mahjongcraft.flow.network.dto.message

import com.doublemoon1119.mahjongcraft.flow.network.dto.snapshot.RuleDecisionSnapshotDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.snapshot.TableStateSnapshotDto
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import kotlinx.serialization.Serializable

/**
 * 沒有伴隨遊戲動作、單純重新同步最新 [TableStateSnapshot] 時使用的 S2C payload。
 *
 * @property gameId 遊戲 UUID 的字串表示。
 * @property snapshot 指定 observer 當下可見的完整遊戲快照。
 * @property revision 產生 [snapshot] 的權威對局版本，與 [GameUpdatePayloadDto.revision] 使用同一組版本。版本相同時 [ruleDecision]
 *   等本人才看得到的內容仍可能不同。
 * @property aiPlayerIds 由 AI 操控的玩家 UUID 字串。對所有觀察者相同。
 * @property ruleDecision 指定 observer 可見的規則選擇狀態。
 * @property handReadinessAnalysis 只向參與者本人公開的目前手牌分析。未聽牌或規則不支援時為 `null`。
 */
@Serializable
data class GameSnapshotSyncPayloadDto(
    val gameId: String,
    val snapshot: TableStateSnapshotDto,
    val revision: Long,
    val aiPlayerIds: List<String>,
    val ruleDecision: RuleDecisionSnapshotDto?,
    val handReadinessAnalysis: HandReadinessAnalysisDto?,
)
