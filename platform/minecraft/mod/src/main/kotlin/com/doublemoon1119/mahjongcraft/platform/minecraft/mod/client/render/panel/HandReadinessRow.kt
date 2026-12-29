package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

import net.minecraft.network.chat.Component

/** 玩家資訊中關於聽的牌的一列。 */
sealed interface HandReadinessRow {
    /**
     * 一行狀態，例如日麻的振聽。
     *
     * @property text 狀態文字。
     * @property color ARGB 顏色。
     */
    class Status(val text: Component, val color: Int) : HandReadinessRow

    /**
     * 一列聽的牌。
     *
     * @property tiles 這一列聽的牌。
     */
    class Waits(val tiles: List<Tile>) : HandReadinessRow {
        /** 牌面下方是否有剩餘張數。 */
        val hasCounts: Boolean = tiles.any { it.count != null }
    }

    /**
     * 一張聽的牌。
     *
     * @property assetKey 牌面資源鍵。
     * @property count 剩餘張數。不知道時為 null。
     * @property color 剩餘張數的 ARGB 顏色。
     */
    class Tile(val assetKey: String, val count: String?, val color: Int)
}
