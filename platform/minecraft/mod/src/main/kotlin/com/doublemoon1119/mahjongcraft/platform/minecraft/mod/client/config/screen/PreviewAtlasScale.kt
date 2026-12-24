package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

/** 計算合併圖片的複本要放大多少，才能保留新圖片的細節。 */
internal object PreviewAtlasScale {
    /** 複本邊長的上限，避免佔用太多顯示卡記憶體。原本就更大時不放大。 */
    const val MAXIMUM_SIDE: Int = 4096

    /**
     * 放得下新圖片所需的放大次數，每次長寬各為兩倍。
     *
     * @param originalWidth 原本圖片的寬度。
     * @param originalHeight 原本圖片的高度。
     * @param width 新圖片的寬度。
     * @param height 新圖片的高度。
     * @return 放大次數。新圖片沒有比較大時為 0。
     */
    fun doublings(originalWidth: Int, originalHeight: Int, width: Int, height: Int): Int = generateSequence(0) { it + 1 }.first { originalWidth shl it >= width && originalHeight shl it >= height }

    /**
     * 合併圖片最多可以放大的次數。
     *
     * @param width 合併圖片的寬度。
     * @param height 合併圖片的高度。
     * @param supportedSide 顯示卡支援的邊長上限。
     * @return 放大次數。
     */
    fun limit(width: Int, height: Int, supportedSide: Int): Int {
        val side = maxOf(width, height)
        val maximum = minOf(MAXIMUM_SIDE, supportedSide)
        return generateSequence(0) { it + 1 }.takeWhile { it == 0 || side shl it <= maximum }.last()
    }
}
