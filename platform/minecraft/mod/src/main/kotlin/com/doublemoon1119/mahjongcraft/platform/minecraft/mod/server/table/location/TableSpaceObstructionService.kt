package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.location

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableSpaceCellDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableSpaceObstructionDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableSpaceObstructionPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableSpaceObstructionSync
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 定期檢查等待開局的桌子擺牌層是否被擋住，並把被擋住的格子同步給該房間在線的真人成員。
 *
 * 只檢查有房間且尚未開局的桌子。沒有房間的桌子可以自由擺放裝飾。送給誰、何時清除由 [TableSpaceObstructionSync] 依每條連線最後
 * 成功排入的狀態決定：
 * - 有格子的標示經 [TableStateDelivery.sendRecorded] 以產生它的位置條目送出：條目已被取代或開始清理時不送，收件連線也記給移除通知。
 * - 清除只移除客戶端的標示，不檢查位置條目，只送給收件時的那條連線。
 * - 只有實際排入的標示才記下。拒送時（例如位置條目已被取代）不送也不記；拋出例外時另外記錄錯誤。兩者都保留該連線先前的紀錄，
 *   略過這條連線這張桌子在同一批之後的標示，繼續處理其他收件者與桌子；內容即使沒變，下一次檢查也會重送。
 * - 桌子有已確定的移除時整張桌子跳過，已送出的紀錄不動。移除送出動作正常結束後（沒有可送的連線也算）忘記該桌的紀錄而不送清除；
 *   客戶端處理移除時會一併清掉標示。
 *
 * @property store 房間與對局的權威狀態。
 * @property locations 麻將桌位置索引。
 * @property delivery 桌子來源檢查與收件記錄。
 * @property connections 收件玩家目前的連線。
 * @property json 封包序列化設定。
 * @property scanner 讀取世界找出擋住的格子。
 */
class TableSpaceObstructionService internal constructor(
    private val store: AuthoritativeStateStore,
    private val locations: TableLocationRegistry,
    private val delivery: TableStateDelivery,
    private val connections: ObserverConnectionRegistry,
    private val json: NetworkJson,
    private val scanner: TableSpaceCellScanner,
) {
    /** 記錄送出失敗，不中斷這次檢查。 */
    private val logger = mahjongCraftLogger(TableSpaceObstructionService::class)

    /** 目前啟用的伺服器。session 外為 null。 */
    private var activeServer: MinecraftServer? = null

    /** 啟用 session 後經過的 tick 數。 */
    private var elapsedTicks: Long = 0L

    /** 每條連線最後成功排入的標示。 */
    private val sync = TableSpaceObstructionSync<MinecraftObserverConnection>()

    init {
        delivery.onRemovalDelivered { ticket -> sync.forgetTable(ticket.tableId) }
    }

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
     * 檢查所有等待開局的桌子，送出跟各連線最後成功排入的內容不同的標示；已不在等待中的桌子送出清除。
     *
     * 有已確定移除的桌子整張跳過，不送標示也不送清除。
     *
     * @param server 目前的伺服器。
     */
    internal fun refresh(server: MinecraftServer) {
        sync.retainRecipients { connections.current(it.observerId) === it }
        val state = store.state.value
        val waitingRooms = state.rooms.filterKeys { tableId -> tableId !in state.games }
        val frozen = { tableId: Uuid -> delivery.hasCommittedRemoval(tableId) }
        deliver(server, sync.planRetain(waitingRooms.keys, skip = frozen))
        waitingRooms.forEach { (tableId, room) ->
            if (frozen(tableId)) return@forEach
            val entry = locations.get(tableId)
            val location = entry?.location
            val world = location?.let { resolveWorld(server, it) }
            if (entry == null || location == null || world == null) {
                deliver(server, sync.planClear(tableId))
                return@forEach
            }
            val cells = scanner.obstructedCells(world, BlockPos(location.x, location.y, location.z))
            if (cells == null) {
                deliver(server, sync.planReplaced(tableId, entry))
                return@forEach
            }
            val payload = TableSpaceObstructionPayloadDto(
                tableId = tableId.toString(),
                dimensionId = location.dimensionId,
                cells = cells.map { TableSpaceCellDto(it.x, it.y, it.z) },
            )
            val recipients = room.humanPlayerIds.mapNotNullTo(mutableSetOf()) { id ->
                server.playerList.getPlayer(id.toJavaUuid())?.let(connections::of)
            }
            deliver(server, sync.plan(tableId, payload, recipients, entry))
        }
    }

    /**
     * 依序送出標示，成功排入的記給 [sync]。
     *
     * - 清除直接送給收件時的連線。
     * - 有格子的標示以產生它的位置條目檢查來源並記錄收件連線。
     * - 一個收件者的某張桌子失敗後，略過它在這一批之後同一張桌子的標示，舊標示的清除不會排在新標示之後；其他桌子照常送出。
     *
     * @param server 目前的伺服器。
     * @param deliveries 要送出的標示。
     */
    internal fun deliver(server: MinecraftServer, deliveries: List<TableSpaceObstructionDelivery<MinecraftObserverConnection>>) {
        val failed = mutableSetOf<Pair<MinecraftObserverConnection, Uuid>>()
        deliveries.forEach { marker ->
            if (marker.recipient to marker.tableId in failed) return@forEach
            val sent = try {
                send(server, marker)
            } catch (failure: Exception) {
                logger.error("Failed to send the table space marker of table {}", marker.tableId, failure)
                false
            }
            if (sent) sync.delivered(marker) else failed += marker.recipient to marker.tableId
        }
    }

    /**
     * 送出一份標示。
     *
     * @return 已排入時為 true。
     */
    private fun send(server: MinecraftServer, marker: TableSpaceObstructionDelivery<MinecraftObserverConnection>): Boolean {
        val player = marker.recipient.currentPlayer(server) ?: return false
        if (marker.isClear) {
            MahjongChannels.tableSpaceObstruction.sendTo(player, json, marker.payload)
            return true
        }
        val ticket = delivery.ticketFor(marker.source) ?: return false
        return delivery.sendRecorded(ticket, marker.recipient) { MahjongChannels.tableSpaceObstruction.sendTo(player, json, marker.payload) }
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
