package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.fitClientText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PublicPlayerIndicatorTextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelBreakdownStyle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.WorldPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.signedScoreText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementBreakdownFocus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.SettlementPaymentReasonSnapshot
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.network.chat.Component
import net.minecraft.util.Mth
import kotlin.math.floor
import kotlin.math.sign

/**
 * 結算排名面板共用的分數變化與收付明細：和牌與流局面板畫法相同。
 *
 * - 總變化以放大的粗體繪製，與下方同色的明細分數區分主次。
 * - 排名列下方有固定高度的明細區，高度容納明細最多的玩家，整段播放面板大小不變。
 * - 名次落定的閃爍之後，明細區一次顯示一位玩家：開頭是頭像與名稱，之後每項收付原因條列一行：項目符號、調暗的原因名稱、
 *   點線引導，以及靠右對齊總變化欄的金額。顯示誰見 [SettlementBreakdownFocus]。
 * - 原因名稱太長時金額往右推，面板跟著變寬。滑鼠模式中面板寬度固定，改為截短名稱，游標移上去顯示全文。
 */
internal object SettlementPaymentBreakdown {
    /** 總變化放大的倍數。 */
    const val DELTA_SCALE = 1.25f

    /** 明細區上緣與最後一行排名的距離，分隔線畫在中間。 */
    const val AREA_GAP = 10f

    /** 第一行明細相對明細區開頭名稱的位置。 */
    const val FIRST_LINE_Y = 12f

    /** 每行明細的高度。 */
    const val LINE_HEIGHT = 10f

    /** 粗體每個字多佔 1 像素，總變化欄預留的額外寬度。 */
    private const val BOLD_EXTRA_WIDTH = 6f

    /** 原因名稱與金額之間至少保留的距離。 */
    private const val AMOUNT_GAP = 12f

    /** 比可用寬度多不到這麼多時不截短，避免小數誤差。 */
    private const val CUT_TOLERANCE = 0.5f

    /** 每行文字上方多少距離內也算指著這一行。 */
    private const val LINE_TOP_MARGIN = 1f

    private val BULLET: Component = Component.literal(WorldPanelBreakdownStyle.BULLET)

    /**
     * 一項收付原因。
     *
     * @property label 原因名稱。
     * @property argb 原因名稱的 ARGB 顏色。
     * @property amount 這項原因的收付分數。
     * @property count 合併的筆數，兩筆以上時已標在 [label] 後面。
     */
    data class Line(val label: Component, val argb: Int, val amount: Int, val count: Int = 1)

    /**
     * 明細的水平位置。
     *
     * @property labelLeftX 原因名稱左界。
     * @property amountRightX 金額右界。
     * @property labelMaxWidth 原因名稱最多多寬，超過的要截短。
     * @property panelHalfWidth 容納明細後的面板半寬。
     */
    data class Columns(val labelLeftX: Float, val amountRightX: Float, val labelMaxWidth: Float, val panelHalfWidth: Float) {
        /**
         * 原因名稱是否要截短。
         *
         * @param labelWidth 完整名稱的寬度。
         * @return 放不下時為 true。
         */
        fun cuts(labelWidth: Float): Boolean = labelWidth > labelMaxWidth + CUT_TOLERANCE
    }

    /**
     * 把收付原因解析成要顯示的行。
     *
     * - 同一原因、同方向（收入或支出）的多筆合成一行，金額相加，原因名稱後面標出筆數，例如整局合計時兩次和牌的收入。
     * - 收入與支出不互相抵銷，分開列出。
     * - 依各行第一筆出現的順序排列。
     *
     * @param reasons 依結算順序排列的收付原因。
     * @param texts 原因識別碼的顯示文字。
     * @return 合併後每項一行。
     */
    fun lines(reasons: List<SettlementPaymentReasonSnapshot>, texts: PublicPlayerIndicatorTextResolver): List<Line> = mergedReasons(reasons.map { it.reasonId to it.amount }).map { merged ->
        val (label, argb) = texts.resolve(PublicPlayerIndicator(merged.reasonId))
        val shown = if (merged.count > 1) Component.empty().append(label).append(countSuffix(merged.count)) else label
        Line(shown, argb, merged.amount, merged.count)
    }

    /**
     * 合併後的一項收付。
     *
     * @property reasonId 原因識別碼。
     * @property amount 合併後的金額。
     * @property count 合併的筆數。
     */
    data class MergedReason(val reasonId: String, val amount: Int, val count: Int)

    /**
     * 同一原因、同方向的收付合成一項，依各項第一筆出現的順序排列。
     *
     * @param reasons 依結算順序排列的原因識別碼與金額。
     * @return 合併後的收付。
     */
    fun mergedReasons(reasons: List<Pair<String, Int>>): List<MergedReason> = reasons
        .groupBy { (reasonId, amount) -> reasonId to amount.sign }
        .map { (key, group) -> MergedReason(key.first, group.sumOf { it.second }, group.size) }

    /**
     * 總變化欄的寬度：放大的粗體比一般文字寬。
     *
     * @param plainWidth 一般文字的最大寬度。
     * @return 總變化欄寬。
     */
    fun deltaColumnWidth(plainWidth: Float): Float = (plainWidth + BOLD_EXTRA_WIDTH) * DELTA_SCALE

    /**
     * 量測文字，決定明細的水平位置，見 [arrange]。
     *
     * @param font 量測文字的字型。
     * @param lines 所有玩家的明細。
     * @param nameLeftX 名稱欄左界，項目符號從這裡開始。
     * @param deltaRightX 總變化欄右界。
     * @param panelHalfWidth 不含明細時的面板半寬。
     * @param panelPadding 面板左右留白。
     * @param screenShare 面板固定在畫面上的程度，0 到 1。
     * @return 明細的水平位置與面板半寬。
     */
    fun columns(
        font: Font,
        lines: List<Line>,
        nameLeftX: Float,
        deltaRightX: Float,
        panelHalfWidth: Float,
        panelPadding: Float,
        screenShare: Float,
    ): Columns = arrange(
        labelLeftX = nameLeftX + font.width(BULLET),
        labelWidth = lines.maxOfOrNull { font.width(it.label) }?.toFloat() ?: 0f,
        amountWidth = lines.maxOfOrNull { font.width(signedScoreText(it.amount.toLong())) }?.toFloat() ?: 0f,
        deltaRightX = deltaRightX,
        panelHalfWidth = panelHalfWidth,
        panelPadding = panelPadding,
        screenShare = screenShare,
    )

    /**
     * 決定明細的水平位置。金額靠右對齊總變化欄。
     *
     * - 在牌桌上方時，原因名稱太長就把金額往右推，面板跟著變寬。
     * - 固定在畫面上時面板寬度不變，名稱最寬只到金額左邊。兩者之間平順過渡。
     *
     * @param labelLeftX 原因名稱左界。
     * @param labelWidth 最長的原因名稱的寬度。
     * @param amountWidth 最長的金額的寬度。
     * @param deltaRightX 總變化欄右界。
     * @param panelHalfWidth 不含明細時的面板半寬。
     * @param panelPadding 面板左右留白。
     * @param screenShare 面板固定在畫面上的程度，0 到 1。
     * @return 明細的水平位置與面板半寬。
     */
    fun arrange(
        labelLeftX: Float,
        labelWidth: Float,
        amountWidth: Float,
        deltaRightX: Float,
        panelHalfWidth: Float,
        panelPadding: Float,
        screenShare: Float,
    ): Columns {
        val reserved = AMOUNT_GAP + amountWidth
        val amountRightX = Mth.lerp(screenShare, maxOf(deltaRightX, labelLeftX + labelWidth + reserved), deltaRightX)
        return Columns(
            labelLeftX = labelLeftX,
            amountRightX = amountRightX,
            labelMaxWidth = amountRightX - reserved - labelLeftX,
            panelHalfWidth = Mth.lerp(screenShare, maxOf(panelHalfWidth, amountRightX + panelPadding), panelHalfWidth),
        )
    }

    /**
     * 游標指著的、已截短的原因名稱。
     *
     * @param font 字型。
     * @param lines 目前顯示的玩家的明細。
     * @param columns 明細的水平位置。
     * @param point 游標在面板上的位置。沒有指著面板時為 null。
     * @param areaTop 明細區上緣。
     * @return 完整的名稱。沒有指著截短的名稱時為 null。
     */
    fun hoveredCutLabel(font: Font, lines: List<Line>, columns: Columns, point: Pair<Float, Float>?, areaTop: Float): Component? {
        val (x, y) = point ?: return null
        if (x < columns.labelLeftX || x > columns.labelLeftX + columns.labelMaxWidth) return null
        val label = lines.getOrNull(lineAt(y - areaTop))?.label ?: return null
        return label.takeIf { columns.cuts(font.width(it).toFloat()) }
    }

    /**
     * 明細區中一個高度落在第幾行明細。
     *
     * @param y 離明細區上緣的距離。
     * @return 第幾行，從 0 開始。在第一行上方時為負數。
     */
    fun lineAt(y: Float): Int = floor((y - FIRST_LINE_Y + LINE_TOP_MARGIN) / LINE_HEIGHT).toInt()

    /**
     * 放得進欄位的原因名稱。截短時保留後面的筆數。
     *
     * @param font 字型。
     * @param line 一項收付原因。
     * @param columns 明細的水平位置。
     * @return 完整或截短後的名稱。
     */
    private fun fittedLabel(font: Font, line: Line, columns: Columns): Component {
        if (!columns.cuts(font.width(line.label).toFloat())) return line.label
        val suffix = if (line.count > 1) countSuffix(line.count) else ""
        val name = line.label.string.removeSuffix(suffix)
        return Component.literal(fitClientText(name, columns.labelMaxWidth.toInt() - font.width(suffix), font::width) + suffix)
    }

    /** 合併多筆時接在原因名稱後面的筆數。 */
    private fun countSuffix(count: Int): String = " ×$count"

    /**
     * 明細區佔用的高度，含與排名列之間的距離。沒有人有明細時不留明細區。
     *
     * @param maxLineCount 明細最多的玩家的行數。
     * @return 高度。
     */
    fun areaHeight(maxLineCount: Int): Float = if (maxLineCount <= 0) 0f else AREA_GAP + FIRST_LINE_Y + maxLineCount * LINE_HEIGHT

    /**
     * 一位玩家的明細在明細區的不透明度。換人時上一位在前半淡出、下一位在後半淡入，兩位的文字不會疊在一起。
     *
     * @param level 這位玩家的顯示程度，見 [SettlementBreakdownFocus.levels]。
     * @return 不透明度。
     */
    fun areaAlpha(level: Float): Float = (level * 2f - 1f).coerceIn(0f, 1f)

    /**
     * 以放大的粗體繪製總變化，放大時以文字垂直中心為準。
     *
     * @param font 字型。
     * @param delta 分數變化。
     * @param rightX 總變化欄右界。
     * @param alpha 不透明度。
     * @param matrices 目前的模型矩陣，原點在名稱那一行。
     * @param consumers 文字頂點緩衝。
     */
    fun drawTotalDelta(font: Font, delta: Long, rightX: Float, alpha: Float, matrices: PoseStack, consumers: MultiBufferSource) {
        matrices.pushPose()
        matrices.translate(rightX, -(DELTA_SCALE - 1f) * WorldPanelRenderer.VISIBLE_TEXT_HEIGHT / 2f, 0f)
        matrices.scale(DELTA_SCALE, DELTA_SCALE, 1f)
        val text = Component.literal(signedScoreText(delta)).withStyle(ChatFormatting.BOLD)
        drawRight(font, text, 0f, 0f, WorldPanelRenderer.withAlpha(deltaColor(delta.sign), alpha), matrices, consumers)
        matrices.popPose()
    }

    /**
     * 在明細區的名稱下方逐行繪製明細。
     *
     * @param font 字型。
     * @param lines 這位玩家的明細。
     * @param nameLeftX 名稱欄左界。
     * @param columns 明細的水平位置。
     * @param alpha 不透明度。
     * @param matrices 目前的模型矩陣，原點在明細區開頭的名稱。
     * @param consumers 文字頂點緩衝。
     */
    fun drawLines(
        font: Font,
        lines: List<Line>,
        nameLeftX: Float,
        columns: Columns,
        alpha: Float,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        if (alpha <= 0f) return
        lines.forEachIndexed { index, line ->
            val y = FIRST_LINE_Y + index * LINE_HEIGHT
            val color = WorldPanelRenderer.withAlpha(WorldPanelBreakdownStyle.dim(line.argb and 0xFFFFFF), alpha)
            drawLeft(font, BULLET, nameLeftX, y, color, matrices, consumers)
            val label = fittedLabel(font, line, columns)
            drawLeft(font, label, columns.labelLeftX, y, color, matrices, consumers)
            val amount = Component.literal(signedScoreText(line.amount.toLong()))
            val amountLeftX = columns.amountRightX - font.width(amount)
            val leaderWidth = amountLeftX - columns.labelLeftX - font.width(label) - WorldPanelBreakdownStyle.LEADER_GAP * 2
            val leader = Component.literal(WorldPanelBreakdownStyle.leader(font = font, width = leaderWidth))
            drawRight(font, leader, amountLeftX - WorldPanelBreakdownStyle.LEADER_GAP, y, WorldPanelRenderer.withAlpha(WorldPanelBreakdownStyle.LEADER_RGB, alpha), matrices, consumers)
            drawRight(font, amount, columns.amountRightX, y, WorldPanelRenderer.withAlpha(deltaColor(line.amount), alpha), matrices, consumers)
        }
    }

    /**
     * 分數變化的顏色：加分綠色、扣分紅色、不變灰色。
     *
     * @param delta 分數變化。
     * @return RGB 顏色。
     */
    fun deltaColor(delta: Int): Int = when {
        delta > 0 -> 0x80FF80
        delta < 0 -> 0xFF8080
        else -> 0xC8C8C8
    }

    private fun drawLeft(font: Font, text: Component, x: Float, y: Float, color: Int, matrices: PoseStack, consumers: MultiBufferSource) {
        font.drawInBatch(text, x, y, color, false, matrices.last().pose(), consumers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT)
    }

    private fun drawRight(font: Font, text: Component, rightX: Float, y: Float, color: Int, matrices: PoseStack, consumers: MultiBufferSource) {
        drawLeft(font, text, rightX - font.width(text), y, color, matrices, consumers)
    }
}
