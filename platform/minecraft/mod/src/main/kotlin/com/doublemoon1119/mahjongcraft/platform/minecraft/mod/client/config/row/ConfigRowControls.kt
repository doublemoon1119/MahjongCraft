package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.row

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ControlTooltip
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.CycleButtonInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/** 依設定列的種類建立控制項，供設定畫面與滑鼠模式的設定面板共用。 */
internal object ConfigRowControls {
    /**
     * 建立一列的控制項。數值列的數值由呼叫端畫在加減按鈕中間。
     *
     * @param row 開關、選項或數值列。
     * @param x 控制項左界。
     * @param y 控制項上界。
     * @param width 控制項寬度。
     * @param height 控制項高度。
     * @param active 這一列是否可以操作。
     * @return 這一列的按鈕。佔滿整列的動作與說明列沒有這種控制項，為空清單。
     */
    fun create(row: ConfigRow, x: Int, y: Int, width: Int, height: Int, active: Boolean): List<RestartableMarqueeButtonWidget> = when (row) {
        is ConfigRow.Action, is ConfigRow.Information -> emptyList()
        is ConfigRow.Toggle -> listOf(toggle(row, x, y, width, height, active && !row.locked))
        is ConfigRow.Choice -> listOf(choice(row, x, y, width, height, active))
        is ConfigRow.Number -> steps(row, x, y, width, height, active)
    }

    /** 開啟與關閉兩種狀態的按鈕。 */
    private fun toggle(row: ConfigRow.Toggle, x: Int, y: Int, width: Int, height: Int, active: Boolean): RestartableMarqueeButtonWidget {
        val enabled = row.enabled()
        return RestartableMarqueeButtonWidget.builder(booleanText(enabled)) { row.toggle() }
            .pressesOnSecondaryClick()
            .dimensions(x, y, width, height)
            .build()
            .also {
                it.active = active
                it.tooltip = Tooltip.create(
                    ControlTooltip.options(
                        description = row.description,
                        options = listOf(
                            ControlTooltip.Option(label = booleanText(true), current = enabled),
                            ControlTooltip.Option(label = booleanText(false), current = !enabled),
                        ),
                        hints = if (active) ControlTooltip.toggleHints() else emptyList(),
                    ),
                )
            }
    }

    /** 循環切換選項的按鈕。 */
    private fun choice(row: ConfigRow.Choice, x: Int, y: Int, width: Int, height: Int, active: Boolean): RestartableMarqueeButtonWidget = RestartableMarqueeButtonWidget.builder(row.labels[row.selected]) {
        row.select(CycleButtonInput.nextIndex(currentIndex = row.selected, size = row.labels.size, step = CycleButtonInput.step()))
    }.pressesOnSecondaryClick()
        .dimensions(x, y, width, height)
        .build()
        .also {
            it.active = active
            it.tooltip = Tooltip.create(
                ControlTooltip.options(
                    description = row.description,
                    labels = row.labels,
                    currentIndex = row.selected,
                    hints = CycleButtonInput.hintTexts(optionCount = row.labels.size, active = active),
                ),
            )
        }

    /** 數值列兩側的加減按鈕。 */
    private fun steps(row: ConfigRow.Number, x: Int, y: Int, width: Int, height: Int, active: Boolean): List<RestartableMarqueeButtonWidget> {
        val tooltip = Tooltip.create(
            ControlTooltip.range(
                description = row.description,
                range = ControlTooltip.rangeText(minimum = row.text(row.range.values.first), maximum = row.text(row.range.values.last)),
                hints = if (active) {
                    ControlTooltip.stepHints(
                        step = Component.literal(row.range.step.toString()),
                        shiftStep = Component.literal(row.range.shiftStep.toString()),
                    )
                } else {
                    emptyList()
                },
            ),
        )
        return listOf(false, true).map { upward ->
            RestartableMarqueeButtonWidget.builder(Component.literal(if (upward) "+" else "−")) {
                row.change(row.range.next(current = row.value, upward = upward, shiftHeld = Screen.hasShiftDown()))
            }.dimensions(
                x = if (upward) x + width - FormScreenLayout.INTEGER_BUTTON_WIDTH else x,
                y = y,
                width = FormScreenLayout.INTEGER_BUTTON_WIDTH,
                height = height,
            ).build().also {
                it.active = active && row.value != if (upward) row.range.values.last else row.range.values.first
                it.tooltip = tooltip
            }
        }
    }

    /**
     * 開關狀態的文字。
     *
     * @param value 是否啟用。
     * @return 啟用或停用的本地化文字。
     */
    private fun booleanText(value: Boolean): Component = Component.translatable(
        if (value) MinecraftClientConfigScreenKeys.ENABLED else MinecraftClientConfigScreenKeys.DISABLED,
    )
}
