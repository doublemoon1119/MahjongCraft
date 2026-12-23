package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

import com.doublemoon1119.mahjongcraft.platform.minecraft.history.MinecraftHistoryScreenKeys

/**
 * 牌譜回放中可以分別開關的聲音種類，依音效清單的順序排列。
 *
 * @property nameKey 名稱的翻譯鍵。
 * @property descriptionKey 說明的翻譯鍵。
 * @property onByDefault 預設是否播放。
 */
internal enum class HistoryReplaySoundCategory(val nameKey: String, val descriptionKey: String, val onByDefault: Boolean) {
    /** 摸牌、打牌、理牌等牌移動的聲音。 */
    TILES(MinecraftHistoryScreenKeys.REPLAY_SOUNDS_TILES, MinecraftHistoryScreenKeys.REPLAY_SOUNDS_TILES_DESCRIPTION, onByDefault = true),

    /** 和牌或流局時手牌倒下、翻開或蓋下的聲音。 */
    REVEALS(MinecraftHistoryScreenKeys.REPLAY_SOUNDS_REVEALS, MinecraftHistoryScreenKeys.REPLAY_SOUNDS_REVEALS_DESCRIPTION, onByDefault = true),

    /** 胡牌特效的聲音。特效隱藏時一律不播放。 */
    WIN_EFFECT(MinecraftHistoryScreenKeys.REPLAY_SOUNDS_WIN_EFFECT, MinecraftHistoryScreenKeys.REPLAY_SOUNDS_WIN_EFFECT_DESCRIPTION, onByDefault = true),

    /** 吃、碰、槓、和牌與規則擴充動作的宣告語音。 */
    CALLS(MinecraftHistoryScreenKeys.REPLAY_SOUNDS_CALLS, MinecraftHistoryScreenKeys.REPLAY_SOUNDS_CALLS_DESCRIPTION, onByDefault = false),
}
