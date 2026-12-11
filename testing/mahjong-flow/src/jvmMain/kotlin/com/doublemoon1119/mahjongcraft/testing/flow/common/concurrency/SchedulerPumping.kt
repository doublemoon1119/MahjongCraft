package com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency

import kotlinx.coroutines.test.TestCoroutineScheduler

/**
 * 反覆執行排程器上已到期的工作，直到 [condition] 成立；不推進虛擬時間。
 *
 * - 用在真實執行緒會把工作排進這個排程器的測試，例如呼叫端的時限在排程器上、競爭的工作在另一組執行緒上。
 * - 每次執行完都重新檢查條件，真實執行緒之後才排入的工作也會在下一輪執行，不會錯過。
 * - 條件一直不成立時不返回；在 CI 上由驗證建置的停滯時限中止。
 *
 * @param condition 在呼叫端這一側觀察的完成條件，例如呼叫端的 Deferred 已完成。
 */
fun TestCoroutineScheduler.runCurrentUntil(condition: () -> Boolean) {
    while (true) {
        runCurrent()
        if (condition()) return
        Thread.onSpinWait()
    }
}
