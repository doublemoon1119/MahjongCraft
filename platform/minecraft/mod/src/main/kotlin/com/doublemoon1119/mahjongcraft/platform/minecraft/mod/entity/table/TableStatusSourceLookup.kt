package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table

import net.minecraft.server.level.ServerLevel

/** 以伺服器世界找出所屬存檔的 [TableStatusSource]。整個遊戲程序共用，不保存任何存檔的物件。 */
fun interface TableStatusSourceLookup {
    /**
     * @param level 實體所在的伺服器世界。
     * @return 面板的即時資料來源；沒有開啟中的存檔或不在可處理業務的階段時為 null。
     */
    fun find(level: ServerLevel): TableStatusSource?
}
