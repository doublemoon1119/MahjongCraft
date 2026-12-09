package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import net.minecraft.server.level.ServerLevel
import kotlin.uuid.Uuid

/**
 * 載入中、由對局或等待室管理的實體。擁有者可能改變時（換場、回到等待室、表演識別碼被作廢、實體加入世界或開始被玩家追蹤），
 * 已載入實體的登記不等實體自己的 tick，直接請它重新判斷。
 *
 * 實作端的 tick 照常判斷；這裡的判斷只決定是否移除，不推進動畫、不播放聲音。
 */
interface RecheckedManagedEntity {
    /** 所屬場地。不受管理、尚未指派或保存資料無效時為 null。 */
    val managedTableId: Uuid?

    /**
     * 依已發布的權威狀態與表演識別碼重新判斷，已不屬於場地目前的擁有者時移除自己；無法判斷時不動。只在伺服器主執行緒呼叫。
     *
     * @param level 實體所在的伺服器世界。
     */
    fun recheckManagement(level: ServerLevel)
}
