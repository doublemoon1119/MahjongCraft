package com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.jvm.JvmSynthetic
import kotlin.uuid.Uuid

/**
 * 麻將桌控制點持有的 MahjongCraft 狀態。
 *
 * 除穩定 [tableId] 外，也記錄呈現的時間軸：
 *
 * - [presentationBusyUntilGameTime] 是目前所有已排定整桌呈現的最晚結束絕對遊戲時間。
 * - [continuingWinPresentationBusyUntilGameTime] 是中途胡牌演出專用的時間軸，不列入整桌忙碌判定。
 *   已完成本局的玩家播放演出時，其他仍在本局中的玩家能照常行動。
 * - [concurrentPresentationUntilGameTime] 是不擋遊戲流程、與其他演出同時播放的呈現的最晚結束時間，例如玩家一選好就把牌放到
 *   面前。它不列入整桌忙碌判定，但之後排定的整桌呈現等它結束才開始。這條時間軸不存檔：重新載入後桌上的動畫已不存在。
 * - 時間軸各自只會延長，因此同一條上的多筆演出依序播放。桌上的演出略過一段時由 [bringPresentationsForward] 一起提早，
 *   換成另一場對局時由 [beginMatch] 清除。
 * - 查詢時直接與世界時間比較，不需要每 tick 更新。
 * - 桌子 ID 或任一條時間軸改變時呼叫 [busyObserver]。
 *
 * 實作者只建立這份狀態並在存讀檔時轉交給 MahjongCraft。修改與還原由 MahjongCraft 進行。
 *
 * @property markDirty 狀態改變時通知所屬方塊實體需要存檔的動作，通常是方塊實體標記需要存檔的方法，
 *   例如 Minecraft 方塊實體的 `setChanged`。
 */
class MahjongTableControllerState(
    private val markDirty: () -> Unit,
) {
    /** 同時作為等待階段房間 ID 與開局後牌局桌況 ID 的穩定識別碼。 */
    var tableId: Uuid = Uuid.random()
        private set

    /** 整桌呈現保持忙碌的最晚絕對遊戲時間。`0` 代表沒有額外桌級呈現等待。 */
    var presentationBusyUntilGameTime: Long = 0L
        private set

    /** 中途胡牌呈現保持忙碌的最晚絕對遊戲時間。`0` 代表沒有中途胡牌演出等待。 */
    var continuingWinPresentationBusyUntilGameTime: Long = 0L
        private set

    /** 同時播放、不擋遊戲流程的呈現的最晚結束絕對遊戲時間。`0` 代表沒有這類呈現。 */
    var concurrentPresentationUntilGameTime: Long = 0L
        private set

    /** 桌子 ID 或時間軸改變之後呼叫，由 MahjongCraft 設定。在改變狀態的同一個執行緒上呼叫。 */
    @MahjongCraftPlatformApi
    @get:JvmSynthetic
    @set:JvmSynthetic
    var busyObserver: (() -> Unit)? = null

    /** 桌上目前呈現的場次。還沒有呈現過任何一場時為 null。 */
    var presentedMatchId: Uuid? = null
        private set

    /**
     * 存檔中的 MahjongCraft 資料讀不懂時保留的原始內容，由 MahjongCraft 原樣寫回存檔。資料可用時為 null。
     *
     * 例如較新版本寫入的資料：這一版讀不懂，但再用新版開啟時仍可讀取。
     */
    @MahjongCraftPlatformApi
    @get:JvmSynthetic
    var unreadableData: Any? = null
        private set

    /** 存檔中的 MahjongCraft 資料讀不懂。這樣的桌子不參加對局，也不會被當成已經消失的桌子清除對局資料。 */
    val isUnreadable: Boolean
        get() = unreadableData != null

    /**
     * 開始呈現 [matchId] 這一場。
     *
     * - 與目前呈現的場次不同時，改記這一場並清除所有時間軸，舊場排定的等待不延續到新場。
     * - 同一場時不改變任何狀態，同場換局保留原有的等待與接續。
     *
     * @param matchId 開局的場次。
     * @return 換成新的一場時為 `true`。
     */
    @MahjongCraftPlatformApi
    @JvmSynthetic
    fun beginMatch(matchId: Uuid): Boolean {
        if (presentedMatchId == matchId) return false
        presentedMatchId = matchId
        presentationBusyUntilGameTime = 0L
        continuingWinPresentationBusyUntilGameTime = 0L
        concurrentPresentationUntilGameTime = 0L
        markDirty()
        busyObserver?.invoke()
        return true
    }

    /**
     * 以 [currentGameTime] 判斷整桌呈現時間軸是否尚未結束。
     *
     * @param currentGameTime 目前絕對遊戲時間。
     * @return 目前時間早於已排定期限時為 `true`。
     */
    fun isPresenting(currentGameTime: Long): Boolean = currentGameTime < presentationBusyUntilGameTime

    /**
     * 以 [currentGameTime] 判斷中途胡牌呈現時間軸是否尚未結束。
     *
     * @param currentGameTime 目前絕對遊戲時間。
     * @return 目前時間早於已排定期限時為 `true`。
     */
    fun isPresentingContinuingWin(currentGameTime: Long): Boolean = currentGameTime < continuingWinPresentationBusyUntilGameTime

    /**
     * 將整桌呈現時間軸延長到 [endGameTime]，已有更晚結束時間時保留原值。
     *
     * @param endGameTime 新的絕對遊戲時間期限。
     */
    @MahjongCraftPlatformApi
    @JvmSynthetic
    fun extendPresentationUntil(endGameTime: Long) {
        if (endGameTime <= presentationBusyUntilGameTime) return
        presentationBusyUntilGameTime = endGameTime
        markDirty()
        busyObserver?.invoke()
    }

    /**
     * 將中途胡牌呈現時間軸延長到 [endGameTime]，已有更晚結束時間時保留原值。
     *
     * @param endGameTime 新的絕對遊戲時間期限。
     */
    @MahjongCraftPlatformApi
    @JvmSynthetic
    fun extendContinuingWinPresentationUntil(endGameTime: Long) {
        if (endGameTime <= continuingWinPresentationBusyUntilGameTime) return
        continuingWinPresentationBusyUntilGameTime = endGameTime
        markDirty()
        busyObserver?.invoke()
    }

    /**
     * 將同時播放的呈現時間軸延長到 [endGameTime]，已有更晚結束時間時保留原值。不影響整桌忙碌判定，也不需要存檔。
     *
     * @param endGameTime 新的絕對遊戲時間期限。
     */
    @MahjongCraftPlatformApi
    @JvmSynthetic
    fun extendConcurrentPresentationUntil(endGameTime: Long) {
        if (endGameTime > concurrentPresentationUntilGameTime) concurrentPresentationUntilGameTime = endGameTime
    }

    /**
     * 收回呈現時間軸：桌上的演出已被清除時呼叫，例如重建桌面之後。期限已過時不改變。
     *
     * @param currentGameTime 目前的絕對遊戲時間。
     */
    @MahjongCraftPlatformApi
    @JvmSynthetic
    fun endPresentations(currentGameTime: Long) {
        concurrentPresentationUntilGameTime = minOf(concurrentPresentationUntilGameTime, currentGameTime)
        if (presentationBusyUntilGameTime <= currentGameTime && continuingWinPresentationBusyUntilGameTime <= currentGameTime) return
        presentationBusyUntilGameTime = minOf(presentationBusyUntilGameTime, currentGameTime)
        continuingWinPresentationBusyUntilGameTime = minOf(continuingWinPresentationBusyUntilGameTime, currentGameTime)
        markDirty()
        busyObserver?.invoke()
    }

    /**
     * 桌上的演出略過一段時，把還沒到的時間軸一起提早 [ticks]，最早提早到 [currentGameTime]。已過時的時間軸不變。
     *
     * @param currentGameTime 目前的絕對遊戲時間。
     * @param ticks 提早多少 tick，大於 0。
     */
    @MahjongCraftPlatformApi
    @JvmSynthetic
    fun bringPresentationsForward(currentGameTime: Long, ticks: Long) {
        require(ticks > 0L) { "Presentations can only be brought forward" }

        fun forward(until: Long): Long = if (until <= currentGameTime) until else maxOf(currentGameTime, until - ticks)
        concurrentPresentationUntilGameTime = forward(concurrentPresentationUntilGameTime)
        if (presentationBusyUntilGameTime <= currentGameTime && continuingWinPresentationBusyUntilGameTime <= currentGameTime) return
        presentationBusyUntilGameTime = forward(presentationBusyUntilGameTime)
        continuingWinPresentationBusyUntilGameTime = forward(continuingWinPresentationBusyUntilGameTime)
        markDirty()
        busyObserver?.invoke()
    }

    /**
     * 以存檔內容還原狀態並清除讀不懂的標記，不通知方塊實體存檔，但會呼叫 [busyObserver]。
     *
     * @param tableId 存檔中的桌子 ID。null 表示存檔沒有可用的 ID，保留目前的 ID。
     * @param presentationBusyUntilGameTime 存檔中的整桌呈現期限。
     * @param continuingWinPresentationBusyUntilGameTime 存檔中的中途胡牌呈現期限。
     * @param presentedMatchId 存檔中呈現的場次。
     */
    @MahjongCraftPlatformApi
    @JvmSynthetic
    fun restore(
        tableId: Uuid?,
        presentationBusyUntilGameTime: Long,
        continuingWinPresentationBusyUntilGameTime: Long,
        presentedMatchId: Uuid?,
    ) {
        if (tableId != null) this.tableId = tableId
        this.presentationBusyUntilGameTime = presentationBusyUntilGameTime
        this.continuingWinPresentationBusyUntilGameTime = continuingWinPresentationBusyUntilGameTime
        this.presentedMatchId = presentedMatchId
        unreadableData = null
        busyObserver?.invoke()
    }

    /**
     * 存檔中的資料讀不懂時保留原始內容，不通知方塊實體存檔。其他狀態維持原樣。
     *
     * @param original 原樣寫回存檔的內容。
     */
    @MahjongCraftPlatformApi
    @JvmSynthetic
    fun keepUnreadable(original: Any) {
        unreadableData = original
    }
}
