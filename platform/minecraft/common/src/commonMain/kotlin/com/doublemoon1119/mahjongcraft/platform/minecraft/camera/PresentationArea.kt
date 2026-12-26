package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

/**
 * 牌桌上方的演出佔用的範圍，從座位這一側看過去。
 *
 * @property halfWidth 從桌子中心到左右兩側的距離。
 * @property bottom 下緣離桌面多高。
 * @property top 上緣離桌面多高。
 * @property front 最靠近座位的部分離桌子中心多遠。
 */
data class PresentationArea(
    val halfWidth: Double,
    val bottom: Double,
    val top: Double,
    val front: Double,
) {
    /** 各種演出佔用的範圍。 */
    companion object {
        /** 胡大牌的演出，包含飛到前方的牌。 */
        val SHOWCASE: PresentationArea = PresentationArea(halfWidth = 1.9, bottom = 0.0, top = 2.5, front = 1.0)
    }
}
