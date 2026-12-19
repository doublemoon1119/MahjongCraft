package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

/** 結算排名面板全部展開後會碰到桌面時，整個面板該往上墊高多少。 */
object SettlementPanelLift {
    /** 面板下緣與桌面之間至少保留的世界高度，讓直立的手牌不擋到面板。 */
    const val TABLE_CLEARANCE = 0.3

    /**
     * 面板要往上墊高的距離。面板出現時就依最高的樣子算好，整段播放期間不變，展開時面板不會移動。
     *
     * @param fullBottom 面板最高時的下緣，以面板的文字座標表示（往下為正）。
     * @param originAboveTable 面板原點在桌面上方的世界高度。
     * @param scale 面板一個文字座標單位的世界長度。
     * @return 往上墊高的距離，以面板的文字座標表示。不需要墊高時為 0。
     */
    fun raise(fullBottom: Float, originAboveTable: Double, scale: Float): Float {
        val allowedBottom = ((originAboveTable - TABLE_CLEARANCE) / scale).toFloat()
        return (fullBottom - allowedBottom).coerceAtLeast(0f)
    }
}
