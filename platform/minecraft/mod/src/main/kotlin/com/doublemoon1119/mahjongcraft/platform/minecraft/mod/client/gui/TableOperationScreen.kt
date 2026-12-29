package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle

/**
 * 開著時仍然以游標操作牌桌的透明畫面。
 *
 * 平常跟著準星的提示，例如同種牌發光、手牌分析與捨牌來源，在這種畫面開著時改為跟著游標。
 */
interface TableOperationScreen {
    /**
     * 游標是否指著牌桌，而不是畫面上的按鈕。
     *
     * @param mouseX 滑鼠的水平位置。
     * @param mouseY 滑鼠的垂直位置。
     * @return 指著牌桌時為 true。
     */
    fun pointsAtTable(mouseX: Double, mouseY: Double): Boolean

    /**
     * 手牌分析要放在哪裡。
     *
     * @param width 面板的寬度。
     * @param height 面板的高度。
     * @return 面板的範圍。null 時依玩家設定的一般位置。
     */
    fun analysisArea(width: Int, height: Int): ScreenRectangle? = null

    /**
     * 自動操作清單要放在哪裡。
     *
     * @param width 清單的寬度。
     * @param height 清單的高度。
     * @return 清單的範圍。null 時依玩家設定的一般位置。
     */
    fun automaticControlArea(width: Int, height: Int): ScreenRectangle? = null

    /** 自動操作清單最多放到多大，1 為原本的大小。 */
    val automaticControlScale: Float get() = 1f

    /** 自動操作清單的不透明度，0 時不顯示也不能點。演出與結算時畫面收起清單。 */
    val automaticControlOpacity: Float get() = 1f

    /** 是否顯示手牌分析。取代第一人稱使用的個人設定。 */
    val showsHandAnalysis: Boolean get() = true
}

/** 游標在 GUI 座標中的水平位置。 */
internal val Minecraft.guiCursorX: Double
    get() = mouseHandler.xpos() * window.guiScaledWidth / window.screenWidth.coerceAtLeast(1)

/** 游標在 GUI 座標中的垂直位置。 */
internal val Minecraft.guiCursorY: Double
    get() = mouseHandler.ypos() * window.guiScaledHeight / window.screenHeight.coerceAtLeast(1)
