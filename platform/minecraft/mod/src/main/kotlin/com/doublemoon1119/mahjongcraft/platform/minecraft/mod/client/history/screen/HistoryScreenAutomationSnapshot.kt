package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayTransactionDto

/**
 * 牌譜瀏覽目前的狀態，供開發工具判斷畫面是否已經載入完成。
 *
 * @property page 目前所在的頁面。
 * @property loading 目前頁面是否還在等伺服器回應。
 * @property failed 目前頁面的查詢是否失敗。
 * @property listedMatchIds 列表目前這一頁的對局識別碼。
 * @property participantIds 摘要中全部參與者的識別碼，依摘要的順序。還沒開啟或還沒載入摘要時為空。
 * @property roundCount 摘要中的局數。還沒開啟或還沒載入摘要時為 null。
 * @property replayStep 回放目前的步數：0 是初始牌面，k 是第 k - 1 筆交易完成後。不在回放時為 null。
 * @property replayStepReady 回放目前這一步的牌面是否已經載入。
 * @property replayTransactions 回放這一局的全部交易。全部取得而這局沒有交易時為空；還沒全部取得或不在回放時為 null。
 * @property replayStepFrames 回放目前這一步那筆交易在對局中分成幾段呈現。沒有分段時為 0；牌面還沒載入或不在回放時為 null。
 * @property replaySettledStep 回放場景已經顯示、動畫也播完的步數。還在播放、還沒畫出或不在回放畫面時為 null。
 */
data class HistoryScreenAutomationSnapshot(
    val page: HistoryScreenAutomationPage,
    val loading: Boolean,
    val failed: Boolean,
    val listedMatchIds: List<String>,
    val participantIds: List<String>,
    val roundCount: Int?,
    val replayStep: Int?,
    val replayStepReady: Boolean,
    val replayTransactions: List<HistoryReplayTransactionDto>?,
    val replayStepFrames: Int?,
    val replaySettledStep: Int?,
)
