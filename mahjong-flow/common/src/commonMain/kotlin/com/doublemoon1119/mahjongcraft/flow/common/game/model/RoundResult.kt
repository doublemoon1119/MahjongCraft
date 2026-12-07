package com.doublemoon1119.mahjongcraft.flow.common.game.model

import kotlin.uuid.Uuid

/**
 * 一次局結算揭曉當下固定的內容，之後不再改變。
 *
 * @property ruleModuleId 對局規則模組 ID。
 * @property outcomeId 和牌結果 ID 或流局原因 ID。
 * @property kind 和牌或流局。
 * @property roundContinues 本局是否在這次和牌之後仍然繼續。
 * @property ranking 結算前後的分數與名次。
 */
data class RoundResult(
    val ruleModuleId: String,
    val outcomeId: String,
    val kind: RoundResultKind,
    val roundContinues: Boolean,
    val ranking: ScoreRankingPresentation,
) {
    /** 看得到這份結果的玩家：結算排行中不由 AI 操控的玩家。 */
    val audience: Set<Uuid> get() = ranking.players.filterNot { it.isAi }.mapTo(mutableSetOf()) { it.playerId }
}
