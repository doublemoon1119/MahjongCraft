package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.row

import net.minecraft.network.chat.Component

/** 設定畫面或面板中的一列。 */
internal sealed interface ConfigRow {
    /** 這一列顯示的名稱或說明文字。 */
    val name: Component

    /** 本局權威狀態過期時是否不可操作。 */
    val remote: Boolean
        get() = false

    /**
     * 有開啟與關閉兩種狀態的設定。
     *
     * @property name 欄位名稱。
     * @property description 欄位說明。沒有說明時為 null。
     * @property enabled 讀取目前的開關狀態。
     * @property toggle 切換開關。
     * @property remote 本局權威狀態過期時是否不可操作。
     * @property locked 是否被規則強制打開而不可操作，例如和牌後只能打剛摸的牌時的自動摸切。
     */
    data class Toggle(
        override val name: Component,
        val description: Component?,
        val enabled: () -> Boolean,
        val toggle: () -> Unit,
        override val remote: Boolean = false,
        val locked: Boolean = false,
    ) : ConfigRow

    /**
     * 從幾個選項中循環切換的設定。
     *
     * @property name 欄位名稱。
     * @property description 欄位說明。
     * @property labels 依顯示順序排列的全部選項名稱。
     * @property selected 目前選項的索引。
     * @property select 改選另一個索引的選項。
     */
    data class Choice(
        override val name: Component,
        val description: Component,
        val labels: List<Component>,
        val selected: Int,
        val select: (Int) -> Unit,
    ) : ConfigRow

    /**
     * 以加減按鈕調整的整數設定。
     *
     * @property name 欄位名稱。
     * @property description 欄位說明。
     * @property value 目前的值。
     * @property range 可以使用的範圍與調整量。
     * @property text 數值的顯示文字。
     * @property change 改成另一個值。
     */
    data class Number(
        override val name: Component,
        val description: Component,
        val value: Int,
        val range: SteppedRange,
        val text: (Int) -> Component,
        val change: (Int) -> Unit,
    ) : ConfigRow

    /**
     * 沒有對應值的動作，佔滿整列的一顆按鈕。
     *
     * @property name 按鈕文字。
     * @property description 按鈕說明。
     * @property activate 按下按鈕時執行的動作。
     */
    data class Action(
        override val name: Component,
        val description: Component,
        val activate: () -> Unit,
    ) : ConfigRow

    /**
     * 把底下的設定歸在一起的段落標題，沒有控制項。
     *
     * @property name 段落標題。
     */
    data class Heading(
        override val name: Component,
    ) : ConfigRow

    /**
     * 沒有控制項的說明列。
     *
     * @property name 說明文字。
     */
    data class Information(
        override val name: Component,
    ) : ConfigRow
}
