package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate

/**
 * 一個刻速租約在用戶端那一側的計數，在用戶端要求結束時讀出。
 *
 * @property fastConversions 以租約間隔換算的幀數（含確認的第一幀）。
 * @property blockedConversions 柵欄擋下、改用原版間隔的幀數。
 * @property admittedBatches 准入的批次數（窗口已開、不是確認的第一幀）。
 * @property requestedTicks 准入批次要求的刻數。
 * @property executedTicks 准入批次實際執行的用戶端刻數。
 * @property overCapTicks 准入批次超過原版每幀 10 刻上限而丟掉的刻數。
 * @property truncatedTicks 批次執行中租約失效或身分改變而截掉的刻數（要求結束之前）。
 * @property inFlightAdmittedTicks 要求結束時這一幀准入而還沒執行的刻數；之後因租約已結束而截掉，不算在 [truncatedTicks]。
 * @property completions 准入的刻中，綁定的世界時間真的推進的刻數。
 * @property hookMismatches 各 hook 與它的獨立觀察對不上的次數，依 hook 名稱；空的表示都對得上。
 * @property hookCalls 各 hook 在即時計時器或綁定世界上被呼叫的次數，依 hook 名稱。
 */
internal data class AutotestClientTickCounts(
    val fastConversions: Long,
    val blockedConversions: Long,
    val admittedBatches: Long,
    val requestedTicks: Long,
    val executedTicks: Long,
    val overCapTicks: Long,
    val truncatedTicks: Long,
    val inFlightAdmittedTicks: Long,
    val completions: Long,
    val hookMismatches: Map<String, Long>,
    val hookCalls: Map<String, Long>,
)
