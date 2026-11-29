package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.common.internal.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.JoinReason
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.LeaveReason
import com.doublemoon1119.mahjongcraft.flow.common.room.repository.RoomSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.room.service.RoomEventPublisher
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.RoomUpdateEventDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.RoomUpdatePayloadDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.model.toDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.toDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.snapshot.toDto
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.AiCharacterSnapshotDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.PlayerIdentitySender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid

/**
 * 將房間事件與收件玩家可見的最新快照組成封包。沒有快照或玩家不在線時不送出。
 *
 * @property roomSnapshotRepository 玩家可見的房間快照來源。
 * @property tableStateDelivery 統一檢查桌子來源並序列化桌況封包交付的邊界。
 * @property authoritativeStateStore 讀取仍存在的權威房間，避免使用已移除的 read-side 快照。
 * @property serverHolder 目前伺服器與有效收件玩家。
 * @property playerIdentities 房間真人參與者的普通名稱同步器。
 * @property json 封包序列化設定。
 * @property characterSnapshots 已授權桌子角色的公開同步。
 * @property networkRegistries 規則擴充資料的線路轉換註冊表。
 */
class RoomEventPublisherImpl(
    private val roomSnapshotRepository: RoomSnapshotRepository,
    private val tableStateDelivery: TableStateDelivery,
    private val authoritativeStateStore: AuthoritativeStateStore,
    private val serverHolder: ServerHolder,
    private val playerIdentities: PlayerIdentitySender,
    private val json: NetworkJson,
    private val characterSnapshots: AiCharacterSnapshotDelivery,
    private val networkRegistries: NetworkDtoRegistries,
) : RoomEventPublisher {
    override suspend fun publishJoin(roomId: Uuid, targetPlayerId: Uuid, joinedPlayerId: Uuid, reason: JoinReason) {
        send(roomId, targetPlayerId, RoomUpdateEventDto.Join(joinedPlayerId.toString(), reason.toDto()))
    }

    override suspend fun publishLeave(roomId: Uuid, targetPlayerId: Uuid, leftPlayerId: Uuid, reason: LeaveReason) {
        send(roomId, targetPlayerId, RoomUpdateEventDto.Leave(leftPlayerId.toString(), reason.toDto()))
    }

    override suspend fun publishReady(roomId: Uuid, targetPlayerId: Uuid, readyPlayerId: Uuid, isReady: Boolean) {
        send(roomId, targetPlayerId, RoomUpdateEventDto.Ready(readyPlayerId.toString(), isReady))
    }

    override suspend fun publishConfigChanged(roomId: Uuid, targetPlayerId: Uuid, newConfig: MahjongRuleConfig) {
        send(roomId, targetPlayerId, RoomUpdateEventDto.ConfigChanged(newConfig.toDto(networkRegistries)))
    }

    /**
     * 傳送房間事件、目前快照與真人玩家名稱。
     *
     * @param roomId 要查詢快照的房間。
     * @param targetPlayerId 快照的觀察者及封包收件玩家。
     * @param event 要與快照一起傳送的房間事件。
     */
    private suspend fun send(roomId: Uuid, targetPlayerId: Uuid, event: RoomUpdateEventDto) {
        val ticket = tableStateDelivery.capture(roomId) ?: return
        tableStateDelivery.prepareAndSend(
            ticket = ticket,
            prepare = {
                authoritativeStateStore.getRoom(roomId) ?: return@prepareAndSend null
                val snapshot = roomSnapshotRepository.getSnapshot(roomId, targetPlayerId) ?: return@prepareAndSend null
                val player = serverHolder.findPlayer(targetPlayerId) ?: return@prepareAndSend null
                playerIdentities.send(targetPlayerId, (snapshot.playerIds.filterNot { it in snapshot.aiPlayerIds } + snapshot.excludedPlayerIds.filterNot { it in snapshot.excludedAiPlayerIds }))
                PreparedRoomUpdate(
                    player = player,
                    payload = RoomUpdatePayloadDto(
                        roomId = roomId.toString(),
                        event = event,
                        snapshot = snapshot.toDto(networkRegistries),
                    ),
                )
            },
            send = { prepared ->
                characterSnapshots.sendAuthorized(prepared.player, roomId, null, prepared.payload.snapshot.playerIds.map(::parseCanonicalUuid).toSet())
                MahjongChannels.roomUpdate.sendTo(prepared.player, json, prepared.payload)
            },
        )
    }

    /**
     * 已在主執行緒準備完成、可在最後檢查後立即送出的房間更新。
     *
     * @property player 已驗證仍在線的收件玩家。
     * @property payload 已序列化所需內容的房間更新 payload。
     */
    private data class PreparedRoomUpdate(
        val player: ServerPlayer,
        val payload: RoomUpdatePayloadDto,
    )
}
