package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import kotlin.uuid.Uuid

/**
 * 開發工具觀察和牌與流局演出步驟的探針，例如記錄步驟有沒有發生，或在某一步丟錯，觀察失敗時的收尾。
 *
 * - 全部在伺服器執行緒呼叫。[suppressesExhaustiveDrawCapture] 在流局結算交接時、演出工作之外呼叫，其他都在演出工作之內。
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
     * 流局結算交接時是否不擷取結果票據，讓這次流局照沒有桌子來源處理：不揭曉結果，舞台照常。
     *
     * @param tableId 流局所屬的牌桌。
     * @return 不擷取時為 true。
     */
    fun suppressesExhaustiveDrawCapture(tableId: Uuid): Boolean = false

    /**
     * 即將執行一次流局結算的準備，也就是實際建立一次請求。
     *
     * @param tableId 流局所屬的牌桌。
     */
    fun beforeExhaustiveDrawPreparation(tableId: Uuid) = Unit

    /**
     * 流局演出工作即將結算。
     *
     * @param tableId 流局所屬的牌桌。
     * @param captured 交接時是否擷取到結果票據。
     * @param prepared 是否準備好流局結算。
     * @param staged 是否生成了流局舞台。
     */
    fun exhaustiveDrawSettled(tableId: Uuid, captured: Boolean, prepared: Boolean, staged: Boolean) = Unit
}
