package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection

import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldPacketRoutes
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 一位玩家的一次登入連線。玩家重新登入時是另一條連線；同一條連線上重生仍是同一條。
 *
 * 每條原生連線只對應一個物件，由 [ObserverConnectionRegistry] 建立，比較時只看物件身分。
 *
 * @property listener 這條連線的原生處理器。
 * @property observerId 連線的玩家。
 */
class MinecraftObserverConnection internal constructor(
    internal val listener: ServerGamePacketListenerImpl,
    override val observerId: Uuid,
) : ObserverConnection {
    /**
     * 取得仍在這條連線上、仍接受封包的玩家。必須在伺服器主執行緒呼叫。
     *
     * @param server 目前的伺服器。
     * @return 玩家目前的物件。連線已換、已離線或不再接受封包時為 `null`。
     */
    fun currentPlayer(server: MinecraftServer): ServerPlayer? = WorldPacketRoutes.currentPlayerOf(server, listener, observerId.toJavaUuid())
}
