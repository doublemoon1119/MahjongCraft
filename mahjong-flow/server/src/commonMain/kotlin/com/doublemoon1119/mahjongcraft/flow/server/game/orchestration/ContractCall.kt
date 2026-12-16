package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.RuleContractViolationException
import kotlinx.coroutines.CancellationException

/**
 * 在交易內呼叫規則或擴充的計算，把可隔離的失敗當成規則違反契約，讓呼叫端以交易讀到的對局中止。
 *
 * - [RuleContractViolationException] 原樣傳出。
 * - 取消與失敗政策不隔離的失敗原樣傳出，即使失敗政策把取消當成可隔離。
 *
 * @param T 計算結果的型別。
 * @param reasonId 可隔離的失敗轉成的終止原因。
 * @param diagnostic 可隔離的失敗轉成的診斷說明。
 * @param compute 呼叫規則或擴充的計算。
 * @return 計算結果。
 * @throws RuleContractViolationException 計算違反契約或丟出可隔離的失敗時。
 */
internal inline fun <T> ExtensionFailurePolicy.contractCall(reasonId: String, diagnostic: () -> String, compute: () -> T): T = try {
    compute()
} catch (violation: RuleContractViolationException) {
    throw violation
} catch (failure: Throwable) {
    if (failure is CancellationException || !isIsolatable(failure)) throw failure
    throw RuleContractViolationException(reasonId = reasonId, diagnostic = "${diagnostic()}: ${failure::class.simpleName}", cause = failure)
}
