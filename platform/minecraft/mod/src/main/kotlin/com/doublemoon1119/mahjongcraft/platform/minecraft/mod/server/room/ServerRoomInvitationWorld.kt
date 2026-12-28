package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.VehicleSeatEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitationArrival
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import kotlin.math.sqrt
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 以目前的伺服器世界回答房間邀請的查詢並移動玩家。
 *
 * @property serverHolder 目前的伺服器與在線玩家。
 * @property tableLocations 牌桌位置索引。
 */
internal class ServerRoomInvitationWorld(
    private val serverHolder: ServerHolder,
    private val tableLocations: TableLocationRegistry,
) : RoomInvitationWorld {
    override fun onlinePlayers(): List<Uuid> = serverHolder.current()?.playerList?.players.orEmpty().map { it.uuid.toKotlinUuid() }

    override fun nameOf(playerId: Uuid): String? = serverHolder.findPlayer(playerId)?.gameProfile?.name

    override fun locationOf(tableId: Uuid): TableLocation? = tableLocations.get(tableId)?.location

    override fun distance(playerId: Uuid, location: TableLocation): Double? {
        val player = serverHolder.findPlayer(playerId) ?: return null
        if (player.serverLevel().dimension().location().toString() != location.dimensionId) return null
        return sqrt(player.distanceToSqr(location.x + BLOCK_CENTER, location.y + BLOCK_CENTER, location.z + BLOCK_CENTER))
    }

    override fun findArrival(playerId: Uuid, location: TableLocation): RoomInvitationArrival? {
        val player = serverHolder.findPlayer(playerId)?.takeIf { it.isAlive } ?: return null
        val world = worldOf(location) ?: return null
        return RoomInvitationArrival.around(location.x, location.y, location.z).firstOrNull { arrival ->
            VehicleSeatEnvironment.safeStanding(world, player, arrival.x, arrival.y, arrival.z) && !isDangerous(world, player, arrival)
        }
    }

    override fun move(playerId: Uuid, location: TableLocation, arrival: RoomInvitationArrival) {
        val player = serverHolder.findPlayer(playerId) ?: return
        val world = worldOf(location) ?: return
        player.teleportTo(world, arrival.x, arrival.y, arrival.z, arrival.yaw, 0f)
    }

    /**
     * 站立位置的腳下、腳部或頭部是否有會傷害玩家的方塊，例如火、岩漿塊、仙人掌與凋零玫瑰。
     *
     * @param world 目標世界。
     * @param player 要移動的玩家。
     * @param arrival 站立位置。
     * @return 有危險的方塊時為 true。
     */
    private fun isDangerous(world: ServerLevel, player: ServerPlayer, arrival: RoomInvitationArrival): Boolean {
        val floor = BlockPos.containing(arrival.x, arrival.y - FLOOR_DEPTH, arrival.z)
        val head = BlockPos.containing(arrival.x, arrival.y + player.bbHeight, arrival.z)
        return (floor.y..head.y).any { player.type.isBlockDangerous(world.getBlockState(floor.atY(it))) }
    }

    /**
     * 牌桌所在的世界。
     *
     * @param location 牌桌位置。
     * @return 找到的世界，否則為 null。
     */
    private fun worldOf(location: TableLocation): ServerLevel? {
        val dimension = ResourceLocation.tryParse(location.dimensionId) ?: return null
        return serverHolder.current()?.getLevel(ResourceKey.create(Registries.DIMENSION, dimension))
    }

    private companion object {
        /** 方塊中心相對方塊座標的偏移。 */
        const val BLOCK_CENTER: Double = 0.5

        /** 往腳底下方多深找踩著的方塊。 */
        const val FLOOR_DEPTH: Double = 0.1
    }
}
