package com.doublemoon1119.mahjongcraft.flow.common.game.service

import kotlin.uuid.Uuid

/**
 * 查詢平台是否仍在為 `gameId` 呈現需要等待的內容（例如擲骰）。呈現期間，自動操作流程
 * （`GameFlowCoordinator.driveAutomatedPlayers`）不驅動 AI 與強制自動操作玩家，避免遊戲流程搶在呈現之前推進。
 *
 * - [GamePresentationPublisher] 是 flow 通知平台的單向出口。這個介面反過來讓 flow 查詢平台的呈現進度。
 * - flow 只把結果當成是否等待的訊號，不知道呈現的內容。
 * - 實作必須是 best-effort。沒有平台實作或該對局不支援呈現時回傳 `false`（視為不忙碌）。
 *   不能因為查詢失敗就讓自動操作流程卡住。
 */
interface GamePresentationBusyGate {
    /** [gameId] 目前是否仍在呈現需要等待的內容，自動操作流程應該暫停等待。 */
    fun isBusy(gameId: Uuid): Boolean

    /**
     * [gameId] 目前是否仍在呈現需要等待的內容，平台的預備只算屬於 [matchId] 的那些，例如寫入交易自己讀到的對局。
     *
     * - 會在權威狀態的交易內呼叫：只讀已發布的狀態，須快、不可掛起、不得丟錯，不得查詢權威狀態。
     * - 預設與 [isBusy] 相同。
     *
     * @param gameId 場地。
     * @param matchId 算預備的場次。
     * @return 仍需要等待時為 true。
     */
    fun isBusyFor(gameId: Uuid, matchId: Uuid): Boolean = isBusy(gameId)

    /**
     * [gameId] 除了 [reservation] 之外是否仍在呈現需要等待的內容。
     *
     * - 給持有 [reservation] 的寫入核對自己的寫入：只排除這一個預備，其他預備（包括同一場的另一個預備）、排入的呈現與動畫照算。
     * - [reservation] 是這個平台的 [GamePresentationPublisher] 配發的預備。
     * - 預設與 [isBusy] 相同，適用於預備不讓 [isBusy] 忙碌的實作。預備會讓 [isBusy] 忙碌的實作必須覆寫。
     *
     * @param gameId 場地。
     * @param reservation 要排除的預備。
     * @return 排除 [reservation] 之後仍需要等待時為 true。
     */
    fun isBusyExcluding(gameId: Uuid, reservation: PresentationReservation): Boolean = isBusy(gameId)

    /**
     * [gameId] 是否仍在呈現中途胡牌（本局在胡牌後繼續）。
     *
     * 與 [isBusy] 的差異：這段呈現**不**阻擋仍在本局中的玩家繼續摸打，但本局必須等它結束才能換局，否則尚未呈現完的
     * 結算會被下一局的開局呈現取代。因此只有 `GameFlowCoordinator.resumePendingGameTransition` 查詢這一項，
     * `driveAutomatedPlayers` 不查。
     *
     * 預設回傳 `false`。
     */
    fun isPresentingContinuingWin(gameId: Uuid): Boolean = false
}
