package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import com.doublemoon1119.mahjongcraft.flow.server.api.extension.RuleContractViolationException

/**
 * 產生規則故障中止的管理診斷。規則 ID 由中止的回報另外記錄，這裡不重複。
 *
 * - 規則契約違反已帶有明確原因，診斷為其類別與訊息。違反由其他例外引起時，另附該例外的完整堆疊。
 * - 其他例外是規則程式本身出錯，診斷為完整堆疊，讓管理日誌指出出錯位置。
 *
 * 取得訊息或堆疊時丟出的失敗原樣往外傳，由呼叫端決定備用診斷。
 *
 * @param failure 造成中止的失敗。
 * @return 管理診斷。
 */
internal fun abortDiagnostic(failure: Throwable): String {
    val contractViolation = failure as? RuleContractViolationException
    val violationCause = contractViolation?.cause
    return when {
        contractViolation == null -> failure.stackTraceToString()
        violationCause == null -> "${failure::class.simpleName}: ${failure.message.orEmpty()}"
        else -> "${failure::class.simpleName}: ${failure.message.orEmpty()}\nCaused by: ${violationCause.stackTraceToString()}"
    }
}

/**
 * [abortDiagnostic] 失敗時使用的備用診斷，只用類別名稱，不會再失敗。
 *
 * @param failure 造成中止的失敗。
 * @param formattingFailure 產生診斷時丟出的失敗。另外回報或不知道時為 null。
 * @return 備用診斷。
 */
internal fun fallbackAbortDiagnostic(failure: Throwable, formattingFailure: Throwable? = null): String {
    val unavailable = "${failure::class.simpleName}: diagnostic unavailable"
    return formattingFailure?.let { "$unavailable (${it::class.simpleName})" } ?: unavailable
}
