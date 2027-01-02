package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

import java.util.UUID

/**
 * 送出還沒結束的擷取請求，只在用戶端主執行緒存取。
 *
 * @property request 條件。
 * @property level 擷取所屬的用戶端世界。
 * @property connection 擷取所屬的連線。
 * @property server 擷取所屬的整合伺服器。
 * @property removed 要求移除、要在畫世界時觀察的實體。
 */
internal class PendingCapture(val request: FrameCaptureRequest, val level: Any?, val connection: Any?, val server: Any?, val removed: Set<UUID>) {
    /** 結果；還沒結束時為 null。 */
    var outcome: CaptureOutcome? = null

    /** 等待已經結束，之後收到的影像沒有人接手。 */
    var abandoned: Boolean = false

    /** 不符合的幀數。 */
    var skipCount: Int = 0

    /** 出現過的不符合原因的種類。 */
    val skipKinds: MutableSet<String> = mutableSetOf()

    /** 最近一次不符合的原因。 */
    var lastSkip: String? = null

    /**
     * 記下一幀不符合。
     *
     * @param skip 判斷。
     */
    fun skipped(skip: FrameDecision.Skip) {
        skipCount++
        skipKinds += skip.kind
        lastSkip = skip.reason
    }
}
