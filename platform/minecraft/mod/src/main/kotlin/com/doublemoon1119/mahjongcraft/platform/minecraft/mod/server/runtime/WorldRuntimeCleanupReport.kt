package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi

/**
 * 一次開啟存檔清理完成時的結果，只含純值。
 *
 * @property scopeId 這次開啟的 Koin scope ID。沒有 scope 時為 null。
 * @property removedFromHolder 清理時是否由它自己從 [WorldRuntimeHolder] 撤除；已被取代或從未發布時為 false。
 * @property scopeRetained 清理後 Koin 是否仍保留這個 scope ID。
 * @property failures 補償與 scope 關閉失敗的摘要，依發生順序。
 * @property lifecycleFailures 同一次生命週期處理中、清理之前已收集的失敗摘要，例如停止步驟的失敗，依發生順序。
 */
@MahjongCraftInternalApi
data class WorldRuntimeCleanupReport(
    val scopeId: String?,
    val removedFromHolder: Boolean,
    val scopeRetained: Boolean,
    val failures: List<String>,
    val lifecycleFailures: List<String>,
)
