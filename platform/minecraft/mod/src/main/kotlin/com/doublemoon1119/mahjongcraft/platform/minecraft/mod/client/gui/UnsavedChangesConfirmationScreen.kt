package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/**
 * 離開仍有未套用變更的編輯畫面時共用的「套用並返回／放棄變更／繼續編輯」三選一確認畫面。
 * Client Config、HUD 版面編輯器與 Room 設定頁共用同一份，避免各自複製一份後各自漂移。
 *
 * @property previousScreen 選擇繼續編輯或按 Esc 時返回的畫面。
 * @property onApply 套用變更的動作。呼叫端也負責後續畫面切換。
 * @property onDiscard 放棄變更的動作。呼叫端也負責後續畫面切換。
 * @property changesPreview 可以套用時是套用按鈕的變更預覽，不能套用時是畫面上列出的原因。null 時不顯示。
 * @property canApply 變更是否可以套用。為 false 時套用按鈕不能按。
 */
internal class UnsavedChangesConfirmationScreen(
    private val previousScreen: Screen,
    private val onApply: () -> Unit,
    private val onDiscard: () -> Unit,
    private val changesPreview: Component? = null,
    private val canApply: Boolean = true,
) : MahjongScreen(Component.translatable(MinecraftClientConfigScreenKeys.UNSAVED_CHANGES_TITLE)) {
    /** 建立套用、放棄與繼續編輯三個按鈕。可以套用時，套用按鈕附上呼叫端提供的變更預覽。 */
    override fun init() {
        val buttonWidth = minOf(160, width - 24)
        val left = (width - buttonWidth) / 2
        addRenderableWidget(
            RestartableMarqueeButtonWidget.builder(Component.translatable(MinecraftClientConfigScreenKeys.APPLY_AND_BACK)) { onApply() }
                .dimensions(left, height / 2, buttonWidth, 20).build().also {
                    it.setTooltip(changesPreview?.takeIf { canApply }?.let(Tooltip::create))
                    it.active = canApply
                },
        )
        addRenderableWidget(
            RestartableMarqueeButtonWidget.builder(Component.translatable(MinecraftClientConfigScreenKeys.DISCARD_CHANGES)) { onDiscard() }
                .dimensions(left, height / 2 + 24, buttonWidth, 20).build(),
        )
        addRenderableWidget(
            RestartableMarqueeButtonWidget.builder(Component.translatable(MinecraftClientConfigScreenKeys.CONTINUE_EDITING)) { gameClient?.setScreen(previousScreen) }
                .dimensions(left, height / 2 + 48, buttonWidth, 20).build(),
        )
    }

    /** 確認畫面不暫停遊戲。 */
    override fun isPauseScreen(): Boolean = false

    /** Esc 返回前一個畫面，避免無聲放棄變更。 */
    override fun onClose() {
        gameClient?.setScreen(previousScreen)
    }

    /** 繪製確認標題與說明。不能套用時以原因取代說明，多行時往上排列。 */
    override fun render(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        renderScreenBackground(context, mouseX, mouseY, delta)
        val message = changesPreview?.takeUnless { canApply } ?: Component.translatable(MinecraftClientConfigScreenKeys.UNSAVED_CHANGES_MESSAGE)
        val lines = font.split(message, width - 24)
        val lineHeight = font.lineHeight + 2
        val top = height / 2 - 26 - (lines.size - 1) * lineHeight
        context.drawCenteredString(font, title, width / 2, top - 16, FormScreenLayout.TITLE_COLOR)
        lines.forEachIndexed { index, line -> context.drawCenteredString(font, line, width / 2, top + index * lineHeight, 0xFFFFFF) }
        renderWidgets(context, mouseX, mouseY, delta)
    }
}
