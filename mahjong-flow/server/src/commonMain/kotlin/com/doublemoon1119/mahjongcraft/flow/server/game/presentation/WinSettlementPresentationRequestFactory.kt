package com.doublemoon1119.mahjongcraft.flow.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ResolvedRoundOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementWinnerPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.roundRanksByPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.service.toPresentation
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.toValue
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.WinResolutionResult
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/** 建立胡牌詳情與共用分數排行的權威快照。 */
object WinSettlementPresentationRequestFactory {
    /**
     * 建立不偽造翻符或胡牌張的 win-equivalent 特殊 outcome request。
     * 規則專屬欄位交由 [detailResolverRegistry] 解析。沒有解析器、不支援該結果或解析失敗時，詳情欄位為空，
     * 但贏家、分數與名次仍照常保留。解析失敗時標記 [WinSettlementPresentationRequest.detailsUnavailable]。
     * [aiPlayerIds] 為由 AI 操控的玩家。
     *
     * @param previousState 特殊結算前的權威桌況。
     * @param outcome 已完成結算的特殊回合結果。
     * @param module 本局使用的規則模組。
     * @param aiPlayerIds 由 AI 操控的玩家識別碼。
     * @param detailResolverRegistry 解析規則專屬結算詳情的註冊表。
     * @param revealsWinnerHands 是否攤開贏家的手牌。不攤牌時贏家的立牌與副露都不列入，結算面板與對局紀錄都看不到。
     * @return 特殊胡牌等價結果的呈現請求。
     */
    fun createSpecialOutcome(
        previousState: TableState,
        outcome: ResolvedRoundOutcome,
        module: MahjongRuleModule<*>,
        aiPlayerIds: Set<Uuid>,
        detailResolverRegistry: WinSettlementDetailResolverRegistry,
        revealsWinnerHands: Boolean,
    ): WinSettlementPresentationRequest {
        val currentState = outcome.settledTableState
        val previousRanks = roundRanksByPlayer(previousState, module)
        val currentRanks = roundRanksByPlayer(currentState, module)
        val resolvedFields = detailResolverRegistry.resolveSpecialOutcome(module.id, currentState, outcome)
        val detailFields = resolvedFields.orEmpty()
        return WinSettlementPresentationRequest(
            outcomeId = outcome.id,
            ruleModuleId = module.id,
            isTsumo = outcome.responsiblePlayerIds.isEmpty(),
            winners = outcome.beneficiaryPlayerIds.map { winnerId ->
                val player = currentState.players.first { it.id == winnerId }
                WinSettlementWinnerPresentation(
                    playerId = winnerId,
                    seatIndex = currentState.players.indexOf(player),
                    responsiblePlayerId = outcome.responsiblePlayerIds.singleOrNull(),
                    totalScore = outcome.scoreDeltas.getValue(winnerId),
                    standingTileIds = if (revealsWinnerHands) sortedStandingTileIds(player.hand, module) else emptyList(),
                    // 和牌時整手公開，暗槓照公開形式呈現。
                    melds = if (revealsWinnerHands) player.hand.melds.map { it.toPresentation(revealsClosedKanTiles = true) } else emptyList(),
                    winningTileId = null,
                    detailFields = detailFields,
                )
            },
            detailsUnavailable = resolvedFields == null,
            ranking = ScoreRankingPresentation(
                players = currentState.players.mapIndexed { seatIndex, player ->
                    val previous = previousState.players.first { it.id == player.id }
                    ScoreRankingPlayer(
                        playerId = player.id,
                        seatIndex = seatIndex,
                        isAi = player.id in aiPlayerIds,
                        previousScore = previous.score,
                        currentScore = player.score,
                        previousRank = previousRanks.getValue(player.id),
                        currentRank = currentRanks.getValue(player.id),
                    )
                },
            ),
        )
    }

    /**
     * 建立一般自摸／榮和 request。規則專屬欄位交由 [detailResolverRegistry] 解析。沒有解析器或解析失敗時，
     * 詳情欄位為空，但共用的贏家、分數、名次與付款資料仍照常建立。任一贏家解析失敗時標記
     * [WinSettlementPresentationRequest.detailsUnavailable]。[aiPlayerIds] 為由 AI 操控的玩家。
     *
     * @param previousState 胡牌結算前的權威桌況。
     * @param currentState 胡牌結算後的權威桌況。
     * @param module 本局使用的規則模組。
     * @param aiPlayerIds 由 AI 操控的玩家識別碼。
     * @param outcomeId 胡牌結果識別碼。
     * @param isTsumo 是否為自摸。
     * @param winningTileId 本次胡牌使用的牌識別碼。
     * @param responsiblePlayerId 負責支付的玩家。沒有時為 null。
     * @param resolutions 各贏家的規則結算結果。
     * @param detailResolverRegistry 解析規則專屬結算詳情的註冊表。
     * @return 一般胡牌的呈現請求。
     */
    fun create(
        previousState: TableState,
        currentState: TableState,
        module: MahjongRuleModule<*>,
        aiPlayerIds: Set<Uuid>,
        outcomeId: String,
        isTsumo: Boolean,
        winningTileId: Uuid,
        responsiblePlayerId: Uuid?,
        resolutions: Map<Uuid, WinResolutionResult>,
        detailResolverRegistry: WinSettlementDetailResolverRegistry,
    ): WinSettlementPresentationRequest {
        val previousRanks = roundRanksByPlayer(previousState, module)
        val currentRanks = roundRanksByPlayer(currentState, module)
        val resolvedFields = resolutions.mapValues { (winnerId, resolution) ->
            detailResolverRegistry.resolve(module.id, currentState, winnerId, responsiblePlayerId, resolution.handValueResult)
        }
        return WinSettlementPresentationRequest(
            outcomeId = outcomeId,
            ruleModuleId = module.id,
            isTsumo = isTsumo,
            winners = resolutions.map { (winnerId, resolution) ->
                val player = currentState.players.first { it.id == winnerId }
                WinSettlementWinnerPresentation(
                    playerId = winnerId,
                    seatIndex = currentState.players.indexOf(player),
                    responsiblePlayerId = responsiblePlayerId,
                    totalScore = resolution.totalGained,
                    standingTileIds = sortedStandingTileIds(player.hand, module).filterNot { it == winningTileId },
                    // 和牌時整手公開，暗槓照公開形式呈現。
                    melds = player.hand.melds.map { it.toPresentation(revealsClosedKanTiles = true) },
                    winningTileId = winningTileId,
                    detailFields = resolvedFields.getValue(winnerId).orEmpty(),
                )
            },
            ranking = ScoreRankingPresentation(
                players = currentState.players.mapIndexed { seatIndex, player ->
                    val previous = previousState.players.first { it.id == player.id }
                    ScoreRankingPlayer(
                        playerId = player.id,
                        seatIndex = seatIndex,
                        isAi = player.id in aiPlayerIds,
                        previousScore = previous.score,
                        currentScore = player.score,
                        previousRank = previousRanks.getValue(player.id),
                        currentRank = currentRanks.getValue(player.id),
                    )
                },
            ),
            paymentReasonIdsByPlayerId = mergePaymentReasons(currentState, responsiblePlayerId, resolutions),
            detailsUnavailable = resolvedFields.values.any { it == null },
        )
    }

    /**
     * 依規則牌序建立立牌 ID 快照，不改動權威手牌順序或摸牌張。
     *
     * @param hand 含立牌及獨立摸牌張的權威手牌。
     * @param module 提供牌序的規則模組。
     * @return 依規則牌序排列的立牌 ID。不包含副露牌。
     */
    private fun sortedStandingTileIds(hand: Hand, module: MahjongRuleModule<*>): List<Uuid> = hand.standingTiles
        .sortedWith(compareBy(module.tileOrder.valueOrder) { it.toValue() })
        .map { it.id }

    /**
     * 合併各贏家結算給出的付款原因。
     *
     * 同一位玩家被多位贏家標上不同原因時，取頭跳順位較前（從 [responsiblePlayerId] 起算、座位順序最先
     * 輪到）的贏家給出的原因。沒有 [responsiblePlayerId] 時依 [resolutions] 的順序。
     *
     * @param state 胡牌結算後的權威桌況。
     * @param responsiblePlayerId 頭跳順位的起點。沒有責任支付者時為 null。
     * @param resolutions 各贏家的結算結果。
     * @return 每位付款者對應的第一個結算原因識別碼。
     */
    internal fun mergePaymentReasons(
        state: TableState,
        responsiblePlayerId: Uuid?,
        resolutions: Map<Uuid, WinResolutionResult>,
    ): Map<Uuid, String> {
        val winnersInPriority = responsiblePlayerId?.let { fromId ->
            val fromSeat = state.players.indexOfFirst { it.id == fromId }
            val seatCount = state.players.size
            resolutions.keys.sortedBy { winnerId -> (state.players.indexOfFirst { it.id == winnerId } - fromSeat + seatCount) % seatCount }
        } ?: resolutions.keys.toList()
        val reasons = linkedMapOf<Uuid, String>()
        winnersInPriority.forEach { winnerId ->
            resolutions.getValue(winnerId).settlement.paymentReasonIdsByPlayerId.forEach { (playerId, reasonId) ->
                reasons.putIfAbsent(playerId, reasonId)
            }
        }
        return reasons
    }
}
