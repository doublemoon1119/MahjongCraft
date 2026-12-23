package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.screen

import net.minecraft.network.chat.Component

/** 牌譜回放設定子頁的一列。 */
internal sealed interface HistoryReplaySettingRow {
    /** 列的名稱。 */
    val label: Component

    /**
     * 段落標題。
     *
     * @property label 標題。
     */
    class Heading(override val label: Component) : HistoryReplaySettingRow

    /**
     * 有選擇器的一列。
     *
     * @property label 名稱。
     * @property description 提示中的說明。
     * @property options 依顯示順序的選項名稱。
     * @property lockedReason 不能調整的原因。可以調整時為 null。
     * @property current 取得目前選項在 [options] 中的位置。
     * @property select 套用 [options] 中某個位置的選項。
     */
    class Choice(
        override val label: Component,
        val description: Component,
        val options: List<Component>,
        val lockedReason: Component? = null,
        val current: () -> Int,
        val select: (Int) -> Unit,
    ) : HistoryReplaySettingRow
}
