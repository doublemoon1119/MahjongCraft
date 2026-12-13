package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

/**
 * 一次擷取請求結束時的結果。
 *
 * @property outcome 擷取到的影像（由取得的一方釋放）或失敗原因。
 * @property skipCount 不符合的幀數。
 * @property skipKinds 出現過的不符合原因的種類。
 * @property lastSkip 最近一次不符合的原因。
 */
internal class FrameCaptureResult(val outcome: CaptureOutcome, val skipCount: Int, val skipKinds: Set<String>, val lastSkip: String?)
