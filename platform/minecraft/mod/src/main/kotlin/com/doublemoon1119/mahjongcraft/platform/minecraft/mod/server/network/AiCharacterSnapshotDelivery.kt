package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid

/** 已授權桌況旁的公開角色交付邊界，不提供查詢或授權。 */
interface AiCharacterSnapshotDelivery {
    /**
     * 在既有交付來源檢查後同步角色。只在伺服器主執行緒呼叫。
     *
     * 角色資料與權威狀態一起保存；送出前確認保存的權威狀態中，這張桌子就是 [source] 這個物件，房主、排除名單與名冊因此都與
     * 已授權的桌況一致。保存的資料還沒接上時不送，視為成功。
     *
     * @param player 已驗證收件者。
     * @param tableId 已授權桌子。
     * @param source 已授權桌況所依據的權威對局或房間。
     * @return 已送出、內容未變或沒有可送的資料時為 true。保存的權威狀態與 [source] 不一致時為 false，呼叫端稍後再試。
     */
    fun sendAuthorized(player: ServerPlayer, tableId: Uuid, source: Any): Boolean

    /**
     * 忘記這條連線在這張桌子最近送出的內容，下次一定重送。客戶端已清掉這張桌子的角色時呼叫。
     *
     * @param player 收件者。
     * @param tableId 桌子。
     */
    fun forget(player: ServerPlayer, tableId: Uuid)

    /**
     * 忘記這條連線在所有桌子最近送出的內容，下次一定重送。客戶端開始新的同步輪次、清掉所有桌子的角色時呼叫。
     *
     * @param player 收件者。
     */
    fun forgetAll(player: ServerPlayer)
}
