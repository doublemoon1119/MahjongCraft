package com.doublemoon1119.mahjongcraft.flow.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPreparation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.RevealedHandSettlement
import com.doublemoon1119.mahjongcraft.logic.table.RoundTotal
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 把已提交的流局結算交給平台呈現的應用服務。
 *
 * 發布的是準備，不在這裡建立請求：查詢規則模組與排列牌序由平台在處理這次呈現時執行。準備只讀取交出時複製的已提交資料。
 *
 * @property presentationPublisher 發布流局結算呈現。
 * @property moduleRegistry 準備請求時查詢本局的規則模組。
 */
class ExhaustiveDrawSettlementPresentationService(
    private val presentationPublisher: GamePresentationPublisher,
    private val moduleRegistry: MahjongModuleRegistry,
) {
    /**
     * 發布一次統一流局結算呈現。[aiPlayerIds] 為由 AI 操控的玩家。
     *
     * @param gameId 對局識別碼。
     * @param matchId 結算所屬的場次。
     * @param openingGeneration 結算所屬的開局世代，取自產生結算的那次提交。
     * @param previousState 結算前的權威桌況。
     * @param currentState 結算後的權威桌況，也決定結算所屬的局與規則模組。
     * @param aiPlayerIds 由 AI 操控的玩家識別碼。
     * @param reasonId 結束本局的原因 ID，例如規則的流局原因 ID 或強制結束本局的結果 ID。
     * @param tenpaiPlayerIds 一般荒牌流局的聽牌玩家。途中流局，或有玩家收下供託而不顯示聽牌狀態時為 null。
     * @param revealedHands 規則判定可公開的手牌結算資料。
     * @param earlierWinSettlements 本局的胡牌留到本局結束才列出的完整結算，依胡牌先後排列。
     * @param roundTotal 結束本局時算出的整局合計。本局沒有較早列出的胡牌時為 null。
     * @param statusIdsByPlayerId 規則自訂的玩家結算狀態，取代依聽牌判定的狀態。
     * @param paymentReasonsByPlayerId 各玩家因各原因收付的分數，依規則的結算順序排列。
     */
    fun publish(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        previousState: TableState,
        currentState: TableState,
        aiPlayerIds: Set<Uuid>,
        reasonId: String,
        tenpaiPlayerIds: Set<Uuid>?,
        revealedHands: List<RevealedHandSettlement>,
        earlierWinSettlements: List<WinSettlementPresentationRequest>,
        roundTotal: RoundTotal? = null,
        statusIdsByPlayerId: Map<Uuid, String> = emptyMap(),
        paymentReasonsByPlayerId: Map<Uuid, List<SettlementPaymentReason>> = emptyMap(),
    ) {
        val committedStatusIds = statusIdsByPlayerId.toMap()
        val committedPaymentReasons = paymentReasonsByPlayerId.mapValues { (_, reasons) -> reasons.toList() }
        val committedAiPlayerIds = aiPlayerIds.toSet()
        val committedTenpaiPlayerIds = tenpaiPlayerIds?.toSet()
        val committedRevealedHands = revealedHands.map { hand -> hand.copy(waitingTiles = hand.waitingTiles.toSet()) }
        presentationPublisher.publishExhaustiveDrawSettlement(
            gameId = gameId,
            matchId = matchId,
            openingGeneration = openingGeneration,
            roundSerial = currentState.roundSerial,
            preparation = ExhaustiveDrawSettlementPreparation {
                ExhaustiveDrawSettlementPresentationRequestFactory.create(
                    previousState = previousState,
                    currentState = currentState,
                    module = moduleRegistry.getModule(currentState.config),
                    aiPlayerIds = committedAiPlayerIds,
                    reasonId = reasonId,
                    tenpaiPlayerIds = committedTenpaiPlayerIds,
                    revealedHands = committedRevealedHands,
                    earlierWinSettlements = earlierWinSettlements.toList(),
                    roundTotal = roundTotal,
                    statusIdsByPlayerId = committedStatusIds,
                    paymentReasonsByPlayerId = committedPaymentReasons,
                )
            },
        )
    }
}
