package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MahjongHudBounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.hudCoordinate
import kotlin.math.ceil

/**
 * 一列在未縮放面板內的位置。`rowIndex == null` 表示剩餘項目數。
 *
 * @property rowIndex 對應的可見狀態列索引。摘要列為 `null`。
 * @property x 未縮放面板中的 X 座標。
 * @property y 未縮放面板中的 Y 座標。
 * @property width 這一列含陰影的未縮放寬度。
 */
internal data class AutomaticControlStatusPlacement(
    val rowIndex: Int?,
    val x: Int,
    val y: Int,
    val width: Int,
)

/**
 * 完整狀態面板的 GUI scaled bounds 與局部繪製座標。
 *
 * @property bounds 縮放後並限制在螢幕內的面板範圍。
 * @property rawWidth 縮放前的面板寬度。
 * @property rawHeight 縮放前的面板高度。
 * @property scale 符合螢幕可用範圍的繪製縮放值。
 * @property placements 各可見列與摘要列的未縮放座標。
 * @property hiddenCount 未顯示的狀態列數量。
 * @property textHeight 一列文字含陰影的未縮放高度。
 */
internal data class AutomaticControlStatusHudLayout(
    val bounds: MahjongHudBounds,
    val rawWidth: Int,
    val rawHeight: Int,
    val scale: Float,
    val placements: List<AutomaticControlStatusPlacement>,
    val hiddenCount: Int,
    val textHeight: Int,
) {
    /**
     * 找出 GUI 座標指到的一列。每一列可點的範圍是它的文字寬度，上下各延伸到與相鄰列之間空隙的一半。
     *
     * @param mouseX 滑鼠的 GUI X 座標。
     * @param mouseY 滑鼠的 GUI Y 座標。
     * @return 指到的列或剩餘項數摘要。沒有指到任何一列時為 null。
     */
    fun placementAt(mouseX: Double, mouseY: Double): AutomaticControlStatusPlacement? {
        val rawX = (mouseX - bounds.left) / scale
        val rawY = (mouseY - bounds.top) / scale
        val margin = (ROW_HEIGHT - textHeight).coerceAtLeast(0) / 2.0
        return placements.firstOrNull { placement ->
            rawX >= placement.x &&
                rawX < placement.x + placement.width &&
                rawY >= placement.y - margin &&
                rawY < placement.y + textHeight + margin
        }
    }
}

/**
 * 依包含陰影的實際文字寬高排列狀態列，空間不足時最多續成兩欄。
 *
 * @param rowWidths 每列含圓點、間距、文字及陰影的寬度。
 * @param textHeight 一列文字含陰影的高度。
 * @param screenWidth 畫面寬度。
 * @param screenHeight 畫面高度。
 * @param ratioX 面板水平錨點比例。
 * @param ratioY 面板垂直錨點比例。
 * @param summaryWidth 依隱藏項目數量計算摘要列寬度的函式。
 * @param maximumScale 最多放到多大，1 為原本的大小。
 * @return 面板佈局。沒有列或畫面尺寸無效時為 null。
 */
internal fun automaticControlStatusHudLayout(
    rowWidths: List<Int>,
    textHeight: Int,
    screenWidth: Int,
    screenHeight: Int,
    ratioX: Double,
    ratioY: Double,
    summaryWidth: (Int) -> Int,
    maximumScale: Float = 1f,
): AutomaticControlStatusHudLayout? {
    if (rowWidths.isEmpty() || textHeight <= 0 || screenWidth <= 0 || screenHeight <= 0) return null
    val rowsPerColumn = ((screenHeight - 2 * SCREEN_MARGIN - 2 * PADDING - textHeight) / ROW_HEIGHT + 1).coerceAtLeast(1)
    val twoColumnWidth = 2 * PADDING + 2 * rowWidths.max() + COLUMN_GAP
    val columns = if (rowWidths.size > rowsPerColumn && twoColumnWidth <= screenWidth - 2 * SCREEN_MARGIN) 2 else 1
    val capacity = rowsPerColumn * columns
    val visibleCount = if (rowWidths.size > capacity) (capacity - 1).coerceAtLeast(0) else rowWidths.size
    val hiddenCount = rowWidths.size - visibleCount
    val usedCount = visibleCount + if (hiddenCount > 0) 1 else 0
    val widths = IntArray(columns)
    repeat(visibleCount) { index ->
        widths[index / rowsPerColumn] = maxOf(widths[index / rowsPerColumn], rowWidths[index])
    }
    if (hiddenCount > 0) {
        val summaryColumn = visibleCount / rowsPerColumn
        widths[summaryColumn] = maxOf(widths[summaryColumn], summaryWidth(hiddenCount))
    }
    val rawWidth = 2 * PADDING + widths.sum() + (columns - 1) * COLUMN_GAP
    val rawHeight = 2 * PADDING + (minOf(usedCount, rowsPerColumn) - 1) * ROW_HEIGHT + textHeight
    val scale = minOf(
        a = maximumScale.toDouble(),
        b = (screenWidth - 2 * SCREEN_MARGIN).coerceAtLeast(1).toDouble() / rawWidth,
        c = (screenHeight - 2 * SCREEN_MARGIN).coerceAtLeast(1).toDouble() / rawHeight,
    ).toFloat()
    val scaledWidth = ceil(rawWidth * scale).toInt().coerceAtMost(screenWidth)
    val scaledHeight = ceil(rawHeight * scale).toInt().coerceAtMost(screenHeight)
    val columnStarts = IntArray(columns)
    for (column in 1 until columns) columnStarts[column] = columnStarts[column - 1] + widths[column - 1] + COLUMN_GAP
    val placements = (0 until usedCount).map { index ->
        val column = index / rowsPerColumn
        AutomaticControlStatusPlacement(
            rowIndex = index.takeIf { it < visibleCount },
            x = PADDING + columnStarts[column],
            y = PADDING + index % rowsPerColumn * ROW_HEIGHT,
            width = if (index < visibleCount) rowWidths[index] else summaryWidth(hiddenCount),
        )
    }
    return AutomaticControlStatusHudLayout(
        bounds = MahjongHudBounds(
            left = hudCoordinate(ratioX, screenWidth, scaledWidth),
            top = hudCoordinate(ratioY, screenHeight, scaledHeight),
            width = scaledWidth,
            height = scaledHeight,
        ),
        rawWidth = rawWidth,
        rawHeight = rawHeight,
        scale = scale,
        placements = placements,
        hiddenCount = hiddenCount,
        textHeight = textHeight,
    )
}

/** 自動操作狀態面板中相鄰文字列的垂直步距（像素）。 */
internal const val AUTOMATIC_STATUS_ROW_HEIGHT = 12

/** 佈局計算使用的列高別名。 */
private const val ROW_HEIGHT = AUTOMATIC_STATUS_ROW_HEIGHT

/** 面板內容與邊緣之間的留白（像素）。 */
private const val PADDING = 6

/** 兩欄面板中欄位間的水平間隔（像素）。 */
private const val COLUMN_GAP = 10

/** 面板與螢幕邊緣之間的最小留白（像素）。 */
private const val SCREEN_MARGIN = 4
