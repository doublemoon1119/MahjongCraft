package com.doublemoon1119.mahjongcraft.flow.server.game.reaction

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.AppliedActionScoring
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationWinner
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.SettledWinPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.history.acceptedActionHistoryDraft
import com.doublemoon1119.mahjongcraft.flow.server.game.history.actionScoredHistoryDraft
import com.doublemoon1119.mahjongcraft.flow.server.game.history.winSettlementHistoryDetails
import com.doublemoon1119.mahjongcraft.flow.server.game.history.winSettlementWinningTileId
import com.doublemoon1119.mahjongcraft.flow.server.game.step.DrawFollowUpApplier
import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.module.WinResolutionResult
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 反應視窗（例如捨牌後的鳴牌與榮和、加槓後的搶槓）結算後的共同結果，供採用後記錄歷史與交接胡牌演出。
 *
 * 同一次結算中，取得動作的玩家（鳴牌者或槓的宣告者）與 [ronWinnerIds] 只會有一種有值。
 */
internal interface ReactionWindowResult {
    /** 本次交易提交的權威桌況。 */
    val tableState: TableState

    /** 動作成立後補到的牌。沒有補牌時為空清單。 */
    val drawnTiles: List<IdentifiedTile>

    /** 動作成立當下的點數收付。不收付時為 null。 */
    val scoring: AppliedActionScoring?

    /** 補牌之後的自動處理。沒有補牌時為 null。 */
    val followUp: DrawFollowUpApplier.Result?

    /** 宣告與補牌後的自動處理依先後套用的即時收付。 */
    val actionPayments: List<AppliedActionScoring>
        get() = listOfNotNull(scoring) + followUp?.actionPayments.orEmpty()

    /** 本次榮和成立的贏家識別碼集合。 */
    val ronWinnerIds: Set<Uuid>

    /** 本次榮和使用的牌張識別碼。 */
    val ronWinningTileId: Uuid?

    /** 各榮和贏家的算役結果。 */
    val ronResolutions: Map<Uuid, WinResolutionResult>

    /** 本次榮和所用規則模組的識別碼。 */
    val ruleModuleId: String?

    /** 榮和結算中的放銃者識別碼。 */
    val ronDiscarderId: Uuid?

    /** 同一榮和交易建立的胡牌呈現詳情。 */
    val settlement: WinSettlementPresentationRequest?

    /** 本次結算觸發的途中流局原因。 */
    val abortiveDrawReason: ExhaustiveDrawReason?

    /** 記錄途中流局動作的玩家識別碼。 */
    val abortiveDrawActorId: Uuid?
}

/**
 * 視窗結算後接在結算紀錄之後的歷史：動作者的收付、補牌與補牌後的自動處理，途中流局，以及榮和的胡牌結算。
 *
 * @param claimantId 取得動作的玩家（鳴牌者或槓的宣告者）。沒有成立的動作時為 null，這時不記錄收付與補牌。
 * @param before 交易前的桌況。
 * @param after 交易後的桌況。
 * @return 依序的歷史草稿。
 */
internal fun ReactionWindowResult.resolutionHistoryDrafts(claimantId: Uuid?, before: TableState, after: TableState): List<HistoryEventDraft> = buildList {
    claimantId?.let { actorId ->
        scoring?.let { add(actionScoredHistoryDraft(it)) }
        if (drawnTiles.isNotEmpty()) {
            add(
                element = acceptedActionHistoryDraft(
                    actorPlayerId = actorId,
                    action = GameAction.Draw,
                    before = before,
                    after = after,
                    affectedTileIds = drawnTiles.map { it.id },
                ),
            )
        }
        followUp?.let { addAll(it.historyDrafts(actorId, before, after)) }
    }
    abortiveDrawReason?.let { reason ->
        add(
            element = acceptedActionHistoryDraft(
                actorPlayerId = abortiveDrawActorId,
                action = GameAction.ExhaustiveDraw(reason),
                before = before,
                after = after,
            ),
        )
    }
    settlement?.let { settlement ->
        add(
            element = HistoryEventDraft(
                actorPlayerId = ronDiscarderId,
                fact = HistoryFact.WinSettled(
                    outcomeId = settlement.outcomeId,
                    winDetails = winSettlementHistoryDetails(settlement),
                    responsiblePlayerIds = listOfNotNull(ronDiscarderId),
                    winningTileId = winSettlementWinningTileId(settlement),
                    paymentReasonsByPlayerId = settlement.paymentReasonsByPlayerId,
                ),
                extensionDataUnavailable = settlement.detailsUnavailable,
            ),
        )
    }
}

/**
 * 榮和成立時的胡牌演出內容。多人榮和時打包成同一筆，每位贏家的和牌都是同一張 [ReactionWindowResult.ronWinningTileId]。
 *
 * @param cueResolverRegistry 解析每位贏家的胡牌慶祝 cue。
 * @return 胡牌演出內容。沒有榮和時為 null。
 */
internal fun ReactionWindowResult.settledWinPresentation(cueResolverRegistry: WinCelebrationCueResolverRegistry): SettledWinPresentation? = ronWinningTileId?.let { winningTileId ->
    SettledWinPresentation(
        winnerPlayerIds = ronWinnerIds,
        celebration = WinCelebrationRequest(
            winningTileId = winningTileId,
            isTsumo = false,
            revealsWinnerHands = true,
            winners = ronWinnerIds.map { winnerId ->
                WinCelebrationWinner(
                    seatIndex = tableState.players.indexOfFirst { it.id == winnerId },
                    cueIds = ronResolutions[winnerId]?.let {
                        cueResolverRegistry.resolve(ruleModuleId = ruleModuleId.orEmpty(), result = it.handValueResult)
                    }.orEmpty(),
                )
            },
        ),
        settlement = checkNotNull(settlement),
    )
}
