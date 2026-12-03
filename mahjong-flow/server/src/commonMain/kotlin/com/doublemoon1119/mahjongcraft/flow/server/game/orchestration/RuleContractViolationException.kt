package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import kotlinx.coroutines.CancellationException

/**
 * 規則或自動操作違反契約時中斷當次流程，不把矛盾當成一般非法請求。
 *
 * 已完成的權威寫入不會回滾。中止的依據依丟出的位置而定：
 *
 * - 在交易內通過資格檢查後丟出時，捕捉它的用例以那筆交易讀到的對局中止；對局已被取代時中止不採用。
 * - 由協調器的命令或推進保護層捕捉時，依目前仍屬同一場次的狀態中止對局。
 * - 自動操作擷取或計算決策時失敗，只在權威對局仍是擷取時的對局時中止。
 *
 * @property reasonId 規則中立的終止原因。
 * @param diagnostic 僅供伺服器診斷的說明，不直接傳給參與者。
 * @param cause 引起違反的例外，例如規則程式的驗證失敗。不是由例外引起時為 null。
 */
internal class RuleContractViolationException(
    val reasonId: String,
    diagnostic: String,
    cause: Throwable? = null,
) : IllegalStateException(diagnostic, cause)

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
