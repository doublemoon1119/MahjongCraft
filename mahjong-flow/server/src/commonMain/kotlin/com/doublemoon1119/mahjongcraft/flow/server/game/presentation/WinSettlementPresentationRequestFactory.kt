package com.doublemoon1119.mahjongcraft.flow.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PaymentReasonOutcomeDetail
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
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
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
            paymentReasonsByPlayerId = (outcome.extensionDetail as? PaymentReasonOutcomeDetail)?.paymentReasonIdsByPlayerId.orEmpty()
                .mapValues { (payerId, reasonId) -> listOf(SettlementPaymentReason(reasonId, outcome.scoreDeltas.getValue(payerId))) },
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
     * @param extraPaymentReasons 同一次結算的其他收付依原因拆開的結果，例如供託、連莊點數與規則的額外收付。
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
        extraPaymentReasons: Map<Uuid, List<SettlementPaymentReason>>,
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
            paymentReasonsByPlayerId = itemizePayments(currentState, module, responsiblePlayerId, resolutions, extraPaymentReasons),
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
     * 依原因逐筆列出每位玩家這次的收付：先列和牌點數，再列 [extraPaymentReasons]。
     *
     * - 和牌者收到的點數列在規則的和牌原因下；一般付款者付出的點數在榮和時列為放槍，自摸時列為被自摸，見
     *   [MahjongRuleModule.settlementPaymentReasonIds]。
     * - 結算給了付款原因的付款者（例如包牌）改列在那個原因下。
     * - 榮和時放槍者以外沒有指定原因的付款者列在和牌原因下。
     * - 同一位玩家同一個原因的金額合成一筆，例如一炮多響時付給幾家的點數；合計為 0 的原因不列出。
     * - 只有和牌、放槍或被自摸其中一筆的玩家不列出：那一筆就是分數變化本身，列出來沒有多的資訊。
     * - 贏家依頭跳順位（從 [responsiblePlayerId] 起算、座位順序最先輪到）處理，決定同一位玩家各原因出現的順序。
     *   沒有 [responsiblePlayerId] 時依 [resolutions] 的順序。
     *
     * @param state 胡牌結算後的權威桌況。
     * @param module 對局採用的規則模組。
     * @param responsiblePlayerId 頭跳順位的起點。沒有責任支付者時為 null。
     * @param resolutions 各贏家的結算結果。
     * @param extraPaymentReasons 同一次結算的其他收付，例如供託、連莊點數與規則的額外收付。
     * @return 需要逐筆說明的玩家依原因列出的收付。
     */
    internal fun itemizePayments(
        state: TableState,
        module: MahjongRuleModule<*>,
        responsiblePlayerId: Uuid?,
        resolutions: Map<Uuid, WinResolutionResult>,
        extraPaymentReasons: Map<Uuid, List<SettlementPaymentReason>>,
    ): Map<Uuid, List<SettlementPaymentReason>> {
        val winnersInPriority = responsiblePlayerId?.let { fromId ->
            val fromSeat = state.players.indexOfFirst { it.id == fromId }
            val seatCount = state.players.size
            resolutions.keys.sortedBy { winnerId -> (state.players.indexOfFirst { it.id == winnerId } - fromSeat + seatCount) % seatCount }
        } ?: resolutions.keys.toList()
        val reasonIds = module.settlementPaymentReasonIds
        val winReasonId = reasonIds.win
        val amounts = linkedMapOf<Uuid, LinkedHashMap<String, Long>>()
        fun add(playerId: Uuid, reasonId: String, amount: Long) {
            val byReason = amounts.getOrPut(playerId) { linkedMapOf() }
            byReason[reasonId] = (byReason[reasonId] ?: 0L) + amount
        }
        winnersInPriority.forEach { winnerId ->
            val settlement = resolutions.getValue(winnerId).settlement
            add(winnerId, winReasonId, settlement.totalGained.toLong())
            settlement.paymentsByPlayerId.forEach { (payerId, amount) ->
                val plainReasonId = when (responsiblePlayerId) {
                    null -> reasonIds.selfDrawnOn
                    payerId -> reasonIds.dealIn
                    else -> winReasonId
                }
                add(payerId, settlement.paymentReasonIdsByPlayerId[payerId] ?: plainReasonId, -amount.toLong())
            }
        }
        extraPaymentReasons.forEach { (playerId, reasons) -> reasons.forEach { add(playerId, it.reasonId, it.amount.toLong()) } }
        return amounts.mapValues { (_, byReason) ->
            byReason.filterValues { it != 0L }.map { (reasonId, amount) -> SettlementPaymentReason(reasonId, amount.toInt()) }
        }.filterValues { reasons -> reasons.isNotEmpty() && reasons.singleOrNull()?.reasonId !in reasonIds.winPayments }
    }
}
