package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.AutomaticControlDisplayResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic.ClientAutomaticControlDraftState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongPresentationToggle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongPresentationVisibilityConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MahjongHudLayoutConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.row.MouseModeConfigTexts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.clientBooleanText
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import java.math.RoundingMode

/**
 * 建立 Client Config Screen 與 HUD editor 共用的本地化差異清單。
 *
 * @param from 比較前的本機設定。
 * @param to 比較後的本機設定。
 * @return 列出設定差異的本地化文字。
 */
fun clientConfigDifferenceText(from: MahjongClientConfigState, to: MahjongClientConfigState): Component {
    val result = Component.translatable(MinecraftClientConfigScreenKeys.CONFIG_CHANGES).withStyle(ChatFormatting.GOLD)
    if (from.autoSortHandEnabled != to.autoSortHandEnabled) {
        result.appendValueChange(
            nameKey = MinecraftClientConfigScreenKeys.AUTO_SORT_HAND,
            from = clientBooleanText(from.autoSortHandEnabled),
            to = clientBooleanText(to.autoSortHandEnabled),
        )
    }
    if (from.tileLabelsEnabled != to.tileLabelsEnabled) {
        result.appendValueChange(
            nameKey = MinecraftClientConfigScreenKeys.TILE_LABELS,
            from = clientBooleanText(from.tileLabelsEnabled),
            to = clientBooleanText(to.tileLabelsEnabled),
        )
    }
    if (from.roomInvitationsEnabled != to.roomInvitationsEnabled) {
        result.appendValueChange(
            nameKey = MinecraftClientConfigScreenKeys.ACCEPT_ROOM_INVITATIONS,
            from = clientBooleanText(from.roomInvitationsEnabled),
            to = clientBooleanText(to.roomInvitationsEnabled),
        )
    }
    result.appendPresentationVisibilityChanges(from.presentationVisibility, to.presentationVisibility)
    result.appendHudLayoutChanges(from.hudLayout, to.hudLayout)
    result.appendMouseModeChanges(from.mouseMode, to.mouseMode)
    return result
}

/**
 * 在既有本機差異後附加本局自動操作草稿差異，供設定畫面所有套用入口共用。
 *
 * @param from 比較前的本機設定。
 * @param to 比較後的本機設定。
 * @param automaticDraft 目前自動操作草稿與其權威基準。
 * @param displayResolver 取得控制項本地化名稱的解析器。
 * @return 同時列出本機設定與本局草稿差異的文字。
 */
fun clientConfigDifferenceText(
    from: MahjongClientConfigState,
    to: MahjongClientConfigState,
    automaticDraft: ClientAutomaticControlDraftState,
    displayResolver: AutomaticControlDisplayResolver,
): Component {
    val result = clientConfigDifferenceText(from, to).copy()
    val baseline = automaticDraft.baseline ?: return result
    val changedIds = baseline.supportedControlIds.filter { id ->
        (id in baseline.enabledControlIds) != (id in automaticDraft.enabledControlIds)
    }
    displayResolver.resolveAll(baseline.ruleModuleId, changedIds).forEach { display ->
        result.appendValueChange(
            name = display.label,
            from = clientBooleanText(display.controlId in baseline.enabledControlIds),
            to = clientBooleanText(display.controlId in automaticDraft.enabledControlIds),
        )
    }
    return result
}

/** 附加所有非必要呈現開關的差異。 */
private fun MutableComponent.appendPresentationVisibilityChanges(
    from: MahjongPresentationVisibilityConfig,
    to: MahjongPresentationVisibilityConfig,
) {
    MahjongPresentationToggle.entries.filter { it.read(from) != it.read(to) }.forEach { toggle ->
        appendValueChange(
            nameKey = toggle.nameKey,
            from = clientBooleanText(toggle.read(from)),
            to = clientBooleanText(toggle.read(to)),
        )
    }
}

/** 附加 HUD 百分比配置差異。 */
private fun MutableComponent.appendHudLayoutChanges(from: MahjongHudLayoutConfig, to: MahjongHudLayoutConfig) {
    if (from.decisionPanelY != to.decisionPanelY) {
        append("\n").append(
            Component.translatable(
                MinecraftClientConfigScreenKeys.HUD_LAYOUT_Y_CHANGE,
                Component.translatable(MinecraftClientConfigScreenKeys.HUD_LAYOUT_DECISION_PANEL),
                percent(from.decisionPanelY),
                percent(to.decisionPanelY),
            ).withStyle(ChatFormatting.GRAY),
        )
    }
    if (from.compactPromptX != to.compactPromptX || from.compactPromptY != to.compactPromptY) {
        append("\n").append(
            Component.translatable(
                MinecraftClientConfigScreenKeys.HUD_LAYOUT_XY_CHANGE,
                Component.translatable(MinecraftClientConfigScreenKeys.HUD_LAYOUT_COMPACT_PROMPT),
                percent(from.compactPromptX),
                percent(from.compactPromptY),
                percent(to.compactPromptX),
                percent(to.compactPromptY),
            ).withStyle(ChatFormatting.GRAY),
        )
    }
    if (from.discardAnalysisY != to.discardAnalysisY) {
        append("\n").append(
            Component.translatable(
                MinecraftClientConfigScreenKeys.HUD_LAYOUT_Y_CHANGE,
                Component.translatable(MinecraftClientConfigScreenKeys.HUD_LAYOUT_DISCARD_ANALYSIS),
                percent(from.discardAnalysisY),
                percent(to.discardAnalysisY),
            ).withStyle(ChatFormatting.GRAY),
        )
    }
    if (from.automaticControlStatusX != to.automaticControlStatusX || from.automaticControlStatusY != to.automaticControlStatusY) {
        append("\n").append(
            Component.translatable(
                MinecraftClientConfigScreenKeys.HUD_LAYOUT_XY_CHANGE,
                Component.translatable(MinecraftClientConfigScreenKeys.HUD_LAYOUT_AUTOMATIC_CONTROL_STATUS),
                percent(from.automaticControlStatusX),
                percent(from.automaticControlStatusY),
                percent(to.automaticControlStatusX),
                percent(to.automaticControlStatusY),
            ).withStyle(ChatFormatting.GRAY),
        )
    }
    HudElement.entries.forEach { element ->
        val mouseElement = element.mouseModeElement ?: return@forEach
        val (fromX, fromY) = from.mouseMode.positionOf(mouseElement)
        val (toX, toY) = to.mouseMode.positionOf(mouseElement)
        if (fromX == toX && fromY == toY) return@forEach
        append("\n").append(
            Component.translatable(
                MinecraftClientConfigScreenKeys.HUD_LAYOUT_XY_CHANGE,
                Component.translatable(
                    MinecraftClientConfigScreenKeys.HUD_LAYOUT_MOUSE_MODE_ELEMENT,
                    Component.translatable(element.translationKey),
                ),
                percent(fromX),
                percent(fromY),
                percent(toX),
                percent(toY),
            ).withStyle(ChatFormatting.GRAY),
        )
    }
}

/** 附加滑鼠模式設定的差異。 */
private fun MutableComponent.appendMouseModeChanges(from: MouseModeConfig, to: MouseModeConfig) {
    /** 值不同時附加一項差異。 */
    fun <T> append(nameKey: String, read: (MouseModeConfig) -> T, text: (T) -> Component) {
        if (read(from) != read(to)) appendValueChange(nameKey = nameKey, from = text(read(from)), to = text(read(to)))
    }
    append(MinecraftClientConfigScreenKeys.MOUSE_MODE_AUTO_ENTER, MouseModeConfig::autoEnterEnabled, ::clientBooleanText)
    append(MinecraftClientConfigScreenKeys.MOUSE_MODE_ZOOM, MouseModeConfig::zoomPercent, MouseModeConfigTexts::zoom)
    append(MinecraftClientConfigScreenKeys.MOUSE_MODE_PITCH, MouseModeConfig::pitchDegrees, MouseModeConfigTexts::degrees)
    append(MinecraftClientConfigScreenKeys.MOUSE_MODE_HAND_TILT, MouseModeConfig::handTilt, MouseModeConfigTexts::handTilt)
    append(MinecraftClientConfigScreenKeys.MOUSE_MODE_DISCARD_STYLE, MouseModeConfig::discardStyle, MouseModeConfigTexts::discardStyle)
    append(MinecraftClientConfigScreenKeys.MOUSE_MODE_QUICK_PASS, MouseModeConfig::quickPass, MouseModeConfigTexts::quickInput)
    append(MinecraftClientConfigScreenKeys.MOUSE_MODE_QUICK_DISCARD, MouseModeConfig::quickDiscardDrawn, MouseModeConfigTexts::quickInput)
    append(MinecraftClientConfigScreenKeys.MOUSE_MODE_WALL, MouseModeConfig::wallEnabled, ::clientBooleanText)
    append(MinecraftClientConfigScreenKeys.MOUSE_MODE_LAID_HANDS, MouseModeConfig::laidHandsEnabled, ::clientBooleanText)
    append(MinecraftClientConfigScreenKeys.MOUSE_MODE_WAITS, MouseModeConfig::waitsEnabled, ::clientBooleanText)
    append(MinecraftClientConfigScreenKeys.MOUSE_MODE_DEAL_IN_TILES, MouseModeConfig::dealInTilesEnabled, ::clientBooleanText)
    append(MinecraftClientConfigScreenKeys.MOUSE_MODE_TILE_PROJECTION, MouseModeConfig::tileProjectionEnabled, ::clientBooleanText)
    append(MinecraftClientConfigScreenKeys.MOUSE_MODE_HAND_ANALYSIS, MouseModeConfig::handAnalysisEnabled, ::clientBooleanText)
}

/** 附加一般設定值差異。 */
private fun MutableComponent.appendValueChange(nameKey: String, from: Component, to: Component) {
    appendValueChange(Component.translatable(nameKey), from, to)
}

/**
 * 附加已解析名稱的差異，讓第三方自動操作與主題也能使用相同格式。
 *
 * @param name 設定名稱。
 * @param from 比較前的值。
 * @param to 比較後的值。
 */
internal fun MutableComponent.appendValueChange(name: Component, from: Component, to: Component) {
    append("\n").append(
        Component.translatable(
            MinecraftClientConfigScreenKeys.CONFIG_VALUE_CHANGE,
            name,
            from,
            to,
        ).withStyle(ChatFormatting.GRAY),
    )
}

/** 將比例轉換為百分比，最多兩位小數，移動幾個像素也看得出差異。 */
private fun percent(value: Double): String = (value * 100).toBigDecimal().setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
