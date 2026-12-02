package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.common.internal.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverSnapshotSender
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.JoinReason
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.LeaveReason
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.toSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.room.repository.RoomSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.room.service.RoomEventPublisher
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.RoomUpdateEventDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.RoomUpdatePayloadDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.SnapshotClearedPayloadDto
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
 * 將房間事件組成封包送給收件玩家。玩家不在線時都不送出。
 *
 * - 加入、離開、準備與設定變更：附上收件玩家可見的最新快照，沒有快照時不送出。
 * - 房間已更新與離開者的最後一次通知：從權威房間即時裁切，不讀快照，交付條件見 [RoomDeliveryDecisions]。
 * - 解散：送出清除場地內容的封包，見 [publishDissolved]。
 *
 * @property roomSnapshotRepository 玩家可見的房間快照來源。
 * @property tableStateDelivery 統一檢查桌子來源並序列化桌況封包交付的邊界。
 * @property authoritativeStateStore 讀取仍存在的權威房間，避免使用已移除的 read-side 快照。
 * @property serverHolder 目前伺服器與有效收件玩家。
 * @property playerIdentities 房間真人參與者的普通名稱同步器。
 * @property json 封包序列化設定。
 * @property characterSnapshots 已授權桌子角色的公開同步。
 * @property networkRegistries 規則擴充資料的線路轉換註冊表。
 * @property observerSnapshots 解散時送出清除場地內容的封包，在場地仍沒有房間與對局時才送出。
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
    private val observerSnapshots: ObserverSnapshotSender,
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
     * 從這次提交的房間裁切收件者的快照，連同房間已更新事件送出。準備與最後送出前都以 [RoomDeliveryDecisions.updated] 確認仍可交付，
     * 送出前也確認收件者仍是同一個連線。
     */
    override suspend fun publishUpdated(room: Room, targetPlayerId: Uuid) {
        val ticket = tableStateDelivery.capture(room.id) ?: return
        tableStateDelivery.prepareAndSend(
            ticket = ticket,
            prepare = {
                if (!RoomDeliveryDecisions.updated(authoritativeStateStore.state.value, room, targetPlayerId)) return@prepareAndSend null
                val player = serverHolder.findPlayer(targetPlayerId) ?: return@prepareAndSend null
                sendIdentities(targetPlayerId, room)
                player
            },
            send = { player ->
                if (!RoomDeliveryDecisions.updated(authoritativeStateStore.state.value, room, targetPlayerId)) return@prepareAndSend
                if (serverHolder.findPlayer(targetPlayerId) !== player) return@prepareAndSend
                sendRoomUpdate(player, room, targetPlayerId, RoomUpdateEventDto.Updated)
            },
        )
    }

    /**
     * 依 [RoomDeliveryDecisions.departed] 交付離開者的最後一次通知，不寫入快照。
     *
     * - 是否已登記為觀察者在準備時讀取快照判斷。準備與最後送出前各判斷一次，送出時以當下的房間重新裁切，也確認收件者仍是同一個連線。
     * - 場地已沒有房間也沒有對局時送出清除場地內容的封包。
     */
    override suspend fun publishDeparted(roomId: Uuid, departedPlayerId: Uuid, roomInstanceId: Uuid, reason: LeaveReason) {
        val ticket = tableStateDelivery.capture(roomId) ?: return
        val event = RoomUpdateEventDto.Leave(departedPlayerId.toString(), reason.toDto())
        tableStateDelivery.prepareAndSend(
            ticket = ticket,
            prepare = {
                val isRegistered = roomSnapshotRepository.getSnapshot(roomId, departedPlayerId)?.isInRoom == false
                val decide = { RoomDeliveryDecisions.departed(authoritativeStateStore.state.value, roomId, departedPlayerId, roomInstanceId, isRegistered) }
                val view = decide()
                if (view == RoomDeliveryDecisions.DepartedView.Skip) return@prepareAndSend null
                val player = serverHolder.findPlayer(departedPlayerId) ?: return@prepareAndSend null
                if (view is RoomDeliveryDecisions.DepartedView.InRoom) sendIdentities(departedPlayerId, view.room)
                player to decide
            },
            send = { (player, decide) ->
                if (serverHolder.findPlayer(departedPlayerId) !== player) return@prepareAndSend
                when (val view = decide()) {
                    is RoomDeliveryDecisions.DepartedView.InRoom -> sendRoomUpdate(player, view.room, departedPlayerId, event)
                    RoomDeliveryDecisions.DepartedView.Cleared ->
                        MahjongChannels.snapshotCleared.sendTo(player, json, SnapshotClearedPayloadDto(id = roomId.toString()))
                    RoomDeliveryDecisions.DepartedView.Skip -> Unit
                }
            },
        )
    }

    override suspend fun publishDissolved(roomId: Uuid, targetPlayerId: Uuid) {
        observerSnapshots.send(roomId, targetPlayerId, null)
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
     * 同步收件者看得到的真人成員名稱。
     *
     * @param targetPlayerId 收件者。
     * @param room 用來裁切的房間。
     */
    private suspend fun sendIdentities(targetPlayerId: Uuid, room: Room) {
        val snapshot = room.toSnapshot(targetPlayerId)
        playerIdentities.send(targetPlayerId, (snapshot.playerIds.filterNot { it in snapshot.aiPlayerIds } + snapshot.excludedPlayerIds.filterNot { it in snapshot.excludedAiPlayerIds }))
    }

    /**
     * 從 [room] 裁切收件者的快照，連同事件與角色資料送出。只在最後送出階段呼叫。
     *
     * @param player 收件連線。
     * @param room 用來裁切的房間。
     * @param targetPlayerId 收件者。
     * @param event 房間事件。
     */
    private fun sendRoomUpdate(player: ServerPlayer, room: Room, targetPlayerId: Uuid, event: RoomUpdateEventDto) {
        val payload = RoomUpdatePayloadDto(
            roomId = room.id.toString(),
            event = event,
            snapshot = room.toSnapshot(targetPlayerId).toDto(networkRegistries),
        )
        characterSnapshots.sendAuthorized(player, room.id, null, room.playerIds.toSet())
        MahjongChannels.roomUpdate.sendTo(player, json, payload)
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
