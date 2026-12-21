package com.doublemoon1119.mahjongcraft.flow.server.game.declaration

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.model.AppliedActionScoring
import com.doublemoon1119.mahjongcraft.flow.server.game.history.acceptedActionHistoryDraft
import com.doublemoon1119.mahjongcraft.flow.server.game.history.actionScoredHistoryDraft
import com.doublemoon1119.mahjongcraft.flow.server.game.step.DrawFollowUpApplier
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/** 自己回合宣告後的補摸結果，供 [selfDeclarationHistoryDrafts] 記錄。 */
internal interface SelfDeclarationDraw {
    /** 宣告當下的點數收付。沒有成立或不收付時為 null。 */
    val scoring: AppliedActionScoring?

    /** 宣告後補到的牌。沒有補牌時為空清單。 */
    val drawnTiles: List<IdentifiedTile>

    /** 補牌之後的自動處理。沒有補牌時為 null。 */
    val followUp: DrawFollowUpApplier.Result?

    /** 宣告與補牌後的自動處理依先後套用的即時收付。 */
    val actionPayments: List<AppliedActionScoring>
        get() = listOfNotNull(scoring) + followUp?.actionPayments.orEmpty()
}

/**
 * 自己回合宣告後可能補摸一張牌的事件，依序為：
 *
 * - 宣告本身；
 * - 宣告的計分，沒有時省略；
 * - 補摸，沒有摸牌時省略；
 * - 補摸後的後續處理，沒有時省略。
 *
 * @param playerId 宣告的玩家。
 * @param declaration 宣告本身的事件。
 * @param before 交易前的完整桌況。
 * @param after 交易提交後的完整桌況。
 * @param draw 宣告後的補摸結果。
 * @return 依序排列的事件草稿。
 */
internal fun selfDeclarationHistoryDrafts(
    playerId: Uuid,
    declaration: HistoryEventDraft,
    before: TableState,
    after: TableState,
    draw: SelfDeclarationDraw,
): List<HistoryEventDraft> = buildList {
    add(declaration)
    draw.scoring?.let { add(actionScoredHistoryDraft(it)) }
    if (draw.drawnTiles.isNotEmpty()) {
        add(acceptedActionHistoryDraft(playerId, GameAction.Draw, before, after, draw.drawnTiles.map { it.id }))
    }
    draw.followUp?.let { addAll(it.historyDrafts(playerId, before, after)) }
}
