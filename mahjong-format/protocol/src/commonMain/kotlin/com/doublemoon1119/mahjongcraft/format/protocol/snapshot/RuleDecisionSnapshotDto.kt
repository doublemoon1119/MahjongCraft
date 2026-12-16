package com.doublemoon1119.mahjongcraft.format.protocol.snapshot

import com.doublemoon1119.mahjongcraft.format.protocol.model.RuleDecisionInputSpecDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.RuleDecisionSubmissionDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 指定觀看者可見的規則選擇網路快照。不包含其他玩家是否被詢問或已提交。
 *
 * @property stepId 規則選擇步驟識別碼。
 * @property stepIndex 規則選擇步驟索引。
 * @property ownInputSpec 目前 observer 的輸入規格。不適用時為 `null`。
 * @property ownSubmission 目前 observer 的提交內容。尚未提交時為 `null`。
 */
@Serializable
@SerialName("rule_decision_snapshot")
data class RuleDecisionSnapshotDto(
    val stepId: String,
    val stepIndex: Int,
    val ownInputSpec: RuleDecisionInputSpecDto?,
    val ownSubmission: RuleDecisionSubmissionDto?,
)
