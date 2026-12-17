package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.result

import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverAudienceSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverResultDelivery
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverResultDeliveryState
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestMarker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestMarkerChannel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateTicket
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid

/** [DebugResultMarkers] 讀取的交付進度、連線與桌子來源，以及送出標記的方式。都在伺服器執行緒呼叫。 */
internal interface DebugResultMarkerEnvironment {
    /**
     * 一筆局結算或一場的終局對一條連線的交付進度。
     *
     * @param connection 連線。
     * @param venueId 場地。
     * @param target 局結算或終局。
     * @return 交付進度。
     */
    fun deliveryState(connection: ObserverConnection, venueId: Uuid, target: DebugResultMarkerTarget): ObserverResultDeliveryState

    /**
     * 連線在場地上卡住的交付錯誤。
     *
     * @param connection 連線。
     * @param venueId 場地。
     * @return 錯誤。沒有時為 null。
     */
    fun deliveryFailure(connection: ObserverConnection, venueId: Uuid): Throwable?

    /**
     * 玩家目前的連線。
     *
     * @param observerId 玩家。
     * @return 連線。不在線時為 null。
     */
    fun currentConnection(observerId: Uuid): ObserverConnection?

    /**
     * 桌子來源是否仍是目前的來源。
     *
     * @param source 擷取的桌子來源。
     * @return 仍是時為 true。
     */
    fun isCurrent(source: TableStateTicket): Boolean

    /**
     * 連線上是否還有接受封包的玩家。
     *
     * @param connection 連線。
     * @param server 伺服器。
     * @return 有時為 true。
     */
    fun hasCurrentPlayer(connection: ObserverConnection, server: MinecraftServer): Boolean

    /**
     * 在連線上送出標記。
     *
     * @param connection 連線。
     * @param server 伺服器。
     * @param marker 標記。
     * @throws IllegalStateException 沒有送出時，例如連線不能收標記的頻道。
     */
    fun send(connection: ObserverConnection, server: MinecraftServer, marker: AutotestMarker)
}

/**
 * 遊戲裡的 [DebugResultMarkerEnvironment]。
 *
 * @property delivery 結果交付。
 * @property audience 玩家目前的連線。
 * @property tableStateDelivery 桌子來源。
 * @property json 標記的序列化設定。
 */
internal class MinecraftResultMarkerEnvironment(
    private val delivery: ObserverResultDelivery,
    private val audience: ObserverAudienceSource,
    private val tableStateDelivery: TableStateDelivery,
    private val json: NetworkJson,
) : DebugResultMarkerEnvironment {
    override fun deliveryState(connection: ObserverConnection, venueId: Uuid, target: DebugResultMarkerTarget) = when (target) {
        is DebugResultMarkerTarget.Round -> delivery.roundDeliveryState(
            connection = connection,
            venueId = venueId,
            loadGeneration = target.key.match.loadGeneration,
            matchId = target.key.match.matchId,
            sequence = target.key.sequence,
        )
        is DebugResultMarkerTarget.MatchFinal -> delivery.matchResultDeliveryState(
            connection = connection,
            venueId = venueId,
            loadGeneration = target.match.loadGeneration,
            matchId = target.match.matchId,
        )
    }

    override fun deliveryFailure(connection: ObserverConnection, venueId: Uuid): Throwable? = delivery.deliveryFailure(connection, venueId)

    override fun currentConnection(observerId: Uuid): ObserverConnection? = audience.currentConnection(observerId)

    override fun isCurrent(source: TableStateTicket): Boolean = tableStateDelivery.isCurrent(source)

    override fun hasCurrentPlayer(connection: ObserverConnection, server: MinecraftServer): Boolean = (connection as? MinecraftObserverConnection)?.currentPlayer(server) != null

    override fun send(connection: ObserverConnection, server: MinecraftServer, marker: AutotestMarker) {
        val player = checkNotNull((connection as? MinecraftObserverConnection)?.currentPlayer(server)) { "The connection has no current player" }
        sendMarker(ModPackets.transport, player, marker)
    }

    /**
     * 送出一個標記。玩家的連線不能收標記的頻道時丟出例外，不當成已送出。
     *
     * @param transport 傳輸層。
     * @param player 收件玩家。
     * @param marker 標記。
     * @throws IllegalStateException 頻道不能用或標記編碼不出來時。
     */
    internal fun sendMarker(transport: PacketTransport, player: ServerPlayer, marker: AutotestMarker) {
        val channel = AutotestMarkerChannel.channel
        check(transport.isAvailable(player, channel.channelId)) { "The marker channel ${channel.channelId} is not available for marker ${marker.sequence}" }
        val payload = checkNotNull(channel.encode(json, marker)) { "Marker ${marker.sequence} could not be encoded" }
        transport.dispatch(player, transport.prepare(channel.channelId, payload))
    }
}
