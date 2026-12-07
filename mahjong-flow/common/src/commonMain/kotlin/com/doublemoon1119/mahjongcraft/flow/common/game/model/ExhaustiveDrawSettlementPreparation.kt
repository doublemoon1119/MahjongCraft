package com.doublemoon1119.mahjongcraft.flow.common.game.model

/**
 * 一次流局結算呈現的準備：保存已提交的結算資料，需要時才建立 [ExhaustiveDrawSettlementPresentationRequest]。
 *
 * - 建立請求會查詢規則模組並依它的牌序排列公開的牌與聽牌，可能丟出例外。
 * - 發布端不執行準備，由平台在處理這次呈現時呼叫 [prepare]；丟錯時由平台記錄並略過這次呈現。
 */
fun interface ExhaustiveDrawSettlementPreparation {
    /**
     * 建立流局結算呈現請求。
     *
     * @return 依已提交的結算資料建立的請求。
     */
    fun prepare(): ExhaustiveDrawSettlementPresentationRequest
}
