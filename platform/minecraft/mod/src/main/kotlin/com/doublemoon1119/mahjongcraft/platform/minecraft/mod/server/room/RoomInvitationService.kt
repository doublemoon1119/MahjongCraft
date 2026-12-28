package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoomParticipantIdentity
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomRosterChangePolicy
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.AllowRoomParticipantUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.JoinRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.LeaveRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.session.ServerSessionAuthority
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.TABLE_REACH_DISTANCE
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitation
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitationObstacle
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitationObstaclesDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitationPreferences
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitationRequestDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitations
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedbackPublisher
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

/**
 * 房主邀請線上玩家，以及被邀請的玩家以邀請加入房間。
 *
 * - 房主、房間、名額與距離都以伺服器目前的狀態判斷，用戶端送來的識別碼只用來指定對象。
 * - 邀請不保留座位，也不略過加入房間的檢查。
 * - 傳送只發生在以有效的邀請成功加入之後，見 [accept]。
 *
 * @param authority 這個世界 session 的房間、對局與玩家佔用關係。
 * @property rosterPolicy 加入房間時的名冊位置限制。
 * @property leaveRoom 離開房間的權威操作，加入後無法傳送時使用。
 * @property allowParticipant 解除排除的權威操作。
 * @property invitations 目前有效的邀請。
 * @property preferences 哪些玩家不接收邀請。
 * @property world 查詢玩家與牌桌的位置，並移動玩家。
 * @property configState 目前的伺服器設定。
 * @property moduleRegistry 找出房間設定所屬的規則。
 * @property feedbackPublisher 發布玩家回饋。
 * @property dispatchers 提供伺服器主執行緒。
 */
class RoomInvitationService internal constructor(
    authority: ServerSessionAuthority,
    private val rosterPolicy: RoomRosterChangePolicy,
    private val leaveRoom: LeaveRoomUseCase,
    private val allowParticipant: AllowRoomParticipantUseCase,
    private val invitations: RoomInvitations,
    private val preferences: RoomInvitationPreferences,
    private val world: RoomInvitationWorld,
    private val configState: MinecraftServerConfigState,
    private val moduleRegistry: MahjongModuleRegistry,
    private val feedbackPublisher: MinecraftPlayerFeedbackPublisher,
    private val dispatchers: CoroutineDispatchers,
) {
    /** 房間倉庫。 */
    private val rooms = authority.rooms

    /** 對局倉庫。 */
    private val games = authority.games

    /** 玩家佔用關係。 */
    private val memberships = authority.memberships

    /**
     * 更新玩家是否接收邀請。
     *
     * @param playerId 送出設定的玩家。
     * @param accepts 是否接收邀請。
     */
    fun setAcceptsInvitations(playerId: Uuid, accepts: Boolean) {
        preferences.set(playerId, accepts)
    }

    /**
     * 玩家離線時清除是否接收邀請的設定。
     *
     * @param playerId 離線的玩家。
     */
    fun onDisconnected(playerId: Uuid) {
        preferences.forget(playerId)
    }

    /**
     * 處理選擇畫面的要求：有指定玩家時先發出邀請，再回覆目前不能邀請的玩家。
     *
     * @param hostId 送出要求的玩家。
     * @param request 用戶端送來的要求。
     * @return 給畫面的回覆。送出者不是這張桌子的房主，或房間不在等待中時為 null。
     */
    suspend fun handle(hostId: Uuid, request: RoomInvitationRequestDto): RoomInvitationObstaclesDto? = withContext(dispatchers.main) {
        val tableId = parseCanonicalUuidOrNull(request.tableId) ?: return@withContext null
        val invitedPlayerId = request.invitedPlayerId?.let { parseCanonicalUuidOrNull(it) ?: return@withContext null }
        if (memberships.getVenueId(hostId) != tableId) return@withContext null
        if (invitedPlayerId != null) invite(hostId, invitedPlayerId)
        val room = rooms.getRoom(tableId)?.takeIf { it.hostId == hostId } ?: return@withContext null
        RoomInvitationObstaclesDto(
            tableId = tableId.toString(),
            invitedPlayerId = invitedPlayerId?.toString(),
            obstacles = buildMap {
                (world.onlinePlayers() - hostId).forEach { playerId ->
                    obstacle(room, playerId)?.let { put(playerId.toString(), it) }
                }
            },
        )
    }

    /**
     * 房主邀請一位線上玩家加入目前的房間，並解除對方在這個房間的排除。結果以訊息回覆房主。
     *
     * @param hostId 發出邀請的玩家。
     * @param invitedPlayerId 要邀請的玩家。
     */
    suspend fun invite(hostId: Uuid, invitedPlayerId: Uuid): Unit = withContext(dispatchers.main) {
        val refusal = inviteOrRefuse(hostId, invitedPlayerId)
        if (refusal != null) feedbackPublisher.publish(hostId, refusal)
    }

    /**
     * [invite] 的內容。
     *
     * @param hostId 發出邀請的玩家。
     * @param invitedPlayerId 要邀請的玩家。
     * @return 沒有發出邀請的原因。已發出時為 null。
     */
    private suspend fun inviteOrRefuse(hostId: Uuid, invitedPlayerId: Uuid): MinecraftPlayerFeedback? {
        val tableId = memberships.getVenueId(hostId) ?: return MinecraftPlayerFeedback.PlayerNotInGame
        val room = rooms.getRoom(tableId)
            ?: return if (games.getTableState(tableId) != null) MinecraftPlayerFeedback.GameAlreadyStarted else MinecraftPlayerFeedback.PlayerNotInGame
        if (room.hostId != hostId) return MinecraftPlayerFeedback.NotGameHost
        if (room.isFull) return MinecraftPlayerFeedback.RoomInvitationRoomFull
        val obstacle = obstacle(room, invitedPlayerId)
        val invitedName = world.nameOf(invitedPlayerId) ?: return MinecraftPlayerFeedback.RoomInvitationPlayerOffline
        if (obstacle != null) return MinecraftPlayerFeedback.RoomInvitationRefused(invitedName, obstacle)
        val hostName = world.nameOf(hostId) ?: return MinecraftPlayerFeedback.PlayerNotInGame
        val location = world.locationOf(tableId) ?: return MinecraftPlayerFeedback.TableNotReachable
        room.admission.excludedParticipants[RoomParticipantIdentity.player(invitedPlayerId)]?.let { previousPlayerId ->
            when (val allowed = allowParticipant(tableId, hostId, previousPlayerId)) {
                is Outcome.Success -> Unit
                is Outcome.Error -> return MinecraftRoomFeedbackResolver.allowRejoiningError(allowed.error)
            }
        }
        val invitation = invitations.issue(hostId, invitedPlayerId, tableId, room.admission.instanceId)
            ?: return MinecraftPlayerFeedback.RoomInvitationRefused(invitedName, RoomInvitationObstacle.INVITED_RECENTLY)
        feedbackPublisher.publish(
            playerId = invitedPlayerId,
            feedback = MinecraftPlayerFeedback.RoomInvitationReceived(
                invitationId = invitation.id,
                hostName = hostName,
                ruleModuleId = moduleRegistry.getModule(room.gameConfig.ruleConfig).id,
                tableLocation = location,
                inOtherDimension = world.distance(invitedPlayerId, location) == null,
                teleports = configState.current.roomInvitationTeleportEnabled,
            ),
        )
        feedbackPublisher.publish(hostId, MinecraftPlayerFeedback.RoomInvitationSent(invitedName))
        return null
    }

    /**
     * 目前不能邀請玩家的原因。
     *
     * @param room 房主的房間。
     * @param playerId 要邀請的玩家。
     * @return 不能邀請的原因，可以邀請時為 null。
     */
    private suspend fun obstacle(room: Room, playerId: Uuid): RoomInvitationObstacle? = when {
        playerId in room.playerIds -> RoomInvitationObstacle.IN_THIS_ROOM
        memberships.getVenueId(playerId) != null -> RoomInvitationObstacle.AT_ANOTHER_TABLE
        !preferences.accepts(playerId) -> RoomInvitationObstacle.DECLINES_INVITATIONS
        invitations.wasInvitedRecently(room.hostId, playerId) -> RoomInvitationObstacle.INVITED_RECENTLY
        else -> null
    }

    /**
     * 被邀請的玩家以邀請加入房間。沒有加入時回覆原因，邀請在有效時間內可以再試一次。
     *
     * 離牌桌太遠時：
     *
     * - 沒有開放傳送：不加入，告訴玩家牌桌位置與距離。
     * - 開放傳送：先確認桌邊有安全的位置，成功加入之後才傳送。沒有安全的位置時不加入也不傳送；
     *   加入期間位置剛好被擋住時退出房間。
     *
     * @param playerId 使用邀請的玩家。
     * @param invitationId 邀請的識別碼。
     */
    suspend fun accept(playerId: Uuid, invitationId: Uuid): Unit = withContext(dispatchers.main) {
        feedbackPublisher.publish(playerId, acceptAndDescribe(playerId, invitationId))
    }

    /**
     * [accept] 的內容。
     *
     * @param playerId 使用邀請的玩家。
     * @param invitationId 邀請的識別碼。
     * @return 給玩家的結果。
     */
    private suspend fun acceptAndDescribe(playerId: Uuid, invitationId: Uuid): MinecraftPlayerFeedback {
        val invitation = invitations.find(invitationId, playerId) ?: return MinecraftPlayerFeedback.RoomInvitationExpired
        val room = rooms.getRoom(invitation.tableId)
        if (room == null || room.admission.instanceId != invitation.roomInstanceId) {
            return if (room == null && games.getTableState(invitation.tableId) != null) {
                MinecraftPlayerFeedback.GameAlreadyStarted
            } else {
                MinecraftPlayerFeedback.RoomInvitationRoomGone
            }
        }
        if (memberships.getVenueId(playerId) != null) return MinecraftPlayerFeedback.PlayerAlreadyInGame
        if (room.isFull) return MinecraftPlayerFeedback.RoomInvitationRoomFull
        val location = world.locationOf(invitation.tableId) ?: return MinecraftPlayerFeedback.RoomInvitationRoomGone
        if (isBesideTable(playerId, location)) return join(playerId, invitation) ?: joined(invitation)
        if (!configState.current.roomInvitationTeleportEnabled) return tooFar(playerId, location)
        if (world.findArrival(playerId, location) == null) return MinecraftPlayerFeedback.RoomInvitationNoSafePlace
        join(playerId, invitation)?.let { return it }
        // 加入期間世界可能已經改變，移動前重新找一次位置。
        val arrival = world.findArrival(playerId, location)
        if (arrival == null) {
            leaveRoom(invitation.tableId, playerId)
            return MinecraftPlayerFeedback.RoomInvitationNoSafePlace
        }
        world.move(playerId, location, arrival)
        return joined(invitation)
    }

    /**
     * 讓用過的邀請失效。
     *
     * @param invitation 玩家用來加入的邀請。
     * @return 已加入的回饋。
     */
    private fun joined(invitation: RoomInvitation): MinecraftPlayerFeedback {
        invitations.consume(invitation.id)
        return MinecraftPlayerFeedback.GameJoined
    }

    /**
     * 加入邀請的房間。等待寫入期間房間可能重開、邀請可能過期，所以在寫入的同一刻再確認一次。
     *
     * @param playerId 使用邀請的玩家。
     * @param invitation 有效的邀請。
     * @return 沒有加入的原因。成功時為 null。
     */
    private suspend fun join(playerId: Uuid, invitation: RoomInvitation): MinecraftPlayerFeedback? {
        var refusal: MinecraftPlayerFeedback? = null
        val joinInvitedRoom = JoinRoomUseCase(
            roomRepository = rooms,
            membershipRepository = memberships,
            rosterPolicy = { before, after ->
                refusal = when {
                    before.admission.instanceId != invitation.roomInstanceId -> MinecraftPlayerFeedback.RoomInvitationRoomGone
                    !invitations.isWithinTime(invitation) -> MinecraftPlayerFeedback.RoomInvitationExpired
                    else -> null
                }
                refusal == null && rosterPolicy.allows(before, after)
            },
        )
        return when (val joined = joinInvitedRoom(invitation.tableId, playerId)) {
            is Outcome.Success -> null
            is Outcome.Error -> refusal ?: when (joined.error) {
                is RoomError.RoomIsFull -> MinecraftPlayerFeedback.RoomInvitationRoomFull
                is RoomError.RoomNotFound -> MinecraftPlayerFeedback.RoomInvitationRoomGone
                else -> MinecraftRoomFeedbackResolver.joinError(joined.error)
            }
        }
    }

    /**
     * 玩家是否在桌邊，與從房間畫面加入使用相同的距離。
     *
     * @param playerId 玩家識別碼。
     * @param location 牌桌位置。
     * @return 在同一個維度而且夠近時為 true。
     */
    private fun isBesideTable(playerId: Uuid, location: TableLocation): Boolean = world.distance(playerId, location)?.let { it <= MAX_JOIN_DISTANCE } == true

    /**
     * 離牌桌太遠的回饋。
     *
     * @param playerId 玩家識別碼。
     * @param location 牌桌位置。
     * @return 帶有牌桌位置與目前距離的回饋。
     */
    private fun tooFar(playerId: Uuid, location: TableLocation): MinecraftPlayerFeedback = MinecraftPlayerFeedback.RoomInvitationTooFar(
        tableLocation = location,
        distance = world.distance(playerId, location)?.roundToInt(),
    )

    /** 加入房間的距離限制。 */
    companion object {
        /** 從房間畫面或以邀請加入時，玩家到牌桌的最大距離，以格為單位。 */
        internal const val MAX_JOIN_DISTANCE: Double = TABLE_REACH_DISTANCE
    }
}
