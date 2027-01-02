package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.commands.CommandSource
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer

/** 讓略過建構子的玩家也有 [messageReceiver]。這個版本的收件對象在玩家的建構子中建立，所以補上一個。 */
fun ServerPlayer.prepareMessageReceiver() {
    ServerPlayer::class.java.getDeclaredField("commandSource").apply { isAccessible = true }.set(this, IgnoredMessages())
}

/** 不處理訊息的收件對象。 */
private class IgnoredMessages : CommandSource {
    override fun sendSystemMessage(message: Component) = Unit

    override fun acceptsSuccess(): Boolean = false

    override fun acceptsFailure(): Boolean = false

    override fun shouldInformAdmins(): Boolean = false
}
