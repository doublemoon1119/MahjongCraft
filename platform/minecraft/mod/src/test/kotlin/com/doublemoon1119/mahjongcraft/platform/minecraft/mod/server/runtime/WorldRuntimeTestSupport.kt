@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.mojang.brigadier.CommandDispatcher
import net.minecraft.commands.CommandSourceStack
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import net.minecraft.server.dedicated.DedicatedServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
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
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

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
     * @return 執行環境。
     */
    fun runtime(server: MinecraftServer = server()): WorldRuntime = WorldRuntime(server = server, services = allocate(WorldEntryServices::class.java))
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
