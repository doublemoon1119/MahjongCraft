package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverAudienceSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.TrackingPlayers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableInteractionHolders
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 以 Minecraft 原版的區塊追蹤決定可見範圍：客戶端正在接收麻將桌控制點所在區塊的玩家，就在這張桌子的可見範圍內。
 * 互動資格來自 [TableInteractionHolders]，連線來自 [ObserverConnectionRegistry]。
 *
 * 不維護可見範圍的名單：玩家走遠、離線或區塊卸載後自然不再出現在查詢結果中。所有方法都只在伺服器主執行緒呼叫。
 *
 * @property locations 麻將桌位置索引。
 * @property serverHolder 取得目前伺服器與世界。
 * @property holders 互動資格。
 * @property connections 玩家目前的連線。
 */
class ChunkTrackingObserverAudienceSource(
    private val locations: TableLocationRegistry,
    private val serverHolder: ServerHolder,
    private val holders: TableInteractionHolders,
    private val connections: ObserverConnectionRegistry,
) : ObserverAudienceSource {
    override fun trackingObserversById(): Map<Uuid, Set<Uuid>> {
        val server = serverHolder.current() ?: return emptyMap()
        return buildMap {
            locations.snapshot().forEach { (id, entry) ->
                val observerIds = trackingPlayers(server, entry.location).mapTo(mutableSetOf()) { player -> player.uuid.toKotlinUuid() }
                if (observerIds.isNotEmpty()) put(id, observerIds)
            }
        }
    }

    override fun isTracking(venueId: Uuid, observerId: Uuid): Boolean {
        val server = serverHolder.current() ?: return false
        val entry = locations.get(venueId) ?: return false
        return trackingPlayers(server, entry.location).any { it.uuid.toKotlinUuid() == observerId }
    }

    override fun interactingObserversById(): Map<Uuid, Set<Uuid>> = holders.interactingObserversById()

    override fun isInteracting(venueId: Uuid, observerId: Uuid): Boolean = holders.isInteracting(venueId, observerId)

    override fun currentConnection(observerId: Uuid): ObserverConnection? = connections.current(observerId)

    /** 正在接收位置所在區塊的玩家。維度不存在時為空。 */
    private fun trackingPlayers(server: MinecraftServer, location: TableLocation): List<ServerPlayer> {
        val dimension = ResourceLocation.tryParse(location.dimensionId) ?: return emptyList()
        val world = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension)) ?: return emptyList()
        return TrackingPlayers.of(world, BlockPos(location.x, location.y, location.z))
    }
}
