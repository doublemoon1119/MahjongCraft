package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.network.dto.config.toDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverInteractionReply
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewReplicator
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.TableInteractionHolders
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.TableOccupancyPayloadDto
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid

/**
 * 會開啟桌子畫面的占用回覆。回覆經視圖同步送出：同一條連線先收到這張桌子的視圖，再以同一份權威狀態收到占用回覆，
 * 畫面開啟時手上的房間或對局內容因此一定與占用一致。
 *
 * - 點擊桌子：登記互動資格，回覆綁定這次點擊的資格記錄。同一條連線再次點擊同一張桌子時，新回覆取代尚未送出的舊回覆。
 * - 離房、被移出房間：不建立互動資格。原房間實例仍在時不回覆，房間內容由視圖交付。
 *
 * 只在伺服器主執行緒使用。
 *
 * @property replicator 視圖同步。
 * @property connections 玩家目前的連線。
 * @property holders 互動資格。
 * @property delivery 桌子來源的有效性。
 * @property serverHolder 目前伺服器。
 * @property json 封包序列化設定。
 * @property networkRegistries 規則擴充資料的線路轉換註冊表。
 */
class TableOccupancyReplies(
    private val replicator: ObserverViewReplicator,
    private val connections: ObserverConnectionRegistry,
    private val holders: TableInteractionHolders,
    private val delivery: TableStateDelivery,
    private val serverHolder: ServerHolder,
    private val json: NetworkJson,
    private val networkRegistries: NetworkDtoRegistries,
) {
    /**
     * 玩家點擊桌子後回覆目前的占用。
     *
     * @param player 點擊的玩家。
     * @param ticket 點擊時的桌子來源。
     */
    fun requestForClick(player: ServerPlayer, ticket: TableStateTicket) {
        val connection = connections.of(player) ?: return
        val holder = holders.record(connection, ticket)
        replicator.requestInteraction(
            connection = connection,
            venueId = ticket.tableId,
            reply = Reply(ticket = ticket, departedRoomInstanceId = null, supersedesPending = true) { holders.isCurrent(holder) },
        )
    }

    /**
     * 玩家離開或被移出房間後回覆目前的占用。同一個房間實例仍在時不回覆。
     *
     * @param player 離開或被移出的玩家。
     * @param ticket 操作時的桌子來源。
     * @param departedRoomInstanceId 玩家剛離開或被移出的房間實例。
     */
    fun requestAfterDeparture(player: ServerPlayer, ticket: TableStateTicket, departedRoomInstanceId: Uuid?) {
        val connection = connections.of(player) ?: return
        replicator.requestInteraction(
            connection = connection,
            venueId = ticket.tableId,
            reply = Reply(ticket = ticket, departedRoomInstanceId = departedRoomInstanceId, supersedesPending = false) {
                connections.current(connection.observerId) === connection && delivery.isCurrent(ticket)
            },
        )
    }

    /**
     * 一次占用回覆。
     *
     * @property ticket 互動時的桌子來源。
     * @property departedRoomInstanceId 玩家剛離開或被移出的房間實例。不是離開後的回覆時為 null。
     * @property supersedesPending 是否取代同一連線同一桌子尚未完成的同類回覆。
     * @property isQualified 互動資格是否仍有效。
     */
    private inner class Reply(
        private val ticket: TableStateTicket,
        private val departedRoomInstanceId: Uuid?,
        override val supersedesPending: Boolean,
        private val isQualified: () -> Boolean,
    ) : ObserverInteractionReply {
        override fun isStillWanted(sample: AuthoritativeStateSnapshot): Boolean = isQualified() && !isSameDepartedRoom(sample)

        override fun send(connection: ObserverConnection, venueId: Uuid, sample: AuthoritativeStateSnapshot): ObserverInteractionReply.Result {
            if (!isStillWanted(sample)) return ObserverInteractionReply.Result.DISCARDED
            val server = serverHolder.current() ?: return ObserverInteractionReply.Result.DISCARDED
            val player = (connection as MinecraftObserverConnection).currentPlayer(server) ?: return ObserverInteractionReply.Result.DISCARDED
            MahjongChannels.tableOccupancy.sendTo(player, json, payload(sample))
            return ObserverInteractionReply.Result.DELIVERED
        }

        /** 樣本中仍是玩家剛離開的同一個房間實例。 */
        private fun isSameDepartedRoom(sample: AuthoritativeStateSnapshot): Boolean = departedRoomInstanceId != null && sample.rooms[ticket.tableId]?.admission?.instanceId == departedRoomInstanceId

        /** 依樣本組出占用回覆，一律附上桌子座標。座標讓客戶端判斷玩家是否還在桌子附近。 */
        private fun payload(sample: AuthoritativeStateSnapshot): TableOccupancyPayloadDto {
            val game = sample.games[ticket.tableId]
            val room = sample.rooms[ticket.tableId]
            val location = ticket.entry.location
            return TableOccupancyPayloadDto(
                tableId = ticket.tableId.toString(),
                occupancy = when {
                    game != null -> TableOccupancyDto.GAME
                    room != null -> TableOccupancyDto.ROOM
                    else -> TableOccupancyDto.VACANT
                },
                playingPlayerIds = game?.tableState?.players?.map { it.id.toString() }.orEmpty(),
                playingAiPlayerIds = game?.aiPlayerIds?.map(Uuid::toString).orEmpty(),
                playingGameConfig = game?.let { GameConfig(it.tableState.config, it.flowConfig).toDto(networkRegistries) },
                dimensionId = location.dimensionId,
                tableX = location.x,
                tableY = location.y,
                tableZ = location.z,
            )
        }
    }
}
