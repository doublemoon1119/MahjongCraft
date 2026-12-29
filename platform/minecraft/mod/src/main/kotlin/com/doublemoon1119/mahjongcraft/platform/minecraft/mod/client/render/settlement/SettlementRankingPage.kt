package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.fitClientText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerPortraitRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorTextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementBreakdownFocus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementBreakdownTiming
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementRankSettling
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementRankingSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.PresentationLayoutSolver
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.Entity
import java.util.WeakHashMap

/**
 * 結算面板的排名頁，和牌與流局共用：玩家的名次與分數變化，下方的明細區一次條列一位玩家的收付。
 *
 * - 明細依最後名次輪流，玩家看著哪一行就顯示哪一行，見 [SettlementBreakdownFocus.update]。
 * - 面板的背景與標題由各面板自己畫。
 *
 * @property font 文字的字型。
 * @property portraitRenderer 玩家頭像。
 * @property indicatorTexts 收付原因的文字與顏色。
 * @property style 這個面板的版面與顏色。
 * @property playerName 玩家的顯示名稱。
 */
internal class SettlementRankingPage(
    private val font: Font,
    private val portraitRenderer: PlayerPortraitRenderer,
    private val indicatorTexts: PublicPlayerIndicatorTextResolver,
    private val style: SettlementRankingPageStyle,
    private val playerName: (SettlementRankingSnapshot) -> String,
) {
    /** 每個面板目前展開明細的玩家。面板消失後跟著回收。 */
    private val focuses = WeakHashMap<Entity, SettlementBreakdownFocus<String>>()

    /**
     * 滑鼠模式中點擊後停住明細的玩家。
     *
     * @param entity 結算面板。
     * @return 玩家識別碼。沒有停住時為 null。
     */
    fun pinnedPlayer(entity: Entity): String? = focuses[entity]?.pinned

    /**
     * 量測排名頁。明細區以最多行的玩家計算，整段播放期間大小不變。
     *
     * @param players 排名面板上的玩家。
     * @param continueOffered 底部留位置放換頁提示。
     * @param screenShare 面板固定在畫面上的程度，0 到 1。
     * @param statuses 每位玩家的狀態文字。沒有狀態欄時為 null。
     * @param minPanelHalfWidth 依各欄本身需要的面板半寬，決定面板半寬至少多少。
     * @return 排名頁的內容與大小。
     */
    fun measure(
        players: List<SettlementRankingSnapshot>,
        continueOffered: Boolean,
        screenShare: Float,
        statuses: Map<String, Component?>? = null,
        minPanelHalfWidth: (Float) -> Float,
    ): SettlementRankingPanel {
        val columns = measureColumns(players, statuses, minPanelHalfWidth)
        val linesById = players.associate { it.playerId to SettlementPaymentBreakdown.lines(it.paymentReasons, indicatorTexts) }
        val turnOrder = SettlementBreakdownTiming.turnOrder(players)
        val lineCounts = turnOrder.map { it.second }
        val rowsBottom = style.firstRowY + players.size.coerceAtLeast(1) * ROW_HEIGHT
        val hintHeight = if (continueOffered || SettlementInspectHint.isOffered(lineCounts)) SettlementInspectHint.bandHeight() else 0f
        return SettlementRankingPanel(
            players = players,
            statuses = statuses,
            columns = columns,
            linesById = linesById,
            breakdown = SettlementPaymentBreakdown.columns(
                font = font,
                lines = linesById.values.flatten(),
                nameLeftX = SettlementRankingPanel.areaNameLeftOf(columns),
                deltaRightX = columns[SettlementRankingColumnId.DELTA].right,
                panelHalfWidth = columns.panelHalfWidth,
                panelPadding = style.panelPadding,
                screenShare = screenShare,
            ),
            turnOrder = turnOrder,
            areaTop = rowsBottom + SettlementPaymentBreakdown.AREA_GAP,
            bottom = rowsBottom + SettlementPaymentBreakdown.areaHeight(lineCounts.maxOrNull() ?: 0) + hintHeight + PANEL_BOTTOM_PADDING,
        )
    }

    /**
     * 依文字的實際寬度排列各欄。
     *
     * @param players 排名面板上的玩家。
     * @param statuses 每位玩家的狀態文字。沒有狀態欄時為 null。
     * @param minPanelHalfWidth 依各欄本身需要的面板半寬，決定面板半寬至少多少。
     * @return 各欄的位置。
     */
    private fun measureColumns(players: List<SettlementRankingSnapshot>, statuses: Map<String, Component?>?, minPanelHalfWidth: (Float) -> Float): SettlementRankingLayout {
        val (scoreWidth, plainDeltaWidth) = SettlementRankingLayout.scoreColumnWidths(players.map { it.previousScore to it.currentScore }, font::width)
        val columns = SettlementRankingLayout.standardColumns(
            faceSize = PresentationLayoutSolver.FACE_SIZE,
            scoreWidth = scoreWidth,
            deltaWidth = SettlementPaymentBreakdown.deltaColumnWidth(plainDeltaWidth),
            statusWidth = statuses?.let { texts ->
                SettlementRankingLayout.contentColumnWidth(
                    contentWidths = texts.values.map { text -> text?.let(font::width)?.toFloat() ?: 0f },
                    padding = STATUS_COLUMN_PADDING,
                    minWidth = MIN_STATUS_COLUMN_WIDTH,
                )
            },
        )
        val natural = SettlementRankingLayout.arrange(columns = columns, panelPadding = style.panelPadding)
        return SettlementRankingLayout.arrange(
            columns = columns,
            panelPadding = style.panelPadding,
            minPanelHalfWidth = minPanelHalfWidth(natural.panelHalfWidth),
        )
    }

    /**
     * 處理這一幀的視線與點擊，決定要畫的內容。每次畫面板時呼叫一次。
     *
     * @param entity 結算面板。
     * @param panel 量測好的排名頁。
     * @param timeline 播放進度。
     * @param aim 玩家看著與點擊面板上的哪裡。看著的位置在蹲下時用來停住或挑選明細，沒有蹲下時只有停在被截斷的明細文字上才會停住輪播。
     * @param visible 排名頁是否看得見。看不見時不能挑選玩家。
     * @param panelHalfWidth 目前面板寬度的一半。
     * @param panelBottom 目前面板的下界。
     * @param continuePrompt 處理換頁的點擊並回傳換頁提示。參數為是否點在可以查看明細的玩家上。
     * @return 這一幀要畫的內容。
     */
    fun update(
        entity: Entity,
        panel: SettlementRankingPanel,
        timeline: SettlementRankingTimeline,
        aim: SettlementPanelAim,
        visible: Boolean = true,
        panelHalfWidth: Float = panel.halfWidth,
        panelBottom: Float = panel.bottom,
        continuePrompt: (Boolean) -> SettlementContinuePrompt?,
    ): SettlementRankingFrame {
        val focus = focuses.getOrPut(entity) { SettlementBreakdownFocus() }
        val rows = SettlementRankingRow.of(panel.players, timeline.scoreProgress)
        val turnOrder = panel.turnOrder
        val inspecting = SettlementPanelGaze.inspecting()
        val gazePoint = aim.look.takeIf { inspecting }
        val rowAreas = rows.map { row ->
            val top = rowTop(row) - ROW_HIT_TOP_MARGIN
            Triple(row.player.playerId, top, top + ROW_HEIGHT)
        }
        // 只有一位玩家有明細時沒有別人可以查看，點在哪裡都算空白處。
        val selectable = visible && SettlementInspectHint.isOffered(turnOrder.map { it.second })
        val clickedRow = SettlementPanelGaze.rowAt(aim.clicked, panelHalfWidth, rowAreas).takeIf { selectable }
        focus.click(count = aim.clickCount, target = clickedRow, turnOrder = turnOrder)
        val prompt = continuePrompt(turnOrder.any { it.first == clickedRow && it.second > 0 })
        val inspectable = selectable &&
            !inspecting &&
            focus.pinned == null &&
            SettlementPanelGaze.within(aim.look, panelHalfWidth, style.panelTop, panelBottom)
        // 名稱太長被截短時，游標移上去顯示全文，期間停在同一位玩家。
        val cutLabel = focus.shownAt(timeline.elapsed)?.takeIf { visible }?.let { shown ->
            SettlementPaymentBreakdown.hoveredCutLabel(font, panel.linesById[shown].orEmpty(), panel.breakdown, aim.look, panel.areaTop)
        }
        cutLabel?.let(MouseModeHook::showTooltip)
        val levels = focus.update(
            elapsed = timeline.elapsed,
            settledTick = timeline.settledTick,
            turnOrder = turnOrder,
            gazed = SettlementPanelGaze.rowAt(point = gazePoint, panelHalfWidth = panelHalfWidth, rows = rowAreas),
            holding = cutLabel != null || SettlementPanelGaze.within(gazePoint, panelHalfWidth, dividerY(panel), panel.bottom),
        )
        return SettlementRankingFrame(
            panel = panel,
            timeline = timeline,
            rows = rows,
            panelHalfWidth = panelHalfWidth,
            panelBottom = panelBottom,
            levels = levels,
            indicator = focus.indicator,
            hint = SettlementInspectHint.text(selectable, inspectable, prompt),
        )
    }

    /**
     * 繪製排名列與明細區。
     *
     * @param frame 這一幀要畫的內容。
     * @param alpha 排名頁的透明度。
     * @param matrices 目前的模型矩陣，原點在面板原點。
     * @param consumers 頂點緩衝。
     */
    fun render(frame: SettlementRankingFrame, alpha: Float, matrices: PoseStack, consumers: MultiBufferSource) {
        val panel = frame.panel
        val timeline = frame.timeline
        if (panel.turnOrder.any { it.second > 0 }) {
            SettlementRankingHighlightRenderer.renderDivider(
                panelHalfWidth = frame.panelHalfWidth,
                y = dividerY(panel),
                alpha = alpha,
                matrices = matrices,
                consumers = consumers,
                progress = SettlementRankingHighlightRenderer.dividerProgress(
                    elapsed = timeline.elapsed,
                    lastRowRevealedTick = timeline.rowRevealTick(panel.players.size - 1) + SettlementRankingTimeline.ROW_REVEAL_TICKS,
                ),
            )
        }
        val settled = SettlementRankSettling.settledRows(panel.players)
        frame.rows.forEachIndexed { index, row ->
            val reveal = timeline.reveal(index)
            if (reveal <= 0f) return@forEachIndexed
            renderRow(
                panel = panel,
                row = row,
                y = rowTop(row) - (1f - reveal) * style.revealOffset,
                alpha = alpha * reveal,
                focusLevel = frame.levels[row.player.playerId] ?: 0f,
                effect = SettlementRankingSettledEffect.resolve(
                    elapsed = timeline.elapsed,
                    settledTick = timeline.settledTick,
                    rankChanged = row.player in settled,
                ),
                matrices = matrices,
                consumers = consumers,
            )
        }
        frame.levels.forEach { (playerId, level) ->
            val areaAlpha = alpha * SettlementPaymentBreakdown.areaAlpha(level)
            if (areaAlpha > MIN_VISIBLE_ALPHA) renderBreakdown(panel, playerId, areaAlpha, matrices, consumers)
        }
        frame.indicator?.let { indicator ->
            SettlementRankingHighlightRenderer.renderIndicator(indicator, panel.columns[SettlementRankingColumnId.DELTA].right, panel.areaTop, alpha, matrices, consumers)
        }
    }

    /**
     * 在面板右下角繪製提示。
     *
     * @param frame 這一幀要畫的內容。
     * @param alpha 面板文字的透明度。
     * @param matrices 目前的模型矩陣，原點在面板原點。
     * @param consumers 文字頂點緩衝。
     */
    fun renderHint(frame: SettlementRankingFrame, alpha: Float, matrices: PoseStack, consumers: MultiBufferSource) {
        SettlementInspectHint.render(font, frame.hint, frame.panelHalfWidth, frame.panelBottom, alpha, matrices, consumers)
    }

    /**
     * 繪製一位玩家的排名列與名次落定效果。
     *
     * @param panel 量測好的排名頁。
     * @param row 要畫的列。
     * @param y 這一列的位置。
     * @param alpha 這一列的透明度。
     * @param focusLevel 這位玩家在明細區的展開程度，用來標示這一列。
     * @param effect 名次落定效果。
     * @param matrices 目前的模型矩陣。
     * @param consumers 頂點緩衝。
     */
    private fun renderRow(
        panel: SettlementRankingPanel,
        row: SettlementRankingRow,
        y: Float,
        alpha: Float,
        focusLevel: Float,
        effect: SettlementRankingSettledEffect.State,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        val columns = panel.columns
        SettlementRankingHighlightRenderer.renderFocus(panel.halfWidth, y, alpha * focusLevel, matrices, consumers)
        SettlementRankingHighlightRenderer.render(
            panelHalfWidth = panel.halfWidth,
            y = y,
            alpha = alpha,
            effect = effect,
            matrices = matrices,
            consumers = consumers,
        )
        matrices.pushPose()
        matrices.translate(0f, y, 0f)
        matrices.scale(effect.rowScale, effect.rowScale, 1f)
        matrices.pushPose()
        matrices.translate(columns[SettlementRankingColumnId.RANK].right, 0f, 0f)
        matrices.scale(effect.rankScale, effect.rankScale, 1f)
        val rankRgb = SettlementRankingHighlightRenderer.mixRgb(style.rankRgb, NAME_RGB, effect.rankWhiteness)
        drawRight(Component.literal(row.rank.toString()), 0f, rankRgb, alpha, matrices, consumers)
        matrices.popPose()
        renderIdentity(
            player = row.player,
            faceLeftX = columns[SettlementRankingColumnId.FACE].left,
            nameLeftX = columns[SettlementRankingColumnId.NAME].left,
            nameRgb = NAME_RGB,
            alpha = alpha,
            matrices = matrices,
            consumers = consumers,
        )
        panel.statuses?.get(row.player.playerId)?.let { status ->
            draw(status, columns[SettlementRankingColumnId.STATUS].centerX - font.width(status) / 2f, STATUS_RGB, alpha, matrices, consumers)
        }
        drawRight(Component.literal(row.score.toString()), columns[SettlementRankingColumnId.SCORE].right, SCORE_RGB, alpha, matrices, consumers)
        SettlementPaymentBreakdown.drawTotalDelta(font, row.delta, columns[SettlementRankingColumnId.DELTA].right, alpha, matrices, consumers)
        matrices.popPose()
    }

    /**
     * 在明細區繪製一位玩家的收付：開頭是頭像與名稱，下方逐項條列。
     *
     * @param panel 量測好的排名頁。
     * @param playerId 玩家識別碼。
     * @param alpha 透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 頂點緩衝。
     */
    private fun renderBreakdown(panel: SettlementRankingPanel, playerId: String, alpha: Float, matrices: PoseStack, consumers: MultiBufferSource) {
        val player = panel.players.firstOrNull { it.playerId == playerId } ?: return
        matrices.pushPose()
        matrices.translate(0f, panel.areaTop, 0f)
        renderIdentity(
            player = player,
            faceLeftX = panel.areaFaceLeftX,
            nameLeftX = panel.areaNameLeftX,
            nameRgb = AREA_NAME_RGB,
            alpha = alpha,
            matrices = matrices,
            consumers = consumers,
        )
        SettlementPaymentBreakdown.drawLines(
            font = font,
            lines = panel.linesById.getValue(playerId),
            nameLeftX = panel.areaNameLeftX,
            columns = panel.breakdown,
            alpha = alpha,
            matrices = matrices,
            consumers = consumers,
        )
        matrices.popPose()
    }

    /**
     * 繪製玩家的頭像與名稱。太長的名稱截短。
     *
     * @param player 玩家。
     * @param faceLeftX 頭像的左界。
     * @param nameLeftX 名稱的左界。
     * @param nameRgb 名稱的顏色。
     * @param alpha 透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 頂點緩衝。
     */
    private fun renderIdentity(
        player: SettlementRankingSnapshot,
        faceLeftX: Float,
        nameLeftX: Float,
        nameRgb: Int,
        alpha: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        portraitRenderer.render(
            playerId = parseCanonicalUuid(player.playerId),
            isAi = player.isAi,
            x = faceLeftX,
            y = WorldPanelRenderer.iconTopCenteredOnText(0f, PresentationLayoutSolver.FACE_SIZE),
            size = PresentationLayoutSolver.FACE_SIZE,
            alpha = alpha,
            z = 0f,
            matrices = matrices,
            consumers = consumers,
        )
        val name = fitClientText(playerName(player), SettlementRankingLayout.NAME_MAX_WIDTH, font::width)
        draw(Component.literal(name), nameLeftX, nameRgb, alpha, matrices, consumers)
    }

    /**
     * 繪製靠右對齊的文字。
     *
     * @param text 文字。
     * @param rightX 文字右緣。
     * @param rgb 文字顏色。
     * @param alpha 透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 文字頂點緩衝。
     */
    private fun drawRight(text: Component, rightX: Float, rgb: Int, alpha: Float, matrices: PoseStack, consumers: MultiBufferSource) {
        draw(text, rightX - font.width(text), rgb, alpha, matrices, consumers)
    }

    /**
     * 繪製文字。
     *
     * @param text 文字。
     * @param x 文字左緣。
     * @param rgb 文字顏色。
     * @param alpha 透明度。
     * @param matrices 目前的模型矩陣。
     * @param consumers 文字頂點緩衝。
     */
    private fun draw(text: Component, x: Float, rgb: Int, alpha: Float, matrices: PoseStack, consumers: MultiBufferSource) {
        font.drawInBatch(text, x, 0f, WorldPanelRenderer.withAlpha(rgb, alpha), false, matrices.last().pose(), consumers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT)
    }

    /**
     * 一列的位置。
     *
     * @param row 排名列。
     * @return 名稱那一行的上緣。
     */
    private fun rowTop(row: SettlementRankingRow): Float = style.firstRowY + ROW_HEIGHT * row.offset

    /**
     * 排名列與明細區之間分隔線的位置。
     *
     * @param panel 量測好的排名頁。
     * @return 分隔線的位置。
     */
    private fun dividerY(panel: SettlementRankingPanel): Float = panel.areaTop - SettlementPaymentBreakdown.AREA_GAP / 2f

    private companion object {
        /** 一列的高度。 */
        const val ROW_HEIGHT = 16f

        /** 判斷視線落在哪一列時，每一列往上多算的範圍，涵蓋文字上方的留白。 */
        const val ROW_HIT_TOP_MARGIN = 4f

        /** 面板最後一行下方的留白。 */
        const val PANEL_BOTTOM_PADDING = 8f

        /** 狀態欄的最小寬度。 */
        const val MIN_STATUS_COLUMN_WIDTH = 48f

        /** 狀態欄內容兩側的留白。 */
        const val STATUS_COLUMN_PADDING = 4f

        /** 透明度不超過這個值時不畫。 */
        const val MIN_VISIBLE_ALPHA = 0.02f

        /** 排名列玩家名稱的顏色。 */
        const val NAME_RGB = 0xFFFFFF

        /** 明細區開頭玩家名稱的顏色。 */
        const val AREA_NAME_RGB = 0xFFE08A

        /** 狀態文字的顏色。 */
        const val STATUS_RGB = 0xFFE08A

        /** 分數的顏色。 */
        const val SCORE_RGB = 0xFFF3C4
    }
}
