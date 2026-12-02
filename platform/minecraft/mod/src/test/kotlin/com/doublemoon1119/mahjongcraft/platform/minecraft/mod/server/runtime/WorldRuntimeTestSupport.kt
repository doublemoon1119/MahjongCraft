@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.mojang.brigadier.CommandDispatcher
import io.netty.channel.embedded.EmbeddedChannel
import kotlinx.coroutines.CoroutineDispatcher
import net.minecraft.commands.CommandSourceStack
import net.minecraft.core.BlockPos
import net.minecraft.network.Connection
import net.minecraft.server.MinecraftServer
import net.minecraft.server.dedicated.DedicatedPlayerList
import net.minecraft.server.dedicated.DedicatedServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.minecraft.server.players.PlayerList
import net.minecraft.util.thread.BlockableEventLoop
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.chunk.LevelChunk
import sun.misc.Unsafe
import java.lang.reflect.Field
import java.util.Queue
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.coroutines.CoroutineContext
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

/**
 * 建立執行環境測試用的物件。
 *
 * 不啟動遊戲無法正常建立這些物件，因此略過建構子配置空的物件。大多數測試只轉交它們；需要的欄位以 [put] 寫入。
 */
internal object WorldRuntimeTestSupport {
    /** JDK 內部用來略過建構子配置物件的工具。 */
    private val unsafe: Unsafe = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as Unsafe

    /**
     * 配置一個不執行建構子的物件。
     *
     * @param T 物件型別。
     * @param type 物件類別。
     * @return 空的物件。
     */
    fun <T> allocate(type: Class<T>): T {
        MinecraftTestBootstrap.ensure()
        return type.cast(unsafe.allocateInstance(type))
    }

    /** @return 空的伺服器物件。 */
    fun server(): MinecraftServer = allocate(DedicatedServer::class.java)

    /**
     * 建立一個把 `execute` 排入 [queue]、不在呼叫端執行的伺服器。測試自行決定何時執行排入的工作。
     *
     * @param queue 接收排入工作的佇列。
     * @return 伺服器。
     */
    fun schedulingServer(queue: Queue<Runnable>): MinecraftServer {
        val server = server()
        put(server, BlockableEventLoop::class.java.getDeclaredField("pendingRunnables"), queue)
        return server
    }

    /**
     * 建立一個只有識別碼的玩家。
     *
     * @param id 玩家識別碼。
     * @return 玩家。
     */
    fun player(id: Uuid): ServerPlayer {
        val player = allocate(ServerPlayer::class.java)
        put(player, Entity::class.java.getDeclaredField("uuid"), id.toJavaUuid())
        return player
    }

    /**
     * 建立一個屬於 [server] 的玩家。
     *
     * @param id 玩家識別碼。
     * @param server 玩家所在的伺服器。
     * @return 玩家。
     */
    fun player(id: Uuid, server: MinecraftServer): ServerPlayer {
        val player = player(id)
        put(player, ServerPlayer::class.java.getDeclaredField("server"), server)
        return player
    }

    /**
     * 建立 [player] 的遊玩連線處理器，並把它設為玩家目前的連線。
     *
     * @param player 玩家。
     * @return 連線處理器。
     */
    fun listener(player: ServerPlayer): ServerGamePacketListenerImpl {
        val listener = allocate(ServerGamePacketListenerImpl::class.java)
        put(listener, ServerGamePacketListenerImpl::class.java.getDeclaredField("player"), player)
        put(player, ServerPlayer::class.java.getDeclaredField("connection"), listener)
        return listener
    }

    /**
     * 取得 [server] 玩家表中以 UUID 查找的表；伺服器還沒有玩家表時建立一個空的。
     *
     * @param server 伺服器。
     * @return 可寫入的查找表，與 `server.playerList.getPlayer` 讀的是同一份。
     */
    fun playerTable(server: MinecraftServer): MutableMap<UUID, ServerPlayer> {
        val listField = MinecraftServer::class.java.getDeclaredField("playerList").apply { isAccessible = true }
        val list = listField.get(server) as? PlayerList ?: allocate(DedicatedPlayerList::class.java).also { put(server, listField, it) }
        val tableField = PlayerList::class.java.getDeclaredField("playersByUUID").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST") // 原版的欄位型別。
        return tableField.get(list) as? MutableMap<UUID, ServerPlayer> ?: HashMap<UUID, ServerPlayer>().also { put(list, tableField, it) }
    }

    /**
     * 讓 [player] 以一條開著的新連線加入 [server]：建立連線處理器、設為玩家目前的連線，並放進玩家表（取代同 UUID 的舊項目）。
     *
     * @param player 玩家。
     * @param server 伺服器。
     * @return 連線處理器；[isAcceptingMessages][ServerGamePacketListenerImpl.isAcceptingMessages] 為 `true`，直到 [disconnect]。
     */
    fun connect(player: ServerPlayer, server: MinecraftServer): ServerGamePacketListenerImpl {
        val listener = listener(player)
        val connection = allocate(Connection::class.java)
        put(connection, Connection::class.java.getDeclaredField("channel"), EmbeddedChannel())
        put(listener, field(listener.javaClass, "connection"), connection)
        playerTable(server)[player.uuid] = player
        return listener
    }

    /**
     * 關閉連線，但不從玩家表移除（登出清理還沒更新玩家表的窗口）。
     *
     * @param listener 以 [connect] 建立的連線處理器。
     */
    fun disconnect(listener: ServerGamePacketListenerImpl) {
        val connection = field(listener.javaClass, "connection").apply { isAccessible = true }.get(listener) as Connection
        (Connection::class.java.getDeclaredField("channel").apply { isAccessible = true }.get(connection) as EmbeddedChannel).close()
    }

    /**
     * 在同一條連線上重生：建立同 UUID 的新玩家物件，設為連線處理器的玩家並放進玩家表，連線處理器不變。
     *
     * @param listener 連線處理器。
     * @param server 伺服器。
     * @return 重生後的玩家物件。
     */
    fun respawn(listener: ServerGamePacketListenerImpl, server: MinecraftServer): ServerPlayer {
        val respawned = player(listener.player.uuid.toKotlinUuid(), server)
        put(listener, ServerGamePacketListenerImpl::class.java.getDeclaredField("player"), respawned)
        put(respawned, ServerPlayer::class.java.getDeclaredField("connection"), listener)
        playerTable(server)[respawned.uuid] = respawned
        return respawned
    }

    /**
     * 在類別或它的父類別中找出欄位。
     *
     * @param type 起點類別。
     * @param name 欄位名稱。
     * @return 欄位。
     */
    private fun field(type: Class<*>, name: String): Field = generateSequence(type) { it.superclass }
        .firstNotNullOfOrNull { candidate -> candidate.declaredFields.firstOrNull { it.name == name } }
        ?: error("${type.name} has no field $name")

    /**
     * 建立一個屬於 [server] 的世界。
     *
     * @param server 世界所在的伺服器。
     * @return 世界。
     */
    fun level(server: MinecraftServer): ServerLevel {
        val level = allocate(ServerLevel::class.java)
        put(level, ServerLevel::class.java.getDeclaredField("server"), server)
        return level
    }

    /**
     * 寫入略過建構子配置的物件的欄位。
     *
     * @param target 物件。
     * @param owner 宣告欄位的類別。
     * @param name 欄位名稱。
     * @param value 欄位值。
     */
    fun put(target: Any, owner: Class<*>, name: String, value: Any) = put(target, owner.getDeclaredField(name), value)

    /**
     * 寫入略過建構子配置的物件的欄位。
     *
     * @param target 物件。
     * @param field 欄位。
     * @param value 欄位值。
     */
    private fun put(target: Any, field: Field, value: Any) {
        @Suppress("DEPRECATION") // 測試以 JDK 內部工具寫入略過建構子的物件，沒有其他方式。
        unsafe.putObject(target, unsafe.objectFieldOffset(field), value)
    }

    /**
     * 建立一個執行環境。服務組是空的物件，測試要用到的欄位需先以 [put] 寫入。
     *
     * @param server 執行環境的伺服器。
     * @param admission 執行環境的准入階段；預設就緒。
     * @return 執行環境。
     */
    fun runtime(server: MinecraftServer = server(), admission: WorldAdmission = WorldAdmission.READY): WorldRuntime = WorldRuntime(server = server, services = allocate(WorldEntryServices::class.java)).also { it.advanceAdmission(admission) }
}

/** 把工作排進佇列、由測試決定何時執行的 dispatcher，例如代替伺服器主執行緒。 */
internal class QueuedDispatcher : CoroutineDispatcher() {
    /** 排入的工作。 */
    val tasks = ConcurrentLinkedQueue<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        tasks += block
    }

    /** 執行並清空排入的工作，包含執行途中新排入的。 */
    fun drain() {
        while (true) (tasks.poll() ?: return).run()
    }
}

/**
 * 只提供主執行緒的 dispatcher 組。
 *
 * @property mainDispatcher 代替伺服器主執行緒的 dispatcher。
 */
internal class MainOnlyDispatchers(private val mainDispatcher: CoroutineDispatcher) : CoroutineDispatchers {
    override val main: CoroutineDispatcher get() = mainDispatcher
    override val io: CoroutineDispatcher get() = error("Not used in these tests")
    override val default: CoroutineDispatcher get() = error("Not used in these tests")
    override val aiDecision: CoroutineDispatcher get() = error("Not used in these tests")
    override val aiDecisionParallelism: Int get() = error("Not used in these tests")
}

/**
 * 記錄註冊到載入器事件的監聽器（例如 [WorldEventRouter] 與指令樹的登記），讓測試直接觸發。
 */
internal class RecordingServerEvents : ServerEvents {
    /** 伺服器生命週期監聽器，以事件名稱為鍵。 */
    val lifecycle = mutableMapOf<String, MutableList<(MinecraftServer) -> Unit>>()

    /** 破壞方塊之前的監聽器。 */
    val beforeBreak = mutableListOf<(ServerLevel, ServerPlayer, BlockPos, BlockState) -> Boolean>()

    /** 互動實體的監聽器。 */
    val useEntity = mutableListOf<(ServerPlayer, ServerLevel, InteractionHand, Entity) -> InteractionResult>()

    /** 指令登記的監聽器。 */
    val commands = mutableListOf<(CommandDispatcher<CommandSourceStack>) -> Unit>()

    /** 伺服器即將啟動的監聽器。 */
    val aboutToStart = mutableListOf<(MinecraftServer) -> Unit>()

    /** 玩家加入的監聽器。 */
    val playerJoin = mutableListOf<(ServerPlayer) -> Unit>()

    /** 玩家離線的監聽器。 */
    val playerDisconnect = mutableListOf<(ServerPlayer) -> Unit>()

    /** 區塊載入的監聽器。 */
    val chunkLoad = mutableListOf<(ServerLevel, LevelChunk) -> Unit>()

    /** 區塊卸載的監聽器。 */
    val chunkUnload = mutableListOf<(ServerLevel, LevelChunk) -> Unit>()

    /** 實體載入的監聽器。 */
    val entityLoad = mutableListOf<(Entity, ServerLevel) -> Unit>()

    /** 實體卸載的監聽器。 */
    val entityUnload = mutableListOf<(Entity, ServerLevel) -> Unit>()

    /** 方塊實體載入的監聽器。 */
    val blockEntityLoad = mutableListOf<(BlockEntity, ServerLevel) -> Unit>()

    /** 玩家開始追蹤實體的監聽器。 */
    val startTracking = mutableListOf<(Entity, ServerPlayer) -> Unit>()

    /** 玩家停止追蹤實體的監聽器。 */
    val stopTracking = mutableListOf<(Entity, ServerPlayer) -> Unit>()

    /** 破壞方塊之後的監聽器。 */
    val afterBreak = mutableListOf<(ServerLevel, ServerPlayer, BlockPos, BlockState, BlockEntity?) -> Unit>()

    /**
     * 記錄一個生命週期監聽器。
     *
     * @param name 事件名稱。
     * @param listener 監聽器。
     */
    private fun lifecycle(name: String, listener: (MinecraftServer) -> Unit) {
        lifecycle.getOrPut(name) { mutableListOf() } += listener
    }

    /**
     * 觸發一個生命週期事件。
     *
     * @param name 事件名稱。
     * @param server 事件的伺服器。
     */
    fun fire(name: String, server: MinecraftServer) = lifecycle[name].orEmpty().forEach { it(server) }

    override fun onServerAboutToStart(listener: (MinecraftServer) -> Unit) {
        aboutToStart += listener
    }

    override fun onServerStarted(listener: (MinecraftServer) -> Unit) = lifecycle("started", listener)

    override fun onServerStopping(listener: (MinecraftServer) -> Unit) = lifecycle("stopping", listener)

    override fun onServerStopped(listener: (MinecraftServer) -> Unit) = lifecycle("stopped", listener)

    override fun onServerTickStart(listener: (MinecraftServer) -> Unit) = lifecycle("tickStart", listener)

    override fun onServerTickEnd(listener: (MinecraftServer) -> Unit) = lifecycle("tickEnd", listener)

    override fun onPlayerJoin(listener: (ServerPlayer) -> Unit) {
        playerJoin += listener
    }

    override fun onPlayerDisconnect(listener: (ServerPlayer) -> Unit) {
        playerDisconnect += listener
    }

    override fun onChunkLoad(listener: (ServerLevel, LevelChunk) -> Unit) {
        chunkLoad += listener
    }

    override fun onChunkUnload(listener: (ServerLevel, LevelChunk) -> Unit) {
        chunkUnload += listener
    }

    override fun onEntityLoad(listener: (Entity, ServerLevel) -> Unit) {
        entityLoad += listener
    }

    override fun onEntityUnload(listener: (Entity, ServerLevel) -> Unit) {
        entityUnload += listener
    }

    override fun onBlockEntityLoad(listener: (BlockEntity, ServerLevel) -> Unit) {
        blockEntityLoad += listener
    }

    override fun onStartTracking(listener: (Entity, ServerPlayer) -> Unit) {
        startTracking += listener
    }

    override fun onStopTracking(listener: (Entity, ServerPlayer) -> Unit) {
        stopTracking += listener
    }

    override fun onBeforePlayerBreakBlock(listener: (ServerLevel, ServerPlayer, BlockPos, BlockState) -> Boolean) {
        beforeBreak += listener
    }

    override fun onAfterPlayerBreakBlock(listener: (ServerLevel, ServerPlayer, BlockPos, BlockState, BlockEntity?) -> Unit) {
        afterBreak += listener
    }

    override fun onRegisterCommands(listener: (CommandDispatcher<CommandSourceStack>) -> Unit) {
        commands += listener
    }

    override fun onPlayerUseEntity(listener: (ServerPlayer, ServerLevel, InteractionHand, Entity) -> InteractionResult) {
        useEntity += listener
    }
}
