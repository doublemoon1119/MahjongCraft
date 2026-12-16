package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table

import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflineMatchPause
import net.minecraft.server.level.ServerLevel

/**
 * 以伺服器世界找出所屬存檔的離線暫停狀態。整個遊戲程序共用，不保存任何存檔的物件。
 */
fun interface OfflineMatchPauseLookup {
    /**
     * @param level 實體所在的伺服器世界。
     * @return 離線暫停狀態；沒有開啟中的存檔或不在可處理業務的階段時為 null。
     */
    fun find(level: ServerLevel): OfflineMatchPause?
}
