package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

/** 一幀對擷取請求的判斷。 */
internal sealed interface FrameDecision {
    /** 這一幀符合，從它擷取。 */
    data object Accept : FrameDecision

    /**
     * 這一幀不符合，等下一幀。
     *
     * @property kind 原因的種類，例如 `overlay`、`screen`、`camera`。
     * @property reason 原因，寫進等待紀錄。
     */
    data class Skip(val kind: String, val reason: String) : FrameDecision

    /**
     * 不可能再符合，請求以失敗結束。
     *
     * @property reason 原因。
     */
    data class Fail(val reason: String) : FrameDecision
}
