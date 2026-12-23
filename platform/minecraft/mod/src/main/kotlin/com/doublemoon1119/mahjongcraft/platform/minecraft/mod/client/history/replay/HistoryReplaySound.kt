package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep

/**
 * 牌譜回放中到了播放時刻的一個聲音。
 *
 * @property category 聲音種類，決定由哪個開關控制。
 * @property soundId 聲音事件的識別碼。
 * @property volume 音量。
 * @property pitch 音高。
 */
internal data class HistoryReplaySound(
    val category: HistoryReplaySoundCategory,
    val soundId: String,
    val volume: Float,
    val pitch: Float,
) {
    /**
     * 由動畫步驟中的聲音建立。
     *
     * @param category 聲音種類。
     * @param step 動畫步驟中的聲音。
     */
    constructor(category: HistoryReplaySoundCategory, step: AnimationStep.PlaySound) : this(category, step.soundId, step.volume, step.pitch)
}
