package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.mojang.brigadier.CommandDispatcher
import net.minecraft.commands.CommandSourceStack
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.chunk.LevelChunk
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 一個存檔的伺服器事件登記。只把監聽器收進清單，不向載入器註冊；由 [WorldEventRouter] 轉送。
 *
 * - 同一種事件依登記順序呼叫。
 * - [onBeforePlayerBreakBlock]：預設允許，依序詢問，遇到 `false` 立即停止並取消。
 * - [onPlayerUseEntity]：預設 [InteractionResult.PASS]，依序詢問，第一個不是 `PASS` 的結果立即採用。
 * - [onRegisterCommands] 與 [onServerAboutToStart] 不經存檔登記，呼叫時丟例外。
 */
@MahjongCraftInternalApi
class WorldServerEvents : ServerEvents {
    /** 伺服器啟動完成的監聽器。 */
    private val started = CopyOnWriteArrayList<(MinecraftServer) -> Unit>()

    /** 伺服器開始關閉的監聽器。 */
    private val stopping = CopyOnWriteArrayList<(MinecraftServer) -> Unit>()

    /** 伺服器完全關閉的監聽器。 */
    private val stopped = CopyOnWriteArrayList<(MinecraftServer) -> Unit>()

    /** tick 開始的監聽器。 */
    private val tickStart = CopyOnWriteArrayList<(MinecraftServer) -> Unit>()

    /** tick 結束的監聽器。 */
    private val tickEnd = CopyOnWriteArrayList<(MinecraftServer) -> Unit>()

    /** 玩家加入的監聽器。 */
    private val playerJoin = CopyOnWriteArrayList<(ServerPlayer) -> Unit>()

    /** 玩家離線的監聽器。 */
    private val playerDisconnect = CopyOnWriteArrayList<(ServerPlayer) -> Unit>()

    /** 區塊載入的監聽器。 */
    private val chunkLoad = CopyOnWriteArrayList<(ServerLevel, LevelChunk) -> Unit>()

    /** 區塊卸載的監聽器。 */
    private val chunkUnload = CopyOnWriteArrayList<(ServerLevel, LevelChunk) -> Unit>()

    /** 實體加入世界的監聽器。 */
    private val entityLoad = CopyOnWriteArrayList<(Entity, ServerLevel) -> Unit>()

    /** 實體離開世界的監聽器。 */
    private val entityUnload = CopyOnWriteArrayList<(Entity, ServerLevel) -> Unit>()

    /** 方塊實體加入世界的監聽器。 */
    private val blockEntityLoad = CopyOnWriteArrayList<(BlockEntity, ServerLevel) -> Unit>()

    /** 開始追蹤實體的監聽器。 */
    private val startTracking = CopyOnWriteArrayList<(Entity, ServerPlayer) -> Unit>()

    /** 停止追蹤實體的監聽器。 */
    private val stopTracking = CopyOnWriteArrayList<(Entity, ServerPlayer) -> Unit>()

    /** 破壞方塊之前的監聽器。 */
    private val beforeBreak = CopyOnWriteArrayList<(ServerLevel, ServerPlayer, BlockPos, BlockState) -> Boolean>()

    /** 破壞方塊之後的監聽器。 */
    private val afterBreak = CopyOnWriteArrayList<(ServerLevel, ServerPlayer, BlockPos, BlockState, BlockEntity?) -> Unit>()

    /** 互動實體的監聽器。 */
    private val useEntity = CopyOnWriteArrayList<(ServerPlayer, ServerLevel, InteractionHand, Entity) -> InteractionResult>()

    /** 存檔的物件在伺服器即將啟動時才建立，這個事件由程序層直接處理。 */
    override fun onServerAboutToStart(listener: (MinecraftServer) -> Unit): Unit = throw UnsupportedOperationException("About-to-start listeners are registered by the process, not by a world")

    override fun onServerStarted(listener: (MinecraftServer) -> Unit) {
        started += listener
    }

    override fun onServerStopping(listener: (MinecraftServer) -> Unit) {
        stopping += listener
    }

    override fun onServerStopped(listener: (MinecraftServer) -> Unit) {
        stopped += listener
    }

    override fun onServerTickStart(listener: (MinecraftServer) -> Unit) {
        tickStart += listener
    }

    override fun onServerTickEnd(listener: (MinecraftServer) -> Unit) {
        tickEnd += listener
    }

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

    /** 指令回呼由程序層登記，每個新的指令分派器都會重建指令樹；存檔不登記指令。 */
    override fun onRegisterCommands(listener: (CommandDispatcher<CommandSourceStack>) -> Unit): Unit = throw UnsupportedOperationException("Command trees are registered by the process, not by a world")

    override fun onPlayerUseEntity(listener: (ServerPlayer, ServerLevel, InteractionHand, Entity) -> InteractionResult) {
        useEntity += listener
    }

    /**
     * 通知啟動完成。全部監聽器依登記順序執行；某個監聽器拋出例外時其餘照常執行，最後拋出第一個例外，其餘為它的 suppressed。
     *
     * @param server 啟動完成的伺服器。
     */
    fun fireStarted(server: MinecraftServer) = fireAll(started, server)

    /**
     * 通知開始關閉。全部監聽器依登記順序執行；例外的處理與 [fireStarted] 相同。
     *
     * @param server 正在關閉的伺服器。
     */
    fun fireStopping(server: MinecraftServer) = fireAll(stopping, server)

    /**
     * 通知完全關閉。全部監聽器依登記順序執行；例外的處理與 [fireStarted] 相同。
     *
     * @param server 已關閉的伺服器。
     */
    fun fireStopped(server: MinecraftServer) = fireAll(stopped, server)

    /**
     * 執行一種生命週期事件的全部監聽器，失敗記在 [failures]，不往外拋。
     *
     * @param kind 事件種類。
     * @param server 事件的伺服器。
     * @param failures 收集失敗的地方。
     */
    internal fun fireLifecycle(kind: WorldLifecycleEvent, server: MinecraftServer, failures: WorldFailures) {
        val listeners = when (kind) {
            WorldLifecycleEvent.STARTED -> started
            WorldLifecycleEvent.STOPPING -> stopping
            WorldLifecycleEvent.STOPPED -> stopped
        }
        listeners.forEach { listener -> failures.attempt { listener(server) } }
    }

    /**
     * 執行全部監聽器，最後一次拋出收集到的失敗。
     *
     * @param listeners 監聽器。
     * @param server 事件的伺服器。
     */
    private fun fireAll(listeners: List<(MinecraftServer) -> Unit>, server: MinecraftServer) {
        val failures = WorldFailures()
        listeners.forEach { listener -> failures.attempt { listener(server) } }
        failures.throwIfAny()
    }

    /**
     * 通知 tick 開始。
     *
     * @param server 即將跑一個 tick 的伺服器。
     */
    fun fireTickStart(server: MinecraftServer) = tickStart.forEach { it(server) }

    /**
     * 通知 tick 結束。
     *
     * @param server 剛跑完一個 tick 的伺服器。
     */
    fun fireTickEnd(server: MinecraftServer) = tickEnd.forEach { it(server) }

    /**
     * 通知玩家加入。
     *
     * @param player 加入的玩家。
     */
    fun firePlayerJoin(player: ServerPlayer) = playerJoin.forEach { it(player) }

    /**
     * 通知玩家離線。
     *
     * @param player 離線的玩家。
     */
    fun firePlayerDisconnect(player: ServerPlayer) = playerDisconnect.forEach { it(player) }

    /**
     * 通知區塊載入。
     *
     * @param level 區塊所在的世界。
     * @param chunk 載入的區塊。
     */
    fun fireChunkLoad(level: ServerLevel, chunk: LevelChunk) = chunkLoad.forEach { it(level, chunk) }

    /**
     * 通知區塊卸載。
     *
     * @param level 區塊所在的世界。
     * @param chunk 卸載的區塊。
     */
    fun fireChunkUnload(level: ServerLevel, chunk: LevelChunk) = chunkUnload.forEach { it(level, chunk) }

    /**
     * 通知實體加入世界。
     *
     * @param entity 加入的實體。
     * @param level 實體所在的世界。
     */
    fun fireEntityLoad(entity: Entity, level: ServerLevel) = entityLoad.forEach { it(entity, level) }

    /**
     * 通知實體離開世界。
     *
     * @param entity 離開的實體。
     * @param level 實體所在的世界。
     */
    fun fireEntityUnload(entity: Entity, level: ServerLevel) = entityUnload.forEach { it(entity, level) }

    /**
     * 通知方塊實體加入世界。
     *
     * @param blockEntity 加入的方塊實體。
     * @param level 方塊實體所在的世界。
     */
    fun fireBlockEntityLoad(blockEntity: BlockEntity, level: ServerLevel) = blockEntityLoad.forEach { it(blockEntity, level) }

    /**
     * 通知開始追蹤實體。
     *
     * @param entity 被追蹤的實體。
     * @param player 追蹤的玩家。
     */
    fun fireStartTracking(entity: Entity, player: ServerPlayer) = startTracking.forEach { it(entity, player) }

    /**
     * 通知停止追蹤實體。
     *
     * @param entity 不再被追蹤的實體。
     * @param player 原本追蹤的玩家。
     */
    fun fireStopTracking(entity: Entity, player: ServerPlayer) = stopTracking.forEach { it(entity, player) }

    /**
     * 詢問是否允許破壞方塊。
     *
     * @param level 方塊所在的世界。
     * @param player 破壞方塊的玩家。
     * @param pos 方塊位置。
     * @param state 方塊狀態。
     * @return 全部允許時為 `true`；任一監聽器回傳 `false` 時立即回傳 `false`。
     */
    fun fireBeforePlayerBreakBlock(level: ServerLevel, player: ServerPlayer, pos: BlockPos, state: BlockState): Boolean = beforeBreak.all { it(level, player, pos, state) }

    /**
     * 通知方塊已被破壞。
     *
     * @param level 方塊所在的世界。
     * @param player 破壞方塊的玩家。
     * @param pos 方塊位置。
     * @param state 破壞前的方塊狀態。
     * @param blockEntity 破壞前的方塊實體。沒有時為 null。
     */
    fun fireAfterPlayerBreakBlock(level: ServerLevel, player: ServerPlayer, pos: BlockPos, state: BlockState, blockEntity: BlockEntity?) = afterBreak.forEach { it(level, player, pos, state, blockEntity) }

    /**
     * 詢問實體互動的結果。
     *
     * @param player 互動的玩家。
     * @param level 實體所在的世界。
     * @param hand 使用的手。
     * @param entity 被互動的實體。
     * @return 第一個不是 [InteractionResult.PASS] 的結果；都沒有處理時為 `PASS`。
     */
    fun firePlayerUseEntity(player: ServerPlayer, level: ServerLevel, hand: InteractionHand, entity: Entity): InteractionResult {
        for (listener in useEntity) {
            val result = listener(player, level, hand, entity)
            if (result != InteractionResult.PASS) return result
        }
        return InteractionResult.PASS
    }
}

/** 由 [WorldEventRouter] 轉送的三種生命週期事件。 */
internal enum class WorldLifecycleEvent {
    /** 啟動完成。 */
    STARTED,

    /** 開始關閉。 */
    STOPPING,

    /** 完全關閉。 */
    STOPPED,
}
