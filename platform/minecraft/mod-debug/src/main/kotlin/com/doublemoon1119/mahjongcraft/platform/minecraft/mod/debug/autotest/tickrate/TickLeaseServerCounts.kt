package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate

/**
 * 一個租約世代在伺服器那一側的計數，由伺服器主執行緒寫入，封存時讀出。
 *
 * @property opened 窗口是否已開。
 * @property openedAtArrival 開窗那次抵達是這個世代的第幾次抵達；沒有開窗時為 null。
 * @property admitted 開窗之後以窗口序號排程而抵達、准入的刻數。
 * @property completed 准入的刻中，綁定的世界真的推進的刻數。
 * @property sampleMisses 租約擁有中，刻結束之前沒有主迴圈取樣的刻數（取樣 hook 缺失）。
 */
internal data class TickLeaseServerCounts(val opened: Boolean, val openedAtArrival: Long?, val admitted: Long, val completed: Long, val sampleMisses: Long)
