package com.doublemoon1119.mahjongcraft.flow.server.game.step

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryStepFrame
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableChange
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.logic.table.TableState

/**
 * 把一筆交易要發布的步驟記成牌譜的分段呈現，讓回放依序經過與實際遊玩相同的桌面。
 *
 * - 傳入的步驟必須是同一筆交易發布的那一份，牌譜與實際遊玩才一致。
 * - 只有一段、而且那一段就是交易後的桌況時不記錄：回放直接從交易前播到交易後即可。
 * - 每段相對前一段保存差異，無法表示時保存完整檢查點。牌張呈現由記錄器補上。
 *
 * @param before 交易前的桌況。
 * @param after 交易後的桌況。
 * @param steps 這筆交易依序發布的步驟。
 * @return 分段呈現的歷史事件。不需要記錄時為 null。
 */
internal fun presentedStepsHistoryDraft(before: TableState, after: TableState, steps: List<TableStep>): HistoryEventDraft? {
    if (steps.isEmpty() || (steps.size == 1 && steps.single().tableState == after)) return null
    var previous = before
    val frames = steps.map { step ->
        val result = HistoryTableChange.between(previous, step.tableState)?.let(HistoryTableResult::Change)
            ?: HistoryTableResult.Checkpoint(UNSUPPORTED_STEP_CHANGE, step.tableState)
        previous = step.tableState
        HistoryStepFrame(
            result = result,
            sortedPlayerIds = step.events.filterIsInstance<TableStepEvent.HandsSorted>().flatMapTo(mutableSetOf()) { it.playerIds },
        )
    }
    return HistoryEventDraft(actorPlayerId = null, fact = HistoryFact.TableStepsPresented(frames))
}

/** 步驟之間的變化無法以差異表示時，檢查點標示的原因。 */
private const val UNSUPPORTED_STEP_CHANGE = "mahjongcraft:unsupported_structural_change"

/**
 * 在交易的歷史事件後面加上分段呈現，見 [presentedStepsHistoryDraft]。
 *
 * 呼叫端把同一個 [steps] 也交給 [publishAdoptedSteps]，牌譜記下的段落就是實際遊玩發布的段落。
 *
 * @param R 成功結果的型別。
 * @param steps 由成功結果取得這筆交易發布的步驟。
 * @param history 交易成功時原本的歷史事件，收到交易前後的桌況與成功結果。
 * @return 加上分段呈現的歷史事件。結果失敗或對局新建、移除時沒有歷史事件。
 */
internal fun <R> recordingPresentedSteps(
    steps: (R) -> List<TableStep>,
    history: (before: TableState, after: TableState, value: R) -> List<HistoryEventDraft>,
): (TableState?, TableState?, Outcome<R, GameError>) -> List<HistoryEventDraft> = { before, after, result ->
    val value = (result as? Outcome.Success)?.value
    if (value == null || before == null || after == null) {
        emptyList()
    } else {
        history(before, after, value) + listOfNotNull(presentedStepsHistoryDraft(before, after, steps(value)))
    }
}
