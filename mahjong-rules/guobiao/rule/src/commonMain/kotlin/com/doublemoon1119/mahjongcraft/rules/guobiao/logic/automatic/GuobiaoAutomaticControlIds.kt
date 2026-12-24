package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.automatic

import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata

/** 國標麻將專屬的本局自動操作控制 ID。 */
object GuobiaoAutomaticControlIds {
    /** 可以補花時自動補花。只在玩家可以不補花時提供。 */
    val AUTO_REPLACE_FLOWERS: String = MahjongCraftMetadata.id("guobiao/auto_replace_flowers")
}
