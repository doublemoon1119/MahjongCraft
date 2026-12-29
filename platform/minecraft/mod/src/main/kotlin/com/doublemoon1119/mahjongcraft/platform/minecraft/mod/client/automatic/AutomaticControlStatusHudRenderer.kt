package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic

import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlUpdateCoordinator
import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.fillBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.TableOperationScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.ChatScreen
import kotlin.uuid.toKotlinUuid

/**
 * 在一般遊戲或聊天畫面繪製本局已確認的自動操作狀態。
 *
 * @property configStore HUD 顯示與位置設定的來源。
 * @property stateStore 查詢本機玩家目前入座對局的狀態來源。
 * @property coordinator 已確認自動操作快照的來源。
 * @property displays 控制項名稱與顯示順序的解析器。
 */
class AutomaticControlStatusHudRenderer(
    private val configStore: MahjongClientConfigStore,
    private val stateStore: ClientMahjongStateStore,
    private val coordinator: ClientAutomaticControlUpdateCoordinator,
    private val displays: AutomaticControlDisplayResolver,
) {
    /**
     * 僅在一般遊戲畫面或聊天畫面呈現，不顯示尚未確認的設定草稿。
     *
     * @param context 本次 GUI 繪製環境。
     */
    fun render(context: GuiGraphics) {
        val panel = currentPanel(context.guiWidth(), context.guiHeight()) ?: return
        val opacity = (Minecraft.getInstance().screen as? TableOperationScreen)?.automaticControlOpacity ?: 1f
        if (opacity < 1f) {
            context.setColor(1f, 1f, 1f, opacity)
            RenderSystem.enableBlend()
        }
        renderRows(context, panel.rows, panel.layout)
        if (opacity < 1f) context.setColor(1f, 1f, 1f, 1f)
    }

    /**
     * 目前畫面上正式 HUD 的內容與位置。與 [render] 的顯示條件相同，聊天畫面的點擊也以這裡判斷指到哪一列。
     *
     * @param screenWidth GUI 畫面寬度。
     * @param screenHeight GUI 畫面高度。
     * @return 目前顯示中的面板。沒有顯示時為 null。
     */
    internal fun currentPanel(screenWidth: Int, screenHeight: Int): AutomaticControlStatusPanel? {
        val client = Minecraft.getInstance()
        if (client.options.hideGui || !configStore.current.presentationVisibility.automaticControlStatusEnabled) return null
        if (client.screen != null && client.screen !is ChatScreen && client.screen !is TableOperationScreen) return null
        if ((client.screen as? TableOperationScreen)?.automaticControlOpacity?.let { it < MINIMUM_OPACITY } == true) return null
        val playerId = client.player?.uuid?.toKotlinUuid() ?: return null
        val snapshot = coordinator.snapshot() ?: return null
        val gameId = snapshot.gameId
        if (stateStore.findTableWhereSeated(playerId) != gameId) return null
        val game = stateStore.gameSnapshot(gameId) ?: return null
        if (game.id != gameId || game.players.none { it.id == playerId }) return null
        val rows = automaticControlStatusRows(
            activeGameId = gameId,
            snapshot = snapshot,
            autoSortHandEnabled = configStore.current.autoSortHandEnabled,
            displays = displays,
        )
        if (rows.isEmpty()) return null
        val hudLayout = configStore.current.hudLayout
        val layout = layout(
            rows = rows,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            ratioX = hudLayout.automaticControlStatusX,
            ratioY = hudLayout.automaticControlStatusY,
            maximumScale = (client.screen as? TableOperationScreen)?.automaticControlScale ?: 1f,
        ) ?: return null
        val area = (client.screen as? TableOperationScreen)?.automaticControlArea(layout.bounds.width, layout.bounds.height)
            ?: return AutomaticControlStatusPanel(rows, layout)
        return AutomaticControlStatusPanel(rows, layout.copy(bounds = layout.bounds.copy(left = area.left(), top = area.top())))
    }

    /**
     * 在指定比例位置繪製狀態列。HUD 位置編輯器的預覽也使用這裡。
     *
     * @param context 本次 GUI 繪製環境。
     * @param rows 依顯示順序排列的控制項狀態。
     * @param ratioX 水平位置比例。
     * @param ratioY 垂直位置比例。
     * @param maximumScale 最多放到多大，1 為原本的大小。
     */
    internal fun renderRows(
        context: GuiGraphics,
        rows: List<AutomaticControlStatusRow>,
        ratioX: Double,
        ratioY: Double,
        maximumScale: Float = 1f,
    ) {
        val layout = layout(
            rows = rows,
            screenWidth = context.guiWidth(),
            screenHeight = context.guiHeight(),
            ratioX = ratioX,
            ratioY = ratioY,
            maximumScale = maximumScale,
        ) ?: return
        renderRows(context, rows, layout)
    }

    /**
     * 依實際文字寬高排出狀態列。
     *
     * @param rows 依顯示順序排列的控制項狀態。
     * @param screenWidth GUI 畫面寬度。
     * @param screenHeight GUI 畫面高度。
     * @param ratioX 水平位置比例。
     * @param ratioY 垂直位置比例。
     * @param maximumScale 最多放到多大，1 為原本的大小。
     * @return 面板佈局。畫面尺寸無效時為 null。
     */
    private fun layout(
        rows: List<AutomaticControlStatusRow>,
        screenWidth: Int,
        screenHeight: Int,
        ratioX: Double,
        ratioY: Double,
        maximumScale: Float = 1f,
    ): AutomaticControlStatusHudLayout? {
        val renderer = Minecraft.getInstance().font
        return automaticControlStatusHudLayout(
            rowWidths = AutomaticControlStatusHudText.rowWidths(renderer, rows.map { it.label }),
            textHeight = AutomaticControlStatusHudText.textHeight(renderer),
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            ratioX = ratioX,
            ratioY = ratioY,
            maximumScale = maximumScale,
            summaryWidth = { AutomaticControlStatusHudText.summaryWidth(renderer, it) },
        )
    }

    /**
     * 依排好的佈局繪製狀態列。
     *
     * @param context 本次 GUI 繪製環境。
     * @param rows 依顯示順序排列的控制項狀態。
     * @param layout 這些狀態列的佈局。
     */
    private fun renderRows(context: GuiGraphics, rows: List<AutomaticControlStatusRow>, layout: AutomaticControlStatusHudLayout) {
        val renderer = Minecraft.getInstance().font
        val dotWidth = AutomaticControlStatusHudText.dotWidth(renderer)
        context.pose().pushPose()
        context.pose().translate(layout.bounds.left.toDouble(), layout.bounds.top.toDouble(), 0.0)
        context.pose().scale(layout.scale, layout.scale, 1f)
        context.fillBackground(InterfaceBackground.HUD_AUTOMATIC, 0, 0, layout.rawWidth, layout.rawHeight, BACKGROUND_COLOR)
        layout.placements.forEach { placement ->
            val index = placement.rowIndex
            if (index == null) {
                context.drawString(
                    renderer,
                    AutomaticControlStatusHudText.summaryText(layout.hiddenCount),
                    placement.x,
                    placement.y,
                    SUMMARY_COLOR,
                )
            } else {
                val row = rows[index]
                context.drawString(
                    renderer,
                    if (row.enabled) AutomaticControlStatusHudText.ENABLED_DOT else AutomaticControlStatusHudText.DISABLED_DOT,
                    placement.x,
                    placement.y,
                    if (row.enabled) ENABLED_COLOR else DISABLED_COLOR,
                )
                context.drawString(
                    renderer,
                    row.label,
                    placement.x + dotWidth + AutomaticControlStatusHudText.DOT_LABEL_GAP,
                    placement.y,
                    if (row.enabled) ENABLED_COLOR else DISABLED_COLOR,
                )
            }
        }
        context.pose().popPose()
    }

    private companion object {
        /** 低於這個不透明度時不顯示清單。 */
        const val MINIMUM_OPACITY = 0.05f

        /** 面板底色（ARGB）。 */
        const val BACKGROUND_COLOR = 0xB0182028.toInt()

        /** 已啟用項目的文字與圓點顏色（ARGB）。 */
        const val ENABLED_COLOR = 0xFFA8D8A0.toInt()

        /** 未啟用項目的文字與圓點顏色（ARGB）。 */
        const val DISABLED_COLOR = 0xFFB6B6B6.toInt()

        /** 隱藏項目數摘要的顏色（ARGB）。 */
        const val SUMMARY_COLOR = 0xFFB6B6B6.toInt()
    }
}
