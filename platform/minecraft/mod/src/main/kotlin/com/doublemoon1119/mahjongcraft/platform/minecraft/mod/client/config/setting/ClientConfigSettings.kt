package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.setting

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongPresentationToggle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongPresentationToggleSection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeDiscardStyle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeHandTilt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeQuickInput
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MahjongHudLayoutConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudElement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.row.MouseModeConfigTexts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.clientBooleanText
import net.minecraft.network.chat.Component
import kotlin.math.roundToInt

/**
 * 全部的用戶端設定，供指令列出與修改。
 *
 * 滑鼠模式的按鍵提示用過一次就由程式關閉，不是玩家的設定，因此不在其中。
 */
internal object ClientConfigSettings {
    /** 開啟開關的指令文字。 */
    const val ON_TOKEN: String = "on"

    /** 關閉開關的指令文字。 */
    const val OFF_TOKEN: String = "off"

    /** 滑鼠模式設定的指令文字開頭，與平常的同名設定區分。 */
    private const val MOUSE_MODE_PREFIX: String = "mouse_mode_"

    /** 全部的設定，依顯示順序排列。 */
    val ALL: List<ClientConfigSetting> = buildList {
        MahjongPresentationToggle.entries.forEach { add(presentationToggle(it)) }
        add(
            element = toggle(
                section = ClientConfigSection.VISUAL_FEEDBACK,
                nameKey = MinecraftClientConfigScreenKeys.TILE_LABELS,
                read = MahjongClientConfigState::tileLabelsEnabled,
                update = { config, enabled -> config.copy(tileLabelsEnabled = enabled) },
            ),
        )
        add(
            element = toggle(
                section = ClientConfigSection.VISUAL_FEEDBACK,
                nameKey = MinecraftClientConfigScreenKeys.ACCEPT_ROOM_INVITATIONS,
                read = MahjongClientConfigState::roomInvitationsEnabled,
                update = { config, enabled -> config.copy(roomInvitationsEnabled = enabled) },
            ),
        )
        add(
            element = toggle(
                section = ClientConfigSection.AUTOMATIC,
                nameKey = MinecraftClientConfigScreenKeys.AUTO_SORT_HAND,
                read = MahjongClientConfigState::autoSortHandEnabled,
                update = { config, enabled -> config.copy(autoSortHandEnabled = enabled) },
            ),
        )
        addAll(mouseModeSettings())
        addAll(hudPositions())
        MouseModeHudElement.entries.forEach { element ->
            add(
                element = position(ClientConfigSection.MOUSE_MODE_HUD_POSITIONS, element.translationKey) { layout ->
                    val (x, y) = layout.mouseMode.positionOf(element)
                    positionText(x, y)
                },
            )
        }
    }

    /**
     * 以指令文字找出可以修改的設定。
     *
     * @param id 指令文字，不分大小寫。
     * @return 設定與輸入方式。沒有這項設定時為 null。
     */
    fun find(id: String): Pair<ClientConfigSetting, ClientConfigSettingInput>? = ALL.firstNotNullOfOrNull { setting ->
        setting.input?.takeIf { it.id == id.lowercase() }?.let { setting to it }
    }

    /**
     * 滑鼠模式的設定，順序與設定畫面相同。
     *
     * @return 滑鼠模式的每一項設定。
     */
    private fun mouseModeSettings(): List<ClientConfigSetting> = listOf(
        mouseModeToggle(MinecraftClientConfigScreenKeys.MOUSE_MODE_AUTO_ENTER, MouseModeConfig::autoEnterEnabled) { config, enabled -> config.copy(autoEnterEnabled = enabled) },
        mouseModeNumber(
            nameKey = MinecraftClientConfigScreenKeys.MOUSE_MODE_ZOOM,
            range = MouseModeConfig.ZOOM_PERCENT_RANGE,
            read = MouseModeConfig::zoomPercent,
            text = MouseModeConfigTexts::zoom,
            update = { config, percent -> config.copy(zoomPercent = percent) },
        ),
        mouseModeNumber(
            nameKey = MinecraftClientConfigScreenKeys.MOUSE_MODE_PITCH,
            range = MouseModeConfig.PITCH_DEGREES_RANGE,
            read = MouseModeConfig::pitchDegrees,
            text = MouseModeConfigTexts::degrees,
            update = { config, degrees -> config.copy(pitchDegrees = degrees) },
        ),
        mouseModeChoice(
            nameKey = MinecraftClientConfigScreenKeys.MOUSE_MODE_HAND_TILT,
            options = MouseModeHandTilt.entries,
            read = MouseModeConfig::handTilt,
            text = MouseModeConfigTexts::handTilt,
            update = { config, tilt -> config.copy(handTilt = tilt) },
        ),
        mouseModeToggle(MinecraftClientConfigScreenKeys.MOUSE_MODE_WALL, MouseModeConfig::wallEnabled) { config, enabled -> config.copy(wallEnabled = enabled) },
        mouseModeToggle(MinecraftClientConfigScreenKeys.MOUSE_MODE_TILE_PROJECTION, MouseModeConfig::tileProjectionEnabled) { config, enabled ->
            config.copy(tileProjectionEnabled = enabled)
        },
        mouseModeChoice(
            nameKey = MinecraftClientConfigScreenKeys.MOUSE_MODE_DISCARD_STYLE,
            options = MouseModeDiscardStyle.entries,
            read = MouseModeConfig::discardStyle,
            text = MouseModeConfigTexts::discardStyle,
            update = { config, style -> config.copy(discardStyle = style) },
        ),
        mouseModeChoice(
            nameKey = MinecraftClientConfigScreenKeys.MOUSE_MODE_QUICK_PASS,
            options = MouseModeQuickInput.entries,
            read = MouseModeConfig::quickPass,
            text = MouseModeConfigTexts::quickInput,
            update = { config, input -> config.copy(quickPass = input) },
        ),
        mouseModeChoice(
            nameKey = MinecraftClientConfigScreenKeys.MOUSE_MODE_QUICK_DISCARD,
            options = MouseModeQuickInput.entries,
            read = MouseModeConfig::quickDiscardDrawn,
            text = MouseModeConfigTexts::quickInput,
            update = { config, input -> config.copy(quickDiscardDrawn = input) },
        ),
        mouseModeToggle(MinecraftClientConfigScreenKeys.MOUSE_MODE_HAND_ANALYSIS, MouseModeConfig::handAnalysisEnabled) { config, enabled ->
            config.copy(handAnalysisEnabled = enabled)
        },
        mouseModeToggle(MinecraftClientConfigScreenKeys.MOUSE_MODE_LAID_HANDS, MouseModeConfig::laidHandsEnabled) { config, enabled -> config.copy(laidHandsEnabled = enabled) },
        mouseModeToggle(MinecraftClientConfigScreenKeys.MOUSE_MODE_WAITS, MouseModeConfig::waitsEnabled) { config, enabled -> config.copy(waitsEnabled = enabled) },
        mouseModeToggle(MinecraftClientConfigScreenKeys.MOUSE_MODE_DEAL_IN_TILES, MouseModeConfig::dealInTilesEnabled) { config, enabled -> config.copy(dealInTilesEnabled = enabled) },
    )

    /**
     * 平常的 HUD 位置。
     *
     * @return 每個 HUD 的位置。
     */
    private fun hudPositions(): List<ClientConfigSetting> = listOf(
        position(ClientConfigSection.HUD_POSITIONS, MinecraftClientConfigScreenKeys.HUD_LAYOUT_DECISION_PANEL) { verticalText(it.decisionPanelY) },
        position(ClientConfigSection.HUD_POSITIONS, MinecraftClientConfigScreenKeys.HUD_LAYOUT_COMPACT_PROMPT) { positionText(it.compactPromptX, it.compactPromptY) },
        position(ClientConfigSection.HUD_POSITIONS, MinecraftClientConfigScreenKeys.HUD_LAYOUT_DISCARD_ANALYSIS) { verticalText(it.discardAnalysisY) },
        position(ClientConfigSection.HUD_POSITIONS, MinecraftClientConfigScreenKeys.HUD_LAYOUT_AUTOMATIC_CONTROL_STATUS) {
            positionText(it.automaticControlStatusX, it.automaticControlStatusY)
        },
    )

    /**
     * 設定畫面上的顯示開關。
     *
     * @param toggle 顯示開關。
     * @return 對應的設定。
     */
    private fun presentationToggle(toggle: MahjongPresentationToggle): ClientConfigSetting = toggle(
        section = when (toggle.section) {
            MahjongPresentationToggleSection.HUD -> ClientConfigSection.HUD
            MahjongPresentationToggleSection.GAME_PANELS -> ClientConfigSection.GAME_PANELS
            MahjongPresentationToggleSection.VISUAL_FEEDBACK -> ClientConfigSection.VISUAL_FEEDBACK
        },
        nameKey = toggle.nameKey,
        read = { toggle.read(it.presentationVisibility) },
        update = { config, enabled -> config.copy(presentationVisibility = toggle.update(config.presentationVisibility, enabled)) },
    )

    /**
     * 建立開關。
     *
     * @param section 所屬的分類。
     * @param nameKey 名稱的翻譯鍵，最後一段作為指令文字。
     * @param idPrefix 指令文字的開頭。
     * @param read 讀取目前的狀態。
     * @param update 換成新的狀態。
     * @return 可以輸入 `on` 與 `off` 的設定。
     */
    private fun toggle(
        section: ClientConfigSection,
        nameKey: String,
        idPrefix: String = "",
        read: (MahjongClientConfigState) -> Boolean,
        update: (MahjongClientConfigState, Boolean) -> MahjongClientConfigState,
    ): ClientConfigSetting = ClientConfigSetting(
        section = section,
        nameKey = nameKey,
        input = ClientConfigSettingInput.Choice(
            id = idPrefix + idOf(nameKey),
            options = linkedMapOf(
                ON_TOKEN to { config -> update(config, true) },
                OFF_TOKEN to { config -> update(config, false) },
            ),
        ),
        text = { clientBooleanText(read(it)) },
    )

    /**
     * 建立滑鼠模式的開關。
     *
     * @param nameKey 名稱的翻譯鍵。
     * @param read 讀取目前的狀態。
     * @param update 換成新的狀態。
     * @return 對應的設定。
     */
    private fun mouseModeToggle(
        nameKey: String,
        read: (MouseModeConfig) -> Boolean,
        update: (MouseModeConfig, Boolean) -> MouseModeConfig,
    ): ClientConfigSetting = toggle(
        section = ClientConfigSection.MOUSE_MODE,
        nameKey = nameKey,
        idPrefix = MOUSE_MODE_PREFIX,
        read = { read(it.mouseMode) },
        update = { config, enabled -> config.copy(mouseMode = update(config.mouseMode, enabled)) },
    )

    /**
     * 建立滑鼠模式的整數設定。
     *
     * @param nameKey 名稱的翻譯鍵。
     * @param range 可以輸入的範圍。
     * @param read 讀取目前的值。
     * @param text 值的文字。
     * @param update 換成新的值。
     * @return 對應的設定。
     */
    private fun mouseModeNumber(
        nameKey: String,
        range: IntRange,
        read: (MouseModeConfig) -> Int,
        text: (Int) -> Component,
        update: (MouseModeConfig, Int) -> MouseModeConfig,
    ): ClientConfigSetting = ClientConfigSetting(
        section = ClientConfigSection.MOUSE_MODE,
        nameKey = nameKey,
        input = ClientConfigSettingInput.Number(
            id = MOUSE_MODE_PREFIX + idOf(nameKey),
            range = range,
            read = { read(it.mouseMode) },
            update = { config, number -> config.copy(mouseMode = update(config.mouseMode, number)) },
        ),
        text = { text(read(it.mouseMode)) },
    )

    /**
     * 建立滑鼠模式的選項設定，選項的指令文字為小寫的名稱。
     *
     * @param T 選項的型別。
     * @param nameKey 名稱的翻譯鍵。
     * @param options 依顯示順序排列的選項。
     * @param read 讀取目前的選項。
     * @param text 選項的文字。
     * @param update 換成新的選項。
     * @return 對應的設定。
     */
    private fun <T : Enum<T>> mouseModeChoice(
        nameKey: String,
        options: List<T>,
        read: (MouseModeConfig) -> T,
        text: (T) -> Component,
        update: (MouseModeConfig, T) -> MouseModeConfig,
    ): ClientConfigSetting = ClientConfigSetting(
        section = ClientConfigSection.MOUSE_MODE,
        nameKey = nameKey,
        input = ClientConfigSettingInput.Choice(
            id = MOUSE_MODE_PREFIX + idOf(nameKey),
            options = options.associate { option ->
                option.name.lowercase() to { config -> config.copy(mouseMode = update(config.mouseMode, option)) }
            },
        ),
        text = { text(read(it.mouseMode)) },
    )

    /**
     * 建立只能列出的 HUD 位置。
     *
     * @param section 所屬的分類。
     * @param nameKey HUD 名稱的翻譯鍵。
     * @param text 位置的文字。
     * @return 對應的設定。
     */
    private fun position(section: ClientConfigSection, nameKey: String, text: (MahjongHudLayoutConfig) -> Component): ClientConfigSetting = ClientConfigSetting(
        section = section,
        nameKey = nameKey,
        input = null,
        text = { text(it.hudLayout) },
    )

    /**
     * 名稱翻譯鍵的最後一段。
     *
     * @param nameKey 名稱的翻譯鍵。
     * @return 指令文字。
     */
    private fun idOf(nameKey: String): String = nameKey.substringAfterLast('.')

    /**
     * 固定水平置中的 HUD 的位置。
     *
     * @param y 垂直位置比例。
     * @return 例如「Y 88%」。
     */
    private fun verticalText(y: Double): Component = Component.literal("Y ${percent(y)}%")

    /**
     * HUD 的位置。
     *
     * @param x 水平位置比例。
     * @param y 垂直位置比例。
     * @return 例如「X 95%, Y 78%」。
     */
    private fun positionText(x: Double, y: Double): Component = Component.literal("X ${percent(x)}%, Y ${percent(y)}%")

    /**
     * 將比例換算成整數百分比。
     *
     * @param ratio 比例。
     * @return 四捨五入後的百分比。
     */
    private fun percent(ratio: Double): Int = (ratio * 100).roundToInt()
}
