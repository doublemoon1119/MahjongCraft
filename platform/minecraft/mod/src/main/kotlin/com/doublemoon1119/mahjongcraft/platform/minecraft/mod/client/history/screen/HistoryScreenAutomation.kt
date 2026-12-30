package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplayDrawnTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay.HistoryReplaySeatViewState
import net.minecraft.client.gui.navigation.ScreenRectangle

/**
 * 供開發工具操作牌譜畫面的入口。
 *
 * - 每個操作都與玩家點擊對應的按鈕相同，畫面切換照正式的瀏覽流程進行。
 * - 只在用戶端主執行緒呼叫。
 * - 沒有開啟牌譜瀏覽，或目前頁面不能這樣切換時，操作回傳 false。
 */
@MahjongCraftPlatformApi
interface HistoryScreenAutomation {
    /**
     * 目前牌譜瀏覽的狀態。
     *
     * @return 狀態。沒有開啟牌譜瀏覽時為 null。
     */
    fun automationSnapshot(): HistoryScreenAutomationSnapshot?

    /**
     * 是否有還沒處理的開啟要求。要求在下一個用戶端 tick 結束時處理：開啟牌譜瀏覽，或因連線、畫面已改變而放棄。
     *
     * @return 有還沒處理的開啟要求時為 true。
     */
    fun automationOpenPending(): Boolean

    /**
     * 讓列表顯示所有人的對局，與在篩選條件選擇「全部」相同。需要有查閱全部對局的權限。
     *
     * @return 是否已接受並重新查詢。
     */
    fun automationShowAllMatches(): Boolean

    /**
     * 在列表查詢下一頁，與按下一頁相同。
     *
     * @return 是否已接受查詢；不在列表或沒有下一頁時為 false。
     */
    fun automationNextPage(): Boolean

    /**
     * 開啟一場對局的摘要。對局必須在列表目前這一頁。
     *
     * @param matchId 對局識別碼。
     * @return 是否已切換。
     */
    fun automationOpenSummary(matchId: String): Boolean

    /**
     * 從摘要開啟規則設定。
     *
     * @return 是否已切換。
     */
    fun automationOpenRuleSettings(): Boolean

    /**
     * 從規則設定或單局事件回到摘要。
     *
     * @return 是否已切換。
     */
    fun automationBackToSummary(): Boolean

    /**
     * 從摘要開啟一局的事件。
     *
     * @param roundNumber 摘要中的局序號，從 1 起算。
     * @return 是否已切換。
     */
    fun automationOpenRound(roundNumber: Int): Boolean

    /**
     * 從單局事件開啟某一刻的牌面。
     *
     * @param transactionIndex 這一筆交易完成後的牌面。null 是這一局的初始牌面。
     * @return 是否已切換。
     */
    fun automationOpenRoundState(transactionIndex: Int?): Boolean

    /**
     * 從牌面或回放回到單局事件。
     *
     * @return 是否已切換。
     */
    fun automationBackToRound(): Boolean

    /**
     * 從單局事件開始回放，停在指定步數。
     *
     * @param step 步數：0 是初始牌面，k 是第 k - 1 筆交易完成後。
     * @return 是否已切換。
     */
    fun automationOpenReplay(step: Int): Boolean

    /**
     * 回放跳到指定步數。
     *
     * @param step 步數。
     * @return 是否已接受。
     */
    fun automationReplayTo(step: Int): Boolean

    /**
     * 按下回放的下一步。
     *
     * @return 正在回放畫面時為 true。
     */
    fun automationReplayNext(): Boolean

    /**
     * 改變回放的播放速度，牌的動畫也照這個速度播放。同一次瀏覽中開啟的回放都使用這個速度。
     *
     * @param fastest 是否使用最快的速度；否則恢復一倍速。
     * @return 正在瀏覽牌譜而已改變時為 true。
     */
    fun automationReplaySpeed(fastest: Boolean): Boolean

    /**
     * 從回放開啟顯示設定。
     *
     * @return 是否已切換。
     */
    fun automationOpenReplayVisibility(): Boolean

    /**
     * 從回放開啟音效清單。
     *
     * @return 是否已切換。
     */
    fun automationOpenReplaySounds(): Boolean

    /**
     * 開關回放的宣告語音。
     *
     * @param on 是否播放。
     * @return 正在瀏覽牌譜而已切換時為 true。
     */
    fun automationPlayReplayCalls(on: Boolean): Boolean

    /**
     * 顯示或恢復回放的遊戲面板：顯示時畫出本局資訊與每一家的玩家資訊，不顯示時恢復為預設值。
     *
     * @param shown 是否顯示。
     * @return 正在回放而已切換時為 true。
     */
    fun automationShowReplayPanels(shown: Boolean): Boolean

    /**
     * 改變回放是否顯示牌牆與投影透明牌。
     *
     * @param wall 是否顯示牌牆。
     * @param projection 是否投影透明牌。
     * @return 正在回放而已改變時為 true。
     */
    fun automationShowReplayTiles(wall: Boolean, projection: Boolean): Boolean

    /**
     * 改變回放是否列出聽的牌與標示會放銃的牌。
     *
     * @param waits 是否列出聽的牌。
     * @param dealInTiles 是否標示會放銃的牌。
     * @return 正在回放而已改變時為 true。
     */
    fun automationShowReplayHandAnalysis(waits: Boolean, dealInTiles: Boolean): Boolean

    /**
     * 回放目前這一步列出聽的牌的座位。
     *
     * @return 座位 index。不在回放畫面或沒有列出時為空。
     */
    fun automationReplayWaitingSeats(): Set<Int>

    /**
     * 回放場景上一幀畫出的牌。
     *
     * @return 牌的張數。不在回放畫面或還沒有畫出來時為 null。
     */
    fun automationReplayDrawnTiles(): HistoryReplayDrawnTiles?

    /**
     * 改變回放的視角。
     *
     * @param seat 觀看的玩家初始座位。自由視角為 null。
     * @return 正在回放而已切換時為 true。
     */
    fun automationViewReplaySeat(seat: Int?): Boolean

    /**
     * 回放選某一家的視角時，鏡頭與手牌這一刻的狀態。
     *
     * @return 狀態。不在回放畫面、自由視角或還沒有畫出來時為 null。
     */
    fun automationReplaySeatView(): HistoryReplaySeatViewState?

    /**
     * 回放目前的視角。
     *
     * @return 觀看的玩家初始座位。不在回放畫面或自由視角時為 null。
     */
    fun automationReplayViewedSeat(): Int?

    /**
     * 回放選某一家的視角時，一家玩家資訊面板的中心在畫面的哪裡。
     *
     * @param seat 那一家的初始座位。
     * @return 水平與垂直座標。沒有畫出面板，或面板不在場景範圍內時為 null。
     */
    fun automationReplayPlayerPanelPoint(seat: Int): Pair<Double, Double>?

    /**
     * 某一家的視角中，上一幀畫出的本局資訊與各家資訊的範圍。
     *
     * @return 畫面上的範圍。沒有畫出時為空。
     */
    fun automationReplaySeatPanelAreas(): List<ScreenRectangle>

    /**
     * 回放畫面目前版面中，進度條上代表指定步數的位置。
     *
     * @param step 步數。
     * @return 位置的水平與垂直座標。不在回放畫面時為 null。
     */
    fun automationReplayProgressPoint(step: Int): Pair<Double, Double>?

    /**
     * 回放畫面可以按住轉動場景的位置與自由視角目前的轉動角度。自由視角按左鍵轉動，某一家的視角按右鍵轉動。
     *
     * @return 位置的水平、垂直座標與角度。不在回放畫面或場景中央被蓋住時為 null。
     */
    fun automationReplayScene(): Triple<Double, Double, Float>?

    /**
     * 展開或收起單局桌況畫面的牌牆與保留牌。
     *
     * @param expanded 是否展開。
     * @return 在單局桌況畫面而已切換時為 true。
     */
    fun automationExpandRoundStateWall(expanded: Boolean): Boolean

    /**
     * 單局桌況畫面捲軸滑塊的中心位置與目前的捲動量。
     *
     * @return 位置的水平、垂直座標與捲動量。不在單局桌況畫面或內容不需要捲動時為 null。
     */
    fun automationRoundStateScrollbar(): Triple<Double, Double, Double>?

    /**
     * 打開或收起回放的結算卡片，與按下「結算」或收起按鈕相同。
     *
     * @param shown 是否打開。
     * @return 在回放畫面而已切換時為 true。
     */
    fun automationShowReplaySettlement(shown: Boolean): Boolean

    /**
     * 回放結算卡片在目前這一步有幾頁。
     *
     * @return 頁數。不在回放畫面或還沒有結算時為 0。
     */
    fun automationReplaySettlementPageCount(): Int

    /**
     * 回放結算卡片翻到指定的頁。
     *
     * @param page 頁碼，從 0 起算。
     * @return 在回放畫面而且有這一頁時為 true。
     */
    fun automationShowReplaySettlementPage(page: Int): Boolean

    /**
     * 單局事件頁捲動到指定交易的卡片，讓卡片從可視區頂端開始。
     *
     * @param transactionIndex 交易索引。
     * @return 在單局事件頁、事件已讀完且目前頁面有這筆交易時為 true。
     */
    fun automationScrollRoundEventsTo(transactionIndex: Int): Boolean

    /** 結束牌譜瀏覽並關閉畫面。 */
    fun automationClose()
}
