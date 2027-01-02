package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.server

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.MahjongScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.RestartableMarqueeButtonWidget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ScreenRendering
import net.minecraft.network.chat.Component

/**
 * 套用無法復原的伺服器設定前，說明後果並讓玩家確認。
 *
 * @property previousScreen 繼續編輯或按 Esc 時返回的畫面。
 * @property warnings 修改的後果。
 * @property onConfirm 確認套用的動作，也負責切換畫面。
 */
internal class ServerConfigConfirmationScreen(
    private val previousScreen: ServerConfigScreen,
    private val warnings: List<Component>,
    private val onConfirm: () -> Unit,
) : MahjongScreen(Component.translatable(MinecraftServerConfigScreenKeys.CONFIRM_TITLE)) {
    override fun init() {
        val buttonWidth = minOf(BUTTON_WIDTH, width - MARGIN * 2)
        val left = (width - buttonWidth) / 2
        addRenderableWidget(
            RestartableMarqueeButtonWidget.builder(Component.translatable(MinecraftServerConfigScreenKeys.CONFIRM_APPLY)) { onConfirm() }
                .dimensions(left, height / 2 + BUTTON_TOP, buttonWidth, FormScreenLayout.BUTTON_HEIGHT)
                .build(),
        )
        addRenderableWidget(
            RestartableMarqueeButtonWidget.builder(Component.translatable(MinecraftClientConfigScreenKeys.CONTINUE_EDITING)) { onClose() }
                .dimensions(left, height / 2 + BUTTON_TOP + BUTTON_STEP, buttonWidth, FormScreenLayout.BUTTON_HEIGHT)
                .build(),
        )
    }

    /** 確認畫面不暫停遊戲，等待中的伺服器工作可以繼續。 */
    override fun isPauseScreen(): Boolean = false

    /** Esc 返回編輯，不套用。 */
    override fun onClose() {
        gameClient?.setScreen(previousScreen)
    }

    override fun render(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        renderScreenBackground(context, mouseX, mouseY, delta)
        val lines = warnings.flatMap { font.split(it, width - MARGIN * 2) }
        val top = height / 2 + BUTTON_TOP - TEXT_GAP - lines.size * LINE_HEIGHT
        context.drawCenteredString(font, title, width / 2, top - LINE_HEIGHT - TITLE_GAP, FormScreenLayout.TITLE_COLOR)
        lines.forEachIndexed { index, line ->
            context.drawCenteredString(font, line, width / 2, top + index * LINE_HEIGHT, ScreenRendering.TEXT_COLOR)
        }
        renderWidgets(context, mouseX, mouseY, delta)
    }

    private companion object {
        /** 按鈕寬度上限。 */
        const val BUTTON_WIDTH = 160

        /** 內容與視窗左右邊界的距離。 */
        const val MARGIN = 12

        /** 第一顆按鈕在畫面中線下方的距離。 */
        const val BUTTON_TOP = 12

        /** 兩顆按鈕上緣的距離。 */
        const val BUTTON_STEP = 24

        /** 說明文字與按鈕的距離。 */
        const val TEXT_GAP = 10

        /** 標題與說明文字的距離。 */
        const val TITLE_GAP = 4

        /** 一行文字的高度。 */
        const val LINE_HEIGHT = 11
    }
}
