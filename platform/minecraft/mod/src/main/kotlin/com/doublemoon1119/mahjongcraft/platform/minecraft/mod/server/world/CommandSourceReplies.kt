package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.messageReceiver
import net.minecraft.commands.CommandSourceStack
import net.minecraft.server.level.ServerPlayer

/**
 * 取得延後回覆的收件來源。必須在伺服器主執行緒呼叫。
 *
 * - 玩家來源：改成玩家表中同一個 UUID 目前的玩家；玩家已不在玩家表，或那條連線已不接受訊息時沒有收件來源。
 * - 其他來源（例如控制台）：不變。
 *
 * @receiver 原指令來源。
 * @return 收件來源；玩家已離線或連線已關閉時為 null。
 */
internal fun CommandSourceStack.forCurrentConnection(): CommandSourceStack? {
    val player = entity as? ServerPlayer ?: return this
    val current = server.playerList.getPlayer(player.uuid) ?: return null
    return if (current.connection.isAcceptingMessages) withSource(current.messageReceiver) else null
}
