package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.TrackingPlayers
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 從目前伺服器與位置索引取得桌級交付的來源。
 *
 * @property serverHolder 目前伺服器與啟動身分。
 * @property locations 已發布的桌子位置索引。
 */
internal class ServerTableStateDeliveryEnvironment(
    private val serverHolder: ServerHolder,
    private val locations: TableLocationRegistry,
) : TableStateDeliveryEnvironment {
    override val sessionId: Uuid? get() = serverHolder.sessionId()

    override fun locationEntry(tableId: Uuid): TableLocationEntry? = locations.get(tableId)

    override fun trackingObservers(entry: TableLocationEntry): Set<Uuid> {
        val server = serverHolder.current() ?: return emptySet()
        check(server.isSameThread) { "Table observer capture must run on the server thread" }
        val dimension = ResourceLocation.tryParse(entry.location.dimensionId) ?: return emptySet()
        val world = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension)) ?: return emptySet()
        return TrackingPlayers.of(world, BlockPos(entry.location.x, entry.location.y, entry.location.z))
            .mapTo(mutableSetOf()) { it.uuid.toKotlinUuid() }
    }
}
