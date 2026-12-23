package com.doublemoon1119.mahjongcraft.platform.minecraft.history

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.GameActionSoundPresentation

/**
 * 牌譜回放往後一步時要播放的一次宣告語音。
 *
 * @property presentation 語音。
 * @property tiles 宣告直接涉及的牌，依局內牌索引。一步分成幾段播放時，語音在其中的牌離開手牌的那一段開始時播放。
 */
data class HistoryReplayCallVoice(
    val presentation: GameActionSoundPresentation,
    val tiles: List<Int>,
)
