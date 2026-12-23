package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

/** 牌譜回放中各種聲音的開關，在同一次牌譜瀏覽中沿用，換局、換一場也不重設。沒有改過的種類使用預設值。 */
internal class HistoryReplaySoundSettings {
    /** 與預設值不同的種類。 */
    private val changed = mutableSetOf<HistoryReplaySoundCategory>()

    /** 是否所有種類都是預設值。 */
    val isDefault: Boolean get() = changed.isEmpty()

    /**
     * 一種聲音是否播放。
     *
     * @param category 聲音種類。
     * @return 播放時為 true。
     */
    fun isOn(category: HistoryReplaySoundCategory): Boolean = category.onByDefault != (category in changed)

    /**
     * 設定一種聲音是否播放。
     *
     * @param category 聲音種類。
     * @param on 是否播放。
     */
    fun set(category: HistoryReplaySoundCategory, on: Boolean) {
        if (on == category.onByDefault) changed -= category else changed += category
    }

    /** 所有種類恢復預設值。 */
    fun reset() {
        changed.clear()
    }
}
