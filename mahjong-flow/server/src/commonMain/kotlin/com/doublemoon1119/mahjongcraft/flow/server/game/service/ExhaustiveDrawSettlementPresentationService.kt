package com.doublemoon1119.mahjongcraft.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPreparation
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.module.RevealedHandSettlement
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
     * @param reason 本次流局原因。
     * @param tenpaiPlayerIds 一般荒牌流局的聽牌玩家。途中流局，或有玩家收下供託而不顯示聽牌狀態時為 null。
     * @param revealedHands 規則判定可公開的手牌結算資料。
     */
    fun publish(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        previousState: TableState,
        currentState: TableState,
        aiPlayerIds: Set<Uuid>,
        reason: ExhaustiveDrawReason,
        tenpaiPlayerIds: Set<Uuid>?,
        revealedHands: List<RevealedHandSettlement>,
    ) {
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
                    reason = reason,
                    tenpaiPlayerIds = committedTenpaiPlayerIds,
                    revealedHands = committedRevealedHands,
                )
            },
        )
    }
}
