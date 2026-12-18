package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision

import com.doublemoon1119.mahjongcraft.logic.judgment.DiscardReadinessAnalysis
import kotlin.uuid.Uuid

/**
 * 同一次 Flow 查詢建立的特殊動作候選與一般捨牌分析。
 *
 * @property ruleModuleId 這局採用的規則模組 ID，決定動作用語。
 * @property actions Minecraft 指令與 HUD 共用的特殊動作候選。
 * @property discardAnalyses 自己回合的一般捨牌分析。不適用時為空。
 * @property discardableTileIds 自己回合依規則可以打出的手牌。規則沒有限制或不是自己回合時為 null。
 */
data class ResolvedGameActionCandidates(
    val ruleModuleId: String,
    val actions: List<GameActionCandidate>,
    val discardAnalyses: List<DiscardReadinessAnalysis>,
    val discardableTileIds: Set<Uuid>?,
)
