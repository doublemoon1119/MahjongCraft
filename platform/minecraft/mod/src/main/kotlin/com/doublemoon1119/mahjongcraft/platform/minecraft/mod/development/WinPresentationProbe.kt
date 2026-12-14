package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import kotlin.uuid.Uuid

/**
 * 開發工具觀察和牌與流局演出步驟的探針，例如記錄步驟有沒有發生，或在某一步丟錯，觀察失敗時的收尾。
 *
 * - 除了 [exhaustiveDrawStarted] 與 [exhaustiveDrawFinished] 另有說明，全部在伺服器執行緒呼叫。[exhaustiveDrawScheduled]、[suppressesExhaustiveDrawCapture] 與
 *   [exhaustiveDrawPublicationFailed] 在流局結算交接時、演出工作之外呼叫，其他都在演出工作之內。
 * - 丟出的例外照呼叫位置原本的錯誤處理，與那一步本身丟錯相同。
 * - 預設什麼都不做。
 */
interface WinPresentationProbe {
    /**
     * 玩家區已排好贏家手牌的理牌，還沒開始倒牌。
     *
     * @param tableId 演出所屬的牌桌。
     * @param tileIds 排入理牌的牌。
     */
    fun afterReorderInstalled(tableId: Uuid, tileIds: List<Uuid>) = Unit

    /**
     * 展示已把一張牌排入隱形，並已記入演出進度。
     *
     * @param tableId 演出所屬的牌桌。
     * @param tileId 被隱形的牌。
     * @param hideStep 排入的隱形步驟物件。
     */
    fun afterShowcaseTileHidden(tableId: Uuid, tileId: Uuid, hideStep: AnimationStep.SetInvisible) = Unit

    /**
     * 收尾即將排入一張牌的恢復可見。
     *
     * @param tableId 演出所屬的牌桌。
     * @param tileId 要恢復可見的牌。
     * @param hideStep 展示排入的隱形步驟物件。
     */
    fun beforeVisibilityRestore(tableId: Uuid, tileId: Uuid, hideStep: AnimationStep.SetInvisible?) = Unit

    /**
     * 和牌演出的收尾已結束，演出工作即將結算。演出或收尾丟出例外而中途結束時也會呼叫。
     *
     * @param tableId 演出所屬的牌桌。
     * @param settlement 這次演出安裝與收尾的內容。
     */
    fun winPresentationSettled(tableId: Uuid, settlement: WinPresentationSettlement) = Unit

    /**
     * 一次流局結算演出已排定，接下來的通知都帶著同一個 [publication]，最後以 [exhaustiveDrawFinished] 結束。
     *
     * @param publication 這次演出。
     */
    fun exhaustiveDrawScheduled(publication: ExhaustiveDrawPublication) = Unit

    /**
     * 流局結算交接時是否不擷取結果票據，讓這次流局照沒有桌子來源處理：不揭曉結果，舞台照常。
     *
     * @param publication 這次演出。
     * @return 不擷取時為 true。
     */
    fun suppressesExhaustiveDrawCapture(publication: ExhaustiveDrawPublication): Boolean = false

    /**
     * 演出佇列開始了這次演出的工作，即將等待呈現的暫停（例如開發工具的閘門），還沒確認局。在執行演出工作的執行緒呼叫。
     *
     * @param publication 這次演出。
     */
    fun exhaustiveDrawStarted(publication: ExhaustiveDrawPublication) = Unit

    /**
     * 即將執行一次流局結算的準備，也就是實際建立一次請求。
     *
     * @param publication 這次演出。
     */
    fun beforeExhaustiveDrawPreparation(publication: ExhaustiveDrawPublication) = Unit

    /**
     * 流局演出本體確認過局之後即將結束，工作還沒結算，忙碌標記還在。本體丟出例外時也會呼叫。
     *
     * @param publication 這次演出。
     */
    fun exhaustiveDrawBodyEnded(publication: ExhaustiveDrawPublication) = Unit

    /**
     * 一次流局結算演出的結果，每次演出只通知一次。
     *
     * - [ExhaustiveDrawOutcome.Failed] 在排定的呼叫內、例外往外丟之前通知。
     * - 其他結果在演出工作結算完成時通知（忙碌標記已放開、已通知結算），可能在完成結算的執行緒呼叫。
     *
     * @param publication 這次演出。
     * @param outcome 結果。
     */
    fun exhaustiveDrawFinished(publication: ExhaustiveDrawPublication, outcome: ExhaustiveDrawOutcome) = Unit

    /**
     * 排定流局結算演出時，在建立 [ExhaustiveDrawPublication] 之前就丟出例外，例外即將往外丟。
     *
     * @param tableId 流局所屬的牌桌。
     * @param failure 丟出的例外。
     */
    fun exhaustiveDrawPublicationFailed(tableId: Uuid, failure: Throwable) = Unit
}
