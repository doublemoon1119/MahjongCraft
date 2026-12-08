@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.PlayerReplyTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryKind
import net.minecraft.server.level.ServerPlayer
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 每位在線玩家目前的連線。
 *
 * 玩家加入時建立新連線，離線時移除；兩者都在伺服器主執行緒發生。查詢讀取不可變的發布值，任何執行緒都可呼叫。
 */
@OptIn(ExperimentalAtomicApi::class)
class ObserverConnectionRegistry {
    /** 以玩家索引的目前連線。 */
    private val connections = AtomicReference<Map<Uuid, MinecraftObserverConnection>>(emptyMap())

    /** 連線登記與移除時通知的對象，在伺服器主執行緒呼叫。 */
    private val listeners = mutableListOf<ObserverConnectionListener>()

    /**
     * 登記連線變化的通知對象。在登記加入與離線事件之前呼叫。
     *
     * @param listener 通知對象。
     */
    fun addListener(listener: ObserverConnectionListener) {
        listeners += listener
    }

    /**
     * 登記加入與離線事件。
     *
     * @param events 登記事件用的伺服器事件來源。
     */
    fun registerEvents(events: ServerEvents) {
        events.onPlayerJoin(::connect)
        events.withEntryKind(WorldEntryKind.CLEANUP).onPlayerDisconnect(::disconnect)
    }

    /**
     * 取得玩家目前的連線。
     *
     * @param observerId 玩家。
     * @return 目前的連線。玩家不在線時為 `null`。
     */
    fun current(observerId: Uuid): MinecraftObserverConnection? = connections.load()[observerId]

    /**
     * 取得請求所在的連線，只在它仍是玩家目前的連線時回傳。
     *
     * @param reply 原請求的回覆對象。
     * @return 請求所在的連線。玩家已換線或離線時為 `null`。
     */
    fun of(reply: PlayerReplyTarget): MinecraftObserverConnection? = current(reply.playerId)?.takeIf { reply.isFrom(it.listener) }

    /**
     * 取得玩家目前所在的連線，只在它就是已登記的連線時回傳。必須在伺服器主執行緒呼叫。
     *
     * @param player 玩家。
     * @return 玩家所在的連線。尚未登記或已換線時為 `null`。
     */
    fun of(player: ServerPlayer): MinecraftObserverConnection? = current(player.uuid.toKotlinUuid())?.takeIf { it.listener === player.connection }

    /** 清除所有連線。換伺服器工作階段時呼叫。 */
    fun clear() {
        connections.store(emptyMap())
    }

    /** 為剛加入的玩家建立新連線。 */
    private fun connect(player: ServerPlayer) {
        connect(MinecraftObserverConnection(player.connection, player.uuid.toKotlinUuid()))
    }

    /**
     * 把 [connection] 登記為玩家目前的連線，取代舊連線。
     *
     * @param connection 新的連線。
     */
    internal fun connect(connection: MinecraftObserverConnection) {
        listeners.forEach { it.connecting(connection.observerId) }
        update { it + (connection.observerId to connection) }
        listeners.forEach { it.connected(connection) }
    }

    /** 移除離線玩家的連線。已被新連線取代時不動。 */
    private fun disconnect(player: ServerPlayer) {
        val observerId = player.uuid.toKotlinUuid()
        val removed = connections.load()[observerId]?.takeIf { it.listener === player.connection } ?: return
        update { current -> if (current[observerId] === removed) current - observerId else current }
        listeners.forEach { it.disconnected(removed) }
    }

    /** 以 [transform] 原子替換目前的值。 */
    private inline fun update(transform: (Map<Uuid, MinecraftObserverConnection>) -> Map<Uuid, MinecraftObserverConnection>) {
        while (true) {
            val current = connections.load()
            if (connections.compareAndSet(current, transform(current))) return
        }
    }
}
