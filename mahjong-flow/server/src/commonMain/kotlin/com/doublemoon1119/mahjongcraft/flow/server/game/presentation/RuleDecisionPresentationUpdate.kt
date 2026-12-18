package com.doublemoon1119.mahjongcraft.flow.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.server.game.step.presentedStepsHistoryDraft
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 一次選擇步驟提交前後的呈現。只在權威交易成功後交付。
 *
 * @property matchId 這次交易的對局所屬的場次。
 * @property openingGeneration 這次交易提交的對局的開局世代。
 * @property previous 規則選擇結果套用前的桌況。
 * @property current 此次交易提交的最終桌況。
 * @property steps 此次交易中依序經過的中間步驟，不含 [current]。
 * @property concurrent 是否不擋遊戲流程、與其他同類呈現同時播放，見 [GamePresentationPublisher.publishConcurrentTableSteps]。
 *   例如還沒收齊的選擇中，一位玩家的提交提前生效。
 */
internal data class RuleDecisionPresentationUpdate(
    val matchId: Uuid,
    val openingGeneration: Long,
    val previous: TableState,
    val current: TableState,
    val steps: List<TableStep> = emptyList(),
    val concurrent: Boolean = false,
) {
    /**
     * 依序呈現中間步驟，最後呈現 [current]（最後一步已是 [current] 時不重複）。桌況沒有改變時不呈現。
     *
     * @param publisher 平台呈現出口。
     */
    fun publish(publisher: GamePresentationPublisher) {
        val published = publishedSteps()
        if (published.isEmpty()) return
        if (concurrent) {
            publisher.publishConcurrentTableSteps(current.id, matchId, openingGeneration, published)
        } else {
            publisher.publishTableSteps(current.id, matchId, openingGeneration, published)
        }
    }

    /**
     * 牌譜的分段呈現，與 [publish] 發布同一份步驟。
     *
     * @return 分段呈現的歷史事件。不需要記錄時為 null。
     */
    fun historyDraft(): HistoryEventDraft? = presentedStepsHistoryDraft(previous, current, publishedSteps())

    /**
     * 要發布的步驟：中間步驟之後接上 [current]（最後一步已是 [current] 時不重複）。
     *
     * @return 依序發布的步驟。桌況沒有改變時為空清單。
     */
    private fun publishedSteps(): List<TableStep> {
        if (previous == current && steps.isEmpty()) return emptyList()
        val final = if (steps.lastOrNull()?.tableState == current) emptyList() else listOf(TableStep(current, emptyList()))
        return steps + final
    }
}
