package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.answerKeepAlive
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.disconnectPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.newServerPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.placeNewPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.gameServer
import com.mojang.authlib.GameProfile
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelOutboundHandlerAdapter
import io.netty.channel.ChannelPromise
import io.netty.channel.embedded.EmbeddedChannel
import io.netty.util.ReferenceCountUtil
import net.minecraft.core.UUIDUtil
import net.minecraft.network.Connection
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.PacketFlow
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import java.util.WeakHashMap
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 伺服器自動測試的機器人玩家。
 *
 * - 經原版的玩家加入流程進入伺服器，在玩家清單中與真人玩家一樣是線上玩家。
 * - 連線接在記憶體中的通道上，伺服器送出的封包直接丟掉。
 * - 只回覆伺服器的連線確認，機器人不會因為沒有回應而被斷線。
 * - 名稱固定，離線模式下的 UUID 由名稱決定，伺服器重新啟動後以同一個名稱加入就是同一位玩家。
 */
internal object AutotestBotPlayer {
    /** 每位在線機器人的連線，以它的連線處理器找。離開或存檔清理時移除。以自身同步讀寫。 */
    private val connections = WeakHashMap<ServerGamePacketListenerImpl, Connection>()

    /** 正在經玩家加入流程放進玩家清單的機器人連線。只在伺服器主執行緒讀寫。 */
    private val joining = mutableSetOf<Connection>()

    /**
     * 讓一位機器人玩家加入伺服器。需要在伺服器主執行緒上呼叫。
     *
     * @param server 目前伺服器。
     * @param name 玩家名稱。
     * @return 已加入的玩家。
     */
    fun join(server: MinecraftServer, name: String): ServerPlayer = join(server, GameProfile(UUIDUtil.createOfflinePlayerUUID(name), name))

    /**
     * 讓一位指定身分的機器人玩家加入伺服器。原版依 UUID 挑選預設外觀，需要特定外觀時使用。需要在伺服器主執行緒上呼叫。
     *
     * @param server 目前伺服器。
     * @param profile 玩家的 UUID 與名稱。
     * @return 已加入的玩家。
     */
    fun join(server: MinecraftServer, profile: GameProfile): ServerPlayer {
        val player = newServerPlayer(server, profile)
        val connection = Connection(PacketFlow.SERVERBOUND)
        // 通道建立時會通知連線它已經連上；送往機器人的封包經過丟棄的處理器，不會累積在記憶體中。
        EmbeddedChannel(DiscardingOutbound(player), connection)
        joining += connection
        try {
            placeNewPlayer(server, connection, player)
        } finally {
            joining -= connection
        }
        synchronized(connections) { connections[player.connection] = connection }
        return player
    }

    /**
     * 連線是否為正在加入的機器人。需要在伺服器主執行緒上呼叫。
     *
     * @param connection 正在放進玩家清單的連線。
     * @return 由 [join] 加入的機器人連線時為 true。
     */
    fun isJoining(connection: Connection): Boolean = connection in joining

    /**
     * 機器人玩家的識別碼。離線模式下由名稱決定，不在線時也查得到。
     *
     * @param name 玩家名稱。
     * @return 玩家識別碼。
     */
    fun playerIdOf(name: String): Uuid = UUIDUtil.createOfflinePlayerUUID(name).toKotlinUuid()

    /**
     * 讓一位機器人玩家與連線中斷時相同地離開伺服器。之後以同一個名稱 [join] 就是重新連線。需要在伺服器主執行緒上呼叫。
     *
     * @param player 要離開的機器人玩家。
     */
    fun leave(player: ServerPlayer) {
        val connection = synchronized(connections) { connections.remove(player.connection) }
        if (connection == null) {
            disconnectPlayer(player, LEAVE_REASON)
            return
        }
        // 與真的連線中斷相同：先關閉通道，再由連線處理中斷；載入器的離線事件掛在這一步。
        connection.disconnect(Component.literal(LEAVE_REASON))
        connection.handleDisconnection()
    }

    /**
     * 移除 [server] 上所有機器人的連線紀錄。存檔清理時呼叫；正常關服中斷玩家不經過 [leave]。
     *
     * @param server 要清理的伺服器。
     */
    fun forget(server: MinecraftServer) {
        synchronized(connections) { connections.keys.removeIf { listener -> listener.player.gameServer === server } }
    }

    /** 機器人離線時寫進伺服器紀錄的原因。 */
    private const val LEAVE_REASON = "Autotest bot disconnected"

    /**
     * 丟掉送往機器人的封包。遇到連線確認時代替用戶端回覆。
     *
     * @property player 這條連線的玩家。
     */
    private class DiscardingOutbound(private val player: ServerPlayer) : ChannelOutboundHandlerAdapter() {
        override fun write(context: ChannelHandlerContext, message: Any, promise: ChannelPromise) {
            answerKeepAlive(player, message)
            ReferenceCountUtil.release(message)
            promise.setSuccess()
        }
    }
}
