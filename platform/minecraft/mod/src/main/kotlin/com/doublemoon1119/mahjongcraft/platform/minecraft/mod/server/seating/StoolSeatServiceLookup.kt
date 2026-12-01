package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating

import net.minecraft.server.level.ServerLevel

/**
 * 以伺服器世界找出所屬存檔的麻將凳乘坐服務。整個遊戲程序共用，不保存任何存檔的物件。
 */
fun interface StoolSeatServiceLookup {
    /**
     * 找出這個世界所屬存檔的乘坐服務。
     *
     * @param level 凳子所在的伺服器世界。
     * @return 乘坐服務；沒有開啟中的存檔時為 null。
     */
    fun find(level: ServerLevel): MahjongStoolSeatService?
}
