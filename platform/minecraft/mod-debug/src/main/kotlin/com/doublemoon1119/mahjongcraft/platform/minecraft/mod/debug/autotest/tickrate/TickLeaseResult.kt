package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate

/**
 * 一個刻速租約世代的終止結果。第一個寫入的結果保留，之後不改寫。
 *
 * @property outcome 刻速最後的處置。
 * @property interference 封存之前第一次偵測到的干擾；沒有時為 null。
 * @property server 封存時的伺服器計數；沒有封存（例如取得就失敗）時為 null。
 * @property acquireError 取得時的例外說明；沒有時為 null。
 * @property cleanupError 改回時的例外說明；沒有時為 null。
 */
internal data class TickLeaseResult(
    val outcome: TickLeaseOutcome,
    val interference: String?,
    val server: TickLeaseServerCounts?,
    val acquireError: String?,
    val cleanupError: String?,
)
