package com.doublemoon1119.mahjongcraft.flow.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawHandDisclosure
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPlayerPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.concludedDrawOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.roundRanksByPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.BuiltInExhaustiveDrawSettlementStatusIds
import com.doublemoon1119.mahjongcraft.logic.base.platform.PublicHandOrder
import com.doublemoon1119.mahjongcraft.logic.base.toValue
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.RevealedHandSettlement
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundTotal
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/** 建立規則中立的流局結算資料。 */
object ExhaustiveDrawSettlementPresentationRequestFactory {
    /**
     * 流局時公開手牌的玩家：本局沒有先胡牌退場、規則判定可以公開，而且手牌中已經有公開的牌。其他玩家的手牌蓋起來。
     * 對局中的流局演出與牌譜回放都依這份結果決定誰攤牌。
     *
     * @param state 流局結算後的權威桌況。
     * @param revealedHands 規則判定可公開的手牌結算資料。
     * @return 公開手牌的玩家識別碼。
     */
    fun revealedHandPlayerIds(state: TableState, revealedHands: List<RevealedHandSettlement>): Set<Uuid> {
        val revealable = revealedHands.mapTo(mutableSetOf()) { it.playerId }
        return state.players.filter { player ->
            player.id !in state.finishedPlayerIds &&
                player.id in revealable &&
                player.hand.allTiles.any { it.id in state.publicTileEvidenceIds }
        }.mapTo(mutableSetOf()) { it.id }
    }

    /**
     * 依結算前後桌況及規則公開結果建立 request。本局較早有人胡牌時，排行與收付改成整局合計，見 [RoundEndScoreTotal]。
     *
     * [tenpaiPlayerIds] 為 null 時不顯示聽牌／未聽狀態：途中流局，或一般荒牌流局有玩家收下供託時。[aiPlayerIds] 為由 AI 操控的玩家。
     *
     * @param previousState 結算前的權威桌況。
     * @param currentState 結算後的權威桌況。
     * @param module 本局使用的規則模組，提供牌序及排行規則。
     * @param aiPlayerIds 由 AI 操控的玩家識別碼。
     * @param reasonId 結束本局的原因 ID，例如規則的流局原因 ID 或強制結束本局的結果 ID。
     * @param tenpaiPlayerIds 一般荒牌流局的聽牌玩家。途中流局，或有玩家收下供託而不顯示聽牌狀態時為 null。
     * @param revealedHands 規則判定可公開的手牌結算資料。
     * @param earlierWinSettlements 本局的胡牌留到本局結束才列出的完整結算，依胡牌先後排列。
     * @param roundTotal 結束本局時算出的整局合計。本局沒有較早列出的胡牌時為 null。
     * @param statusIdsByPlayerId 規則自訂的玩家結算狀態，取代依聽牌判定的狀態。
     * @param paymentReasonsByPlayerId 各玩家因各原因收付的分數，依規則的結算順序排列。
     * @return 供後續發布的流局結算資料。
     */
    fun create(
        previousState: TableState,
        currentState: TableState,
        module: MahjongRuleModule<*>,
        aiPlayerIds: Set<Uuid>,
        reasonId: String,
        tenpaiPlayerIds: Set<Uuid>?,
        revealedHands: List<RevealedHandSettlement>,
        earlierWinSettlements: List<WinSettlementPresentationRequest>,
        roundTotal: RoundTotal? = null,
        statusIdsByPlayerId: Map<Uuid, String> = emptyMap(),
        paymentReasonsByPlayerId: Map<Uuid, List<SettlementPaymentReason>> = emptyMap(),
    ): ExhaustiveDrawSettlementPresentationRequest {
        val previousRanks = roundRanksByPlayer(previousState, module)
        val currentRanks = roundRanksByPlayer(currentState, module)
        val revealedByPlayer = revealedHands.associateBy { it.playerId }
        val revealingPlayerIds = revealedHandPlayerIds(currentState, revealedHands)

        val request = ExhaustiveDrawSettlementPresentationRequest(
            reasonId = reasonId,
            afterWins = currentState.concludedDrawOutcome()?.classification == RoundCompletionClassification.WALL_EXHAUSTED_AFTER_WINS,
            earlierWinSettlements = earlierWinSettlements,
            players = currentState.players.mapIndexed { seatIndex, player ->
                val previousPlayer = previousState.players.first { it.id == player.id }
                val reveal = revealedByPlayer[player.id]
                val revealedTileIds = player.hand.allTiles
                    .map { it.id }
                    .filter { it in currentState.publicTileEvidenceIds }
                val standingTileIds = player.hand.standingTiles.map { it.id }
                val fullyRevealedStandingHand = standingTileIds.all { it in currentState.publicTileEvidenceIds }
                // 本局已經胡牌退場的玩家（見 TableState.finishedPlayerIds）只保留分數排行的那一列：
                // 手牌在他胡牌時就已經收尾，這裡不能再要求公開一次，也不該被標成聽牌／不聽——
                // 他根本沒有參與這次流局。
                val isFinished = player.id in currentState.finishedPlayerIds
                val handDisclosure = when {
                    player.id !in revealingPlayerIds -> ExhaustiveDrawHandDisclosure.CONCEALED
                    tenpaiPlayerIds != null && player.id in tenpaiPlayerIds -> ExhaustiveDrawHandDisclosure.TENPAI
                    else -> ExhaustiveDrawHandDisclosure.PROOF
                }
                ExhaustiveDrawSettlementPlayerPresentation(
                    ranking = ScoreRankingPlayer(
                        playerId = player.id,
                        seatIndex = seatIndex,
                        isAi = player.id in aiPlayerIds,
                        previousScore = previousPlayer.score,
                        currentScore = player.score,
                        previousRank = previousRanks.getValue(player.id),
                        currentRank = currentRanks.getValue(player.id),
                    ),
                    seatWind = player.seatWind,
                    // 只取立牌：副露是公開資訊，蓋起來既不合規則，也會摧毀既有的牌面、橫置方向與
                    // 加槓疊牌版面（這個欄位的契約本來就寫明不含副露）。
                    handTileIds = if (isFinished) {
                        emptyList()
                    } else if (!fullyRevealedStandingHand) {
                        PublicHandOrder.arrange(player.hand.tiles.map { it.id })
                    } else {
                        player.hand.tiles
                            .sortedWith(compareBy(module.tileOrder.valueOrder) { it.toValue() })
                            .map { it.id }
                    },
                    drawnTileId = player.hand.lastDrawn?.id?.takeUnless { isFinished },
                    handDisclosure = handDisclosure,
                    revealedHandTileIds = if (handDisclosure == ExhaustiveDrawHandDisclosure.CONCEALED) {
                        emptyList()
                    } else {
                        revealedTileIds
                    },
                    waitingTiles = if (handDisclosure == ExhaustiveDrawHandDisclosure.CONCEALED) {
                        emptyList()
                    } else {
                        reveal?.waitingTiles.orEmpty().sortedWith(module.tileOrder)
                    },
                    statusId = when {
                        isFinished -> null
                        player.id in statusIdsByPlayerId -> statusIdsByPlayerId.getValue(player.id)
                        tenpaiPlayerIds != null && player.id in tenpaiPlayerIds && reveal != null ->
                            BuiltInExhaustiveDrawSettlementStatusIds.TENPAI
                        tenpaiPlayerIds != null && player.id !in tenpaiPlayerIds ->
                            BuiltInExhaustiveDrawSettlementStatusIds.NOTEN
                        reveal != null -> BuiltInExhaustiveDrawSettlementStatusIds.DRAW_DECLARATION
                        else -> null
                    },
                    paymentReasons = paymentReasonsByPlayerId[player.id].orEmpty(),
                )
            },
        )
        return RoundEndScoreTotal.ofDraw(request, roundTotal)
    }
}
