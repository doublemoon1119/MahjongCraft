package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

import com.mojang.blaze3d.platform.NativeImage

/** 擷取請求的結果。 */
internal sealed interface CaptureOutcome {
    /**
     * 從符合的那一幀讀出的像素。取走的一方負責釋放。
     *
     * @property image 影像。
     * @property world 那一幀畫世界時的紀錄；沒有畫世界時為 null。
     */
    class Captured(val image: NativeImage, val world: WorldDraw?) : CaptureOutcome

    /**
     * 不可能再擷取。
     *
     * @property reason 原因。
     */
    data class Failed(val reason: String) : CaptureOutcome
}
