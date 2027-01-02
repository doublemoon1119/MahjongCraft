package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.gameServer
import net.minecraft.server.level.ServerPlayer

/**
 * 判斷離線的這個連線是不是這位玩家目前唯一的連線，供依 UUID 動作的離線處理使用。
 *
 * - 玩家表中沒有這個 UUID，或玩家表中的玩家就是同一個連線處理器（同連線重生會換玩家物件、不換處理器）時為 `true`。
 * - 同一個 UUID 已有另一條仍在玩家表中的連線時為 `false`：那是新連線的狀態，舊連線晚到的離線不能清除或改變它。
 *
 * @receiver 離線的玩家。
 * @return 沒有其他仍連通的連線時為 `true`。
 */
internal fun ServerPlayer.hasNoOtherLiveConnection(): Boolean {
    val current = gameServer.playerList.getPlayer(uuid) ?: return true
    return current.connection === connection
}
