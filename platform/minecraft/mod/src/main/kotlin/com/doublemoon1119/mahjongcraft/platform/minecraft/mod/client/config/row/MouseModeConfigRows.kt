package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.row

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeDiscardStyle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeHandTilt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeQuickInput
import net.minecraft.network.chat.Component

/** 滑鼠模式的全部選項，供設定畫面與滑鼠模式中的設定面板共用。 */
internal object MouseModeConfigRows {
    /**
     * 依段落建立全部選項。
     *
     * @param config 目前的設定。
     * @param maximumZoomPercent 目前的畫面與手牌最多能放大到多少。
     * @param change 玩家改了一個選項時，收到改好的設定。
     * @return 依顯示順序排列的段落與其中的每一列。
     */
    fun sections(config: MouseModeConfig, maximumZoomPercent: Int = MouseModeConfig.ZOOM_PERCENT_RANGE.last, change: (MouseModeConfig) -> Unit): Map<MouseModeConfigSection, List<ConfigRow>> = linkedMapOf(
        MouseModeConfigSection.CAMERA to listOf(
            ConfigRow.Toggle(
                name = Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_AUTO_ENTER),
                description = Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_AUTO_ENTER_DESCRIPTION),
                enabled = { config.autoEnterEnabled },
                toggle = { change(config.copy(autoEnterEnabled = !config.autoEnterEnabled)) },
            ),
            ConfigRow.Number(
                name = Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_ZOOM),
                description = Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_ZOOM_DESCRIPTION),
                value = config.zoomPercent,
                range = SteppedRange(values = MouseModeConfig.ZOOM_PERCENT_RANGE.first..maximumZoomPercent, step = 5, shiftStep = 20),
                text = MouseModeConfigTexts::zoom,
                change = { change(config.copy(zoomPercent = it)) },
            ),
            ConfigRow.Number(
                name = Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_PITCH),
                description = Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_PITCH_DESCRIPTION),
                value = config.pitchDegrees,
                range = SteppedRange(values = MouseModeConfig.PITCH_DEGREES_RANGE, step = 1, shiftStep = 5),
                text = MouseModeConfigTexts::degrees,
                change = { change(config.copy(pitchDegrees = it)) },
            ),
        ),
        MouseModeConfigSection.TABLE to listOf(
            choice(
                nameKey = MinecraftClientConfigScreenKeys.MOUSE_MODE_HAND_TILT,
                descriptionKey = MinecraftClientConfigScreenKeys.MOUSE_MODE_HAND_TILT_DESCRIPTION,
                options = MouseModeHandTilt.entries,
                current = config.handTilt,
                text = MouseModeConfigTexts::handTilt,
                select = { change(config.copy(handTilt = it)) },
            ),
            ConfigRow.Toggle(
                name = Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_WALL),
                description = Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_WALL_DESCRIPTION),
                enabled = { config.wallEnabled },
                toggle = { change(config.copy(wallEnabled = !config.wallEnabled)) },
            ),
            ConfigRow.Toggle(
                name = Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_TILE_PROJECTION),
                description = Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_TILE_PROJECTION_DESCRIPTION),
                enabled = { config.tileProjectionEnabled },
                toggle = { change(config.copy(tileProjectionEnabled = !config.tileProjectionEnabled)) },
            ),
        ),
        MouseModeConfigSection.PLAYING to listOf(
            choice(
                nameKey = MinecraftClientConfigScreenKeys.MOUSE_MODE_DISCARD_STYLE,
                descriptionKey = MinecraftClientConfigScreenKeys.MOUSE_MODE_DISCARD_STYLE_DESCRIPTION,
                options = MouseModeDiscardStyle.entries,
                current = config.discardStyle,
                text = MouseModeConfigTexts::discardStyle,
                select = { change(config.copy(discardStyle = it)) },
            ),
            choice(
                nameKey = MinecraftClientConfigScreenKeys.MOUSE_MODE_QUICK_PASS,
                descriptionKey = MinecraftClientConfigScreenKeys.MOUSE_MODE_QUICK_PASS_DESCRIPTION,
                options = MouseModeQuickInput.entries,
                current = config.quickPass,
                text = MouseModeConfigTexts::quickInput,
                select = { change(config.copy(quickPass = it)) },
            ),
            choice(
                nameKey = MinecraftClientConfigScreenKeys.MOUSE_MODE_QUICK_DISCARD,
                descriptionKey = MinecraftClientConfigScreenKeys.MOUSE_MODE_QUICK_DISCARD_DESCRIPTION,
                options = MouseModeQuickInput.entries,
                current = config.quickDiscardDrawn,
                text = MouseModeConfigTexts::quickInput,
                select = { change(config.copy(quickDiscardDrawn = it)) },
            ),
            ConfigRow.Toggle(
                name = Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_HAND_ANALYSIS),
                description = Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_HAND_ANALYSIS_DESCRIPTION),
                enabled = { config.handAnalysisEnabled },
                toggle = { change(config.copy(handAnalysisEnabled = !config.handAnalysisEnabled)) },
            ),
        ),
        MouseModeConfigSection.SPECTATING to listOf(
            ConfigRow.Toggle(
                name = Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_LAID_HANDS),
                description = Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_LAID_HANDS_DESCRIPTION),
                enabled = { config.laidHandsEnabled },
                toggle = { change(config.copy(laidHandsEnabled = !config.laidHandsEnabled)) },
            ),
            ConfigRow.Toggle(
                name = Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_WAITS),
                description = Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_WAITS_DESCRIPTION),
                enabled = { config.waitsEnabled },
                toggle = { change(config.copy(waitsEnabled = !config.waitsEnabled)) },
            ),
            ConfigRow.Toggle(
                name = Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_DEAL_IN_TILES),
                description = Component.translatable(MinecraftClientConfigScreenKeys.MOUSE_MODE_DEAL_IN_TILES_DESCRIPTION),
                enabled = { config.dealInTilesEnabled },
                toggle = { change(config.copy(dealInTilesEnabled = !config.dealInTilesEnabled)) },
            ),
        ),
    )

    /**
     * 建立選項列。
     *
     * @param T 選項的型別。
     * @param nameKey 欄位名稱翻譯鍵。
     * @param descriptionKey 欄位說明翻譯鍵。
     * @param options 依顯示順序排列的全部選項。
     * @param current 目前的選項。
     * @param text 選項的名稱。
     * @param select 改選一個選項。
     * @return 循環切換的選項列。
     */
    private fun <T> choice(
        nameKey: String,
        descriptionKey: String,
        options: List<T>,
        current: T,
        text: (T) -> Component,
        select: (T) -> Unit,
    ): ConfigRow = ConfigRow.Choice(
        name = Component.translatable(nameKey),
        description = Component.translatable(descriptionKey),
        labels = options.map(text),
        selected = options.indexOf(current),
        select = { index -> select(options[index]) },
    )
}
