package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import net.minecraft.client.gui.Font
import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * 決策倒數的一段文字。
 *
 * @property text 這一段的文字。
 * @property color 這一段的文字顏色。
 */
internal data class DecisionTimerPart(
    val text: String,
    val color: Int,
)

/**
 * 基本時間、加號與較低對比的保留時間。保留時間開始消耗後依剩餘時間轉為橘色與紅色。
 *
 * 剩餘時間無條件進位成整數秒顯示。兩段時間都已用完時為空清單。
 *
 * @param base 基本時間的剩餘時間。
 * @param reserve 保留時間的剩餘時間。
 * @param warnsAtEnd 剩下的時間全部加起來不多時，是否整段變成紅色。
 * @return 依顯示順序排列的文字與顏色。
 */
internal fun decisionTimerParts(base: Duration, reserve: Duration, warnsAtEnd: Boolean = false): List<DecisionTimerPart> {
    val baseSeconds = base.displayedSeconds()
    val reserveSeconds = reserve.displayedSeconds()
    val consumingReserve = baseSeconds <= 0 && reserveSeconds > 0
    val ending = warnsAtEnd && base + reserve <= RESERVE_CRITICAL_TIME
    return buildList {
        if (baseSeconds > 0) add(DecisionTimerPart(baseSeconds.toString(), if (ending) RESERVE_CRITICAL_COLOR else BASE_COLOR))
        if (baseSeconds > 0 && reserveSeconds > 0) add(DecisionTimerPart(" + ", if (ending) RESERVE_CRITICAL_COLOR else SEPARATOR_COLOR))
        if (reserveSeconds > 0) {
            val reserveColor = when {
                ending -> RESERVE_CRITICAL_COLOR
                !consumingReserve -> RESERVE_COLOR
                reserve <= RESERVE_CRITICAL_TIME -> RESERVE_CRITICAL_COLOR
                else -> RESERVE_CONSUMING_COLOR
            }
            add(DecisionTimerPart(reserveSeconds.toString(), reserveColor))
        }
    }
}

/** @return 無條件進位後要顯示的整數秒數。 */
private fun Duration.displayedSeconds(): Int = ceil(this / 1.seconds).toInt()

/**
 * 計算倒數文字縮放後的畫面寬度。
 *
 * @param renderer 用於量測字寬的文字繪製器。
 * @param parts 依顯示順序排列的倒數文字。
 * @param scale 文字縮放倍率。
 * @return 縮放後向上取整的像素寬度。
 */
internal fun decisionTimerWidth(renderer: Font, parts: List<DecisionTimerPart>, scale: Float): Int = ceil(parts.sumOf { renderer.width(it.text) } * scale).toInt()

/**
 * 以指定水平中心與上緣繪製縮放後的倒數文字。
 *
 * @param renderer 文字繪製器。
 * @param parts 依顯示順序排列的倒數文字與顏色。
 * @param y 縮放後文字的上緣座標。
 * @param centerX 縮放後文字的水平中心。
 * @param scale 文字縮放倍率。
 */
internal fun GuiCanvas.drawDecisionTimer(
    renderer: Font,
    parts: List<DecisionTimerPart>,
    y: Int,
    centerX: Int,
    scale: Float,
) {
    if (parts.isEmpty()) return
    val width = parts.sumOf { renderer.width(it.text) }
    pushPose()
    scale(scale, scale)
    drawDecisionTimerParts(renderer, parts, x = (centerX / scale - width / 2f).toInt(), y = (y / scale).toInt(), shadow = true)
    popPose()
}

/**
 * 由左至右畫出倒數的每一段文字。
 *
 * @param renderer 文字繪製器。
 * @param parts 依顯示順序排列的倒數文字與顏色。
 * @param x 第一段文字的左界。
 * @param y 文字的上緣座標。
 * @param shadow 是否畫出文字陰影。
 */
internal fun GuiCanvas.drawDecisionTimerParts(renderer: Font, parts: List<DecisionTimerPart>, x: Int, y: Int, shadow: Boolean) {
    var left = x
    parts.forEach { part ->
        drawString(renderer, part.text, left, y, part.color, shadow)
        left += renderer.width(part.text)
    }
}

/** 基本時間的文字顏色。 */
private const val BASE_COLOR = 0xFFD54F

/** 基本時間與保留時間之間的分隔符號顏色。 */
private const val SEPARATOR_COLOR = 0x888888

/** 尚未開始消耗的保留時間顏色。 */
private const val RESERVE_COLOR = 0xB0B0B0

/** 正在消耗的保留時間顏色。 */
private const val RESERVE_CONSUMING_COLOR = 0xE69A45

/** 保留時間進入警戒範圍時的顏色。 */
private const val RESERVE_CRITICAL_COLOR = 0xE05252

/** 保留時間切換至警戒顏色的剩餘時間上限。 */
private val RESERVE_CRITICAL_TIME: Duration = 5.seconds
