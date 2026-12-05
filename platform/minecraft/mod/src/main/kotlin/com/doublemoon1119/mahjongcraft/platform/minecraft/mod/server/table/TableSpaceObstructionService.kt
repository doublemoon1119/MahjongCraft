package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table

import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableSpaceCellDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableSpaceObstructionDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableSpaceObstructionPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableSpaceObstructionSync
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 定期檢查等待開局的桌子擺牌層是否被擋住，並把被擋住的格子同步給該房間在線的真人成員。
 *
 * 只檢查有房間且尚未開局的桌子。沒有房間的桌子可以自由擺放裝飾。送給誰、何時清除由 [TableSpaceObstructionSync] 決定。
 * - 有格子的標示經 [TableStateDelivery.sendRecorded] 以產生它的位置條目送出：條目已被取代或開始移除時不送，收件連線也記給移除通知。
 * - 清除只移除客戶端的標示，不檢查位置條目，只送給收件玩家目前的連線。位置條目被取代後，舊標示的清除仍能送達。
 *
 * @property store 房間與對局的權威狀態。
 * @property locations 麻將桌位置索引。
 * @property delivery 桌子來源檢查與收件記錄。
 * @property connections 收件玩家目前的連線。
 * @property json 封包序列化設定。
 */
class TableSpaceObstructionService(
    private val store: AuthoritativeStateStore,
    private val locations: TableLocationRegistry,
    private val delivery: TableStateDelivery,
    private val connections: ObserverConnectionRegistry,
    private val json: NetworkJson,
) {
    /** 目前啟用的伺服器。session 外為 null。 */
    private var activeServer: MinecraftServer? = null

    /** 啟用 session 後經過的 tick 數。 */
    private var elapsedTicks: Long = 0L

    /** 已送出的標示與收件玩家。 */
    private val sync = TableSpaceObstructionSync()

    /**
     * 註冊伺服器 tick 事件。
     *
     * @param events 登記事件用的伺服器事件來源。
     */
    fun registerEvents(events: ServerEvents) {
        events.onServerTickEnd { server ->
            if (activeServer !== server) return@onServerTickEnd
            elapsedTicks += 1
            if (elapsedTicks % CHECK_INTERVAL_TICKS == 0L) refresh(server)
        }
    }

    /**
     * 啟用指定伺服器的檢查。
     *
     * @param server 目前的伺服器。
     */
    fun startSession(server: MinecraftServer) {
        activeServer = server
        elapsedTicks = 0L
        sync.reset()
    }

    /** 停止檢查並忘記已送出的標示。玩家斷線時客戶端自行清除。 */
    fun stopSession() {
        activeServer = null
        sync.reset()
    }

    /**
     * 檢查所有等待開局的桌子並送出有變化的標示。已不在等待中的桌子送出清除。
     *
     * @param server 目前的伺服器。
     */
    private fun refresh(server: MinecraftServer) {
        val state = store.state.value
        val waitingRooms = state.rooms.filterKeys { tableId -> tableId !in state.games }
        val findPlayer = { id: Uuid -> server.playerList.getPlayer(id.toJavaUuid()) }
        deliver(findPlayer, sync.retain(waitingRooms.keys))
        waitingRooms.forEach { (tableId, room) ->
            val entry = locations.get(tableId)
            val location = entry?.location
            val world = location?.let { resolveWorld(server, it) }
            if (entry == null || location == null || world == null) {
                deliver(findPlayer, sync.clear(tableId))
                return@forEach
            }
            deliver(findPlayer, sync.clearReplaced(tableId, entry))
            val cells = TableSpaceObstructionScanner.obstructedCells(world, BlockPos(location.x, location.y, location.z))
                ?: return@forEach
            val payload = TableSpaceObstructionPayloadDto(
                tableId = tableId.toString(),
                dimensionId = location.dimensionId,
                cells = cells.map { TableSpaceCellDto(it.x, it.y, it.z) },
            )
            val recipientIds = room.humanPlayerIds.filterTo(mutableSetOf()) { server.playerList.getPlayer(it.toJavaUuid()) != null }
            deliver(findPlayer, sync.update(tableId, payload, recipientIds, entry))
        }
    }

    /**
     * 依序把標示送給仍在線的收件玩家目前的連線。
     *
     * - 清除直接送出。
     * - 有格子的標示以產生它的位置條目檢查來源並記錄收件連線。
     *
     * @param findPlayer 依 UUID 找在線玩家。
     * @param deliveries 要送出的標示。
     */
    internal fun deliver(findPlayer: (Uuid) -> ServerPlayer?, deliveries: List<TableSpaceObstructionDelivery>) {
        deliveries.forEach { marker ->
            val player = findPlayer(marker.recipientId) ?: return@forEach
            val connection = connections.of(player) ?: return@forEach
            if (marker.payload.cells.isEmpty()) {
                MahjongChannels.tableSpaceObstruction.sendTo(player, json, marker.payload)
                return@forEach
            }
            val ticket = delivery.ticketFor(marker.source) ?: return@forEach
            delivery.sendRecorded(ticket, connection) { MahjongChannels.tableSpaceObstruction.sendTo(player, json, marker.payload) }
        }
    }

    /**
     * 依桌子位置查詢世界。
     *
     * @param server 目前的伺服器。
     * @param location 桌子位置。
     * @return 桌子所在世界。維度不存在時為 null。
     */
    private fun resolveWorld(server: MinecraftServer, location: TableLocation): ServerLevel? {
        val id = ResourceLocation.tryParse(location.dimensionId) ?: return null
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, id))
    }

    /** 檢查頻率。 */
    private companion object {
        /** 兩次檢查之間的 tick 數。 */
        const val CHECK_INTERVAL_TICKS: Long = 10L
    }
}
