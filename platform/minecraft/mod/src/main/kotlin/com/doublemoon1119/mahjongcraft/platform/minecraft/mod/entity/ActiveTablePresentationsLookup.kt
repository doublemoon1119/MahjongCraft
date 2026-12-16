package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import net.minecraft.server.level.ServerLevel

/**
 * 以伺服器世界找出所屬存檔各張桌子目前的表演識別碼。整個遊戲程序共用，不保存任何存檔的物件。
 */
fun interface ActiveTablePresentationsLookup {
    /**
     * @param level 實體所在的伺服器世界。
     * @return 各張桌子目前的表演識別碼；沒有開啟中的存檔或不在可處理業務的階段時為 null。
     */
    fun find(level: ServerLevel): ActiveTablePresentations?
}
