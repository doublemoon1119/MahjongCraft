package com.doublemoon1119.mahjongcraft.flow.common.game.model

import kotlin.uuid.Uuid

/**
 * 驗證提交內容是否符合此受控輸入的結構限制。
 *
 * @param submission 欲驗證的玩家提交內容。
 * @return 提交符合此輸入的選項、數量與組別限制時為 `true`。
 */
fun RuleDecisionInputSpec.accepts(submission: RuleDecisionSubmission): Boolean = when (this) {
    RuleDecisionInputSpec.Confirmation -> submission == RuleDecisionSubmission.Confirmed
    is RuleDecisionInputSpec.SingleChoice -> submission is RuleDecisionSubmission.Choice && submission.optionId in optionIds
    is RuleDecisionInputSpec.TileSelection ->
        submission is RuleDecisionSubmission.Tiles &&
            submission.tileIds.size in minCount..maxCount &&
            submission.tileIds.all { it in eligibleTileIds } &&
            (groupByTileId.isEmpty() || submission.tileIds.mapTo(mutableSetOf()) { groupByTileId[it] }.size <= 1)
}

/**
 * 依穩定順序從受控輸入產生規則中立的預設提交。
 *
 * @return 符合此輸入規格的預設提交。
 */
fun RuleDecisionInputSpec.defaultSubmission(): RuleDecisionSubmission = when (this) {
    RuleDecisionInputSpec.Confirmation -> RuleDecisionSubmission.Confirmed
    is RuleDecisionInputSpec.SingleChoice -> RuleDecisionSubmission.Choice(optionIds.first())
    is RuleDecisionInputSpec.TileSelection -> RuleDecisionSubmission.Tiles(
        tileIds = defaultTileIds(),
    )
}

/**
 * 依穩定順序選出最少張數的牌。有組別限制時從第一個夠張數的組別裡選。
 *
 * @return 預設選取的牌。
 */
private fun RuleDecisionInputSpec.TileSelection.defaultTileIds(): Set<Uuid> {
    val sorted = eligibleTileIds.sortedBy(Uuid::toString)
    if (groupByTileId.isEmpty()) return sorted.take(minCount).toSet()
    val group = sorted.groupBy { groupByTileId.getValue(it) }.values.firstOrNull { it.size >= minCount } ?: sorted
    return group.take(minCount).toSet()
}
