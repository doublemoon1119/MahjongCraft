package com.doublemoon1119.mahjongcraft.platform.minecraft.background

/** 底圖放進不同大小的面板時的延展方式。尺寸與邊框以介面單位計算，底圖解析度較高時不影響畫出的大小。 */
sealed interface BackgroundScaling {
    /** 整張拉伸到面板大小。 */
    data object Stretch : BackgroundScaling

    /**
     * 從左上角開始重複鋪排。
     *
     * @property width 一張底圖的寬度。
     * @property height 一張底圖的高度。
     */
    data class Tile(val width: Int, val height: Int) : BackgroundScaling

    /**
     * 四個角維持大小，邊與中央重複鋪排。
     *
     * @property width 底圖的寬度。
     * @property height 底圖的高度。
     * @property left 左側邊框的寬度。
     * @property top 頂端邊框的高度。
     * @property right 右側邊框的寬度。
     * @property bottom 底端邊框的高度。
     */
    data class NineSlice(
        val width: Int,
        val height: Int,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
    ) : BackgroundScaling
}
