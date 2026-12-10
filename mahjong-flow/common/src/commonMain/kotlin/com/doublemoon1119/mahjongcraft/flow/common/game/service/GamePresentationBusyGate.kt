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
     * - 給持有 [excluding] 的寫入核對自己的寫入：只排除這一個預備，其他預備（包括同一場的另一個預備）、排入的呈現與動畫照算。
     *   [excluding] 是這個平台的 [GamePresentationPublisher] 配發的預備。
     * - 預設與 [isBusy] 相同，適用於預備不讓 [isBusy] 忙碌的實作。預備會讓 [isBusy] 忙碌的實作必須覆寫。
     *
     * @param gameId 場地。
     * @param matchId 算預備的場次。
     * @param excluding 不算的預備。null 時每個都算。
     * @return 仍需要等待時為 true。
     */
    fun isBusyFor(gameId: Uuid, matchId: Uuid, excluding: PresentationReservation? = null): Boolean = isBusy(gameId)

    /**
     * 讓對局往下一步推進的寫入是否要等待：[isBusyFor] 為 true，或 [isPresentingContinuingWin] 為 true。
     *
     * - 兩項必須從同一份已發布的狀態判斷，不能在兩次查詢之間漏掉剛開始的呈現。
     * - 呼叫限制與 [isBusyFor] 相同。
     * - 預設依序查詢兩項，適用於狀態不會在兩次查詢之間改變的實作。
     *
     * @param gameId 場地。
     * @param matchId 算預備的場次。
     * @param excluding 不算的預備。null 時每個都算。
     * @return 需要等待時為 true。
     */
    fun isProgressionBusyFor(gameId: Uuid, matchId: Uuid, excluding: PresentationReservation? = null): Boolean = isBusyFor(gameId, matchId, excluding) || isPresentingContinuingWin(gameId)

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
