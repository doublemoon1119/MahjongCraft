package com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.isIsolatableInSynchronousCall

/**
 * 同步呼叫第三方擴充，失敗時改用預設的結果。
 *
 * - [failurePolicy] 隔離的失敗交給 [failureReporter] 記錄，再回傳 [fallback] 的結果。
 * - 擴充丟出的取消例外不代表呼叫端被取消，與可以隔離的失敗一樣處理。[call] 不得包含會暫停的工作。
 * - [failurePolicy] 不隔離的失敗原樣往外丟，例如記憶體不足。
 *
 * @param T 呼叫的結果型別。
 * @param failurePolicy 判斷失敗能否隔離。
 * @param failureReporter 記錄隔離的失敗。
 * @param extensionPoint 呼叫的擴充點，寫進失敗記錄。
 * @param registrationId 被呼叫的實作登記時使用的識別碼，寫進失敗記錄。
 * @param fallback 失敗時使用的結果。
 * @param call 對擴充的呼叫。
 * @return 呼叫的結果；隔離的失敗時為 [fallback] 的結果。
 */
inline fun <T> isolatedExtensionCall(
    failurePolicy: ExtensionFailurePolicy,
    failureReporter: ExtensionCallFailureReporter,
    extensionPoint: String,
    registrationId: String,
    fallback: () -> T,
    call: () -> T,
): T = try {
    call()
} catch (cause: Throwable) {
    if (!failurePolicy.isIsolatableInSynchronousCall(cause)) throw cause
    failureReporter.callFailed(extensionPoint, registrationId, cause)
    fallback()
}
