package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import java.util.UUID

/**
 * 開發工具觀察客戶端套用伺服器確認狀態的探針，例如記錄某個實體在客戶端是否曾被確認顯示。
 *
 * - 對象是只在伺服器確認後才顯示的實體：遊戲管理的骰子、點數面板與一次性的桌上表演。
 * - 在客戶端執行緒、套用同步資料時呼叫，包括開始追蹤時的初始資料與之後的變更；確認狀態是預設值的初始資料不會送來，
 *   所以不會呼叫。
 */
fun interface ClientDisplayConfirmationObserver {
    /**
     * 客戶端套用了一個實體的確認狀態。
     *
     * @param entityId 實體的 UUID。
     * @param confirmed 套用後是否已確認。
     */
    fun confirmationApplied(entityId: UUID, confirmed: Boolean)
}
