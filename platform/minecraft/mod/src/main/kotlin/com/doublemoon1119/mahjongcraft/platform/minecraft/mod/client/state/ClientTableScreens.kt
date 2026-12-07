package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state

import kotlin.uuid.Uuid

/** 桌子內容改變時開關麻將桌畫面的動作，與畫面的實作分開以便測試。 */
interface ClientTableScreens {
    /**
     * 開啟指定桌子的房間畫面。另有房間畫面或以房間為返回目標的規則目錄開著時不開。
     *
     * @param tableId 桌子 UUID。
     */
    fun openRoom(tableId: Uuid)

    /**
     * 關閉屬於指定桌子的房間畫面，以及以它為返回目標的規則目錄畫面。
     *
     * @param tableId 桌子 UUID。
     */
    fun closeFor(tableId: Uuid)
}
