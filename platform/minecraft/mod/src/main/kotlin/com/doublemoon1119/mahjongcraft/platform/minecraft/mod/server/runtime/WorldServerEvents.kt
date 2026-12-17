package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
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
 * - 每個監聽器帶一個 [WorldEntryKind]，以 [withEntryKind] 取得的事件來源登記；直接登記的是 [WorldEntryKind.BUSINESS]。
 *   轉送一般事件時，對每個監聽器在呼叫前各自判斷是否收到，所以同一批事件中途改變准入階段時，之後的監聽器依新的階段判斷。
 * - 同一種事件依登記順序呼叫，不論種類。一般事件的監聽器拋出例外時停止轉送並往外傳；生命週期事件收集失敗並繼續呼叫其餘監聽器。
 * - [onBeforePlayerBreakBlock]：預設允許，依序詢問，遇到 `false` 立即停止並取消。
 * - [onPlayerUseEntity]：預設 [InteractionResult.PASS]，依序詢問，第一個不是 `PASS` 的結果立即採用。
 * - started、stopping、stopped 不分種類，轉送時全部執行。
 * - [onRegisterCommands] 與 [onServerAboutToStart] 不經存檔登記，呼叫時丟例外。
 */
@MahjongCraftPlatformApi
class WorldServerEvents private constructor(
    private val listeners: Listeners,
    private val kind: WorldEntryKind,
) : ServerEvents {
    /** 建立一個空的事件登記，直接登記的監聽器是 [WorldEntryKind.BUSINESS]。 */
    constructor() : this(listeners = Listeners(), kind = WorldEntryKind.BUSINESS)

    /**
     * 一個帶種類的監聽器。
     *
     * @param L 監聽器型別。
     * @property kind 監聽器的種類。
     * @property listener 監聽器。
     */
    private class Entry<L>(val kind: WorldEntryKind, val listener: L)

    /** 同一個存檔各種事件的監聽器清單；不同種類的登記入口共用同一份。 */
    private class Listeners {
        /** 伺服器啟動完成的監聽器。 */
        val started = CopyOnWriteArrayList<(MinecraftServer) -> Unit>()

        /** 伺服器開始關閉的監聽器。 */
        val stopping = CopyOnWriteArrayList<(MinecraftServer) -> Unit>()

        /** 伺服器完全關閉的監聽器。 */
        val stopped = CopyOnWriteArrayList<(MinecraftServer) -> Unit>()

        /** tick 開始的監聽器。 */
        val tickStart = CopyOnWriteArrayList<Entry<(MinecraftServer) -> Unit>>()

        /** tick 結束的監聽器。 */
        val tickEnd = CopyOnWriteArrayList<Entry<(MinecraftServer) -> Unit>>()

        /** 玩家加入的監聽器。 */
        val playerJoin = CopyOnWriteArrayList<Entry<(ServerPlayer) -> Unit>>()

        /** 玩家離線的監聽器。 */
        val playerDisconnect = CopyOnWriteArrayList<Entry<(ServerPlayer) -> Unit>>()

        /** 區塊載入的監聽器。 */
        val chunkLoad = CopyOnWriteArrayList<Entry<(ServerLevel, LevelChunk) -> Unit>>()

        /** 區塊卸載的監聽器。 */
        val chunkUnload = CopyOnWriteArrayList<Entry<(ServerLevel, LevelChunk) -> Unit>>()

        /** 實體加入世界的監聽器。 */
        val entityLoad = CopyOnWriteArrayList<Entry<(Entity, ServerLevel) -> Unit>>()

        /** 實體離開世界的監聽器。 */
        val entityUnload = CopyOnWriteArrayList<Entry<(Entity, ServerLevel) -> Unit>>()

        /** 方塊實體加入世界的監聽器。 */
        val blockEntityLoad = CopyOnWriteArrayList<Entry<(BlockEntity, ServerLevel) -> Unit>>()

        /** 開始追蹤實體的監聽器。 */
        val startTracking = CopyOnWriteArrayList<Entry<(Entity, ServerPlayer) -> Unit>>()

        /** 停止追蹤實體的監聽器。 */
        val stopTracking = CopyOnWriteArrayList<Entry<(Entity, ServerPlayer) -> Unit>>()

        /** 破壞方塊之前的監聽器。 */
        val beforeBreak = CopyOnWriteArrayList<Entry<(ServerLevel, ServerPlayer, BlockPos, BlockState) -> Boolean>>()

        /** 破壞方塊之後的監聽器。 */
        val afterBreak = CopyOnWriteArrayList<Entry<(ServerLevel, ServerPlayer, BlockPos, BlockState, BlockEntity?) -> Unit>>()

        /** 互動實體的監聽器。 */
        val useEntity = CopyOnWriteArrayList<Entry<(ServerPlayer, ServerLevel, InteractionHand, Entity) -> InteractionResult>>()
    }

    override fun withEntryKind(kind: WorldEntryKind): ServerEvents = if (kind == this.kind) this else WorldServerEvents(listeners = listeners, kind = kind)

    /** 存檔的物件在伺服器即將啟動時才建立，這個事件由程序層直接處理。 */
    override fun onServerAboutToStart(listener: (MinecraftServer) -> Unit): Unit = throw UnsupportedOperationException("About-to-start listeners are registered by the process, not by a world")

    override fun onServerStarted(listener: (MinecraftServer) -> Unit) {
        listeners.started += listener
    }

    override fun onServerStopping(listener: (MinecraftServer) -> Unit) {
        listeners.stopping += listener
    }

    override fun onServerStopped(listener: (MinecraftServer) -> Unit) {
        listeners.stopped += listener
    }

    override fun onServerTickStart(listener: (MinecraftServer) -> Unit) {
        listeners.tickStart += Entry(kind, listener)
    }

    override fun onServerTickEnd(listener: (MinecraftServer) -> Unit) {
        listeners.tickEnd += Entry(kind, listener)
    }

    override fun onPlayerJoin(listener: (ServerPlayer) -> Unit) {
        listeners.playerJoin += Entry(kind, listener)
    }

    override fun onPlayerDisconnect(listener: (ServerPlayer) -> Unit) {
        listeners.playerDisconnect += Entry(kind, listener)
    }

    override fun onChunkLoad(listener: (ServerLevel, LevelChunk) -> Unit) {
        listeners.chunkLoad += Entry(kind, listener)
    }

    override fun onChunkUnload(listener: (ServerLevel, LevelChunk) -> Unit) {
        listeners.chunkUnload += Entry(kind, listener)
    }

    override fun onEntityLoad(listener: (Entity, ServerLevel) -> Unit) {
        listeners.entityLoad += Entry(kind, listener)
    }

    override fun onEntityUnload(listener: (Entity, ServerLevel) -> Unit) {
        listeners.entityUnload += Entry(kind, listener)
    }

    override fun onBlockEntityLoad(listener: (BlockEntity, ServerLevel) -> Unit) {
        listeners.blockEntityLoad += Entry(kind, listener)
    }

    override fun onStartTracking(listener: (Entity, ServerPlayer) -> Unit) {
        listeners.startTracking += Entry(kind, listener)
    }

    override fun onStopTracking(listener: (Entity, ServerPlayer) -> Unit) {
        listeners.stopTracking += Entry(kind, listener)
    }

    override fun onBeforePlayerBreakBlock(listener: (ServerLevel, ServerPlayer, BlockPos, BlockState) -> Boolean) {
        listeners.beforeBreak += Entry(kind, listener)
    }

    override fun onAfterPlayerBreakBlock(listener: (ServerLevel, ServerPlayer, BlockPos, BlockState, BlockEntity?) -> Unit) {
        listeners.afterBreak += Entry(kind, listener)
    }

    /** 指令回呼由程序層登記，每個新的指令分派器都會重建指令樹；存檔不登記指令。 */
    override fun onRegisterCommands(listener: (CommandDispatcher<CommandSourceStack>) -> Unit): Unit = throw UnsupportedOperationException("Command trees are registered by the process, not by a world")

    override fun onPlayerUseEntity(listener: (ServerPlayer, ServerLevel, InteractionHand, Entity) -> InteractionResult) {
        listeners.useEntity += Entry(kind, listener)
    }

    /**
     * 通知啟動完成。全部監聽器依登記順序執行；某個監聽器拋出例外時其餘照常執行，最後拋出第一個例外，其餘為它的 suppressed。
     *
     * @param server 啟動完成的伺服器。
     */
    fun fireStarted(server: MinecraftServer) = fireAll(listeners.started, server)

    /**
     * 通知開始關閉。全部監聽器依登記順序執行；例外的處理與 [fireStarted] 相同。
     *
     * @param server 正在關閉的伺服器。
     */
    fun fireStopping(server: MinecraftServer) = fireAll(listeners.stopping, server)

    /**
     * 通知完全關閉。全部監聽器依登記順序執行；例外的處理與 [fireStarted] 相同。
     *
     * @param server 已關閉的伺服器。
     */
    fun fireStopped(server: MinecraftServer) = fireAll(listeners.stopped, server)

    /**
     * 執行一種生命週期事件的全部監聽器，失敗記在 [failures]，不往外拋。
     *
     * @param kind 事件種類。
     * @param server 事件的伺服器。
     * @param failures 收集失敗的地方。
     */
    internal fun fireLifecycle(kind: WorldLifecycleEvent, server: MinecraftServer, failures: WorldFailures) {
        val lifecycle = when (kind) {
            WorldLifecycleEvent.STARTED -> listeners.started
            WorldLifecycleEvent.STOPPING -> listeners.stopping
            WorldLifecycleEvent.STOPPED -> listeners.stopped
        }
        lifecycle.forEach { listener -> failures.attempt { listener(server) } }
    }

    /**
     * 執行全部監聽器，最後一次拋出收集到的失敗。
     *
     * @param lifecycle 監聽器。
     * @param server 事件的伺服器。
     */
    private fun fireAll(lifecycle: List<(MinecraftServer) -> Unit>, server: MinecraftServer) {
        val failures = WorldFailures()
        lifecycle.forEach { listener -> failures.attempt { listener(server) } }
        failures.throwIfAny()
    }

    /**
     * 依登記順序呼叫清單中這時收到的監聽器；每個監聽器呼叫前各自判斷。
     *
     * @param L 監聽器型別。
     * @param admits 判斷這時是否收到某種監聽器。
     * @param call 呼叫一個監聽器。
     */
    private inline fun <L> List<Entry<L>>.fireAdmitted(admits: (WorldEntryKind) -> Boolean, call: (L) -> Unit) {
        for (entry in this) if (admits(entry.kind)) call(entry.listener)
    }

    /**
     * 通知 tick 開始。
     *
     * @param server 即將跑一個 tick 的伺服器。
     * @param admits 判斷這時是否收到某種監聽器。
     */
    fun fireTickStart(server: MinecraftServer, admits: (WorldEntryKind) -> Boolean) = listeners.tickStart.fireAdmitted(admits) { it(server) }

    /**
     * 通知 tick 結束。
     *
     * @param server 剛跑完一個 tick 的伺服器。
     * @param admits 判斷這時是否收到某種監聽器。
     */
    fun fireTickEnd(server: MinecraftServer, admits: (WorldEntryKind) -> Boolean) = listeners.tickEnd.fireAdmitted(admits) { it(server) }

    /**
     * 通知玩家加入。
     *
     * @param player 加入的玩家。
     * @param admits 判斷這時是否收到某種監聽器。
     */
    fun firePlayerJoin(player: ServerPlayer, admits: (WorldEntryKind) -> Boolean) = listeners.playerJoin.fireAdmitted(admits) { it(player) }

    /**
     * 通知玩家離線。
     *
     * @param player 離線的玩家。
     * @param admits 判斷這時是否收到某種監聽器。
     */
    fun firePlayerDisconnect(player: ServerPlayer, admits: (WorldEntryKind) -> Boolean) = listeners.playerDisconnect.fireAdmitted(admits) { it(player) }

    /**
     * 通知區塊載入。
     *
     * @param level 區塊所在的世界。
     * @param chunk 載入的區塊。
     * @param admits 判斷這時是否收到某種監聽器。
     */
    fun fireChunkLoad(level: ServerLevel, chunk: LevelChunk, admits: (WorldEntryKind) -> Boolean) = listeners.chunkLoad.fireAdmitted(admits) { it(level, chunk) }

    /**
     * 通知區塊卸載。
     *
     * @param level 區塊所在的世界。
     * @param chunk 卸載的區塊。
     * @param admits 判斷這時是否收到某種監聽器。
     */
    fun fireChunkUnload(level: ServerLevel, chunk: LevelChunk, admits: (WorldEntryKind) -> Boolean) = listeners.chunkUnload.fireAdmitted(admits) { it(level, chunk) }

    /**
     * 通知實體加入世界。
     *
     * @param entity 加入的實體。
     * @param level 實體所在的世界。
     * @param admits 判斷這時是否收到某種監聽器。
     */
    fun fireEntityLoad(entity: Entity, level: ServerLevel, admits: (WorldEntryKind) -> Boolean) = listeners.entityLoad.fireAdmitted(admits) { it(entity, level) }

    /**
     * 通知實體離開世界。
     *
     * @param entity 離開的實體。
     * @param level 實體所在的世界。
     * @param admits 判斷這時是否收到某種監聽器。
     */
    fun fireEntityUnload(entity: Entity, level: ServerLevel, admits: (WorldEntryKind) -> Boolean) = listeners.entityUnload.fireAdmitted(admits) { it(entity, level) }

    /**
     * 通知方塊實體加入世界。
     *
     * @param blockEntity 加入的方塊實體。
     * @param level 方塊實體所在的世界。
     * @param admits 判斷這時是否收到某種監聽器。
     */
    fun fireBlockEntityLoad(blockEntity: BlockEntity, level: ServerLevel, admits: (WorldEntryKind) -> Boolean) = listeners.blockEntityLoad.fireAdmitted(admits) { it(blockEntity, level) }

    /**
     * 通知開始追蹤實體。
     *
     * @param entity 被追蹤的實體。
     * @param player 追蹤的玩家。
     * @param admits 判斷這時是否收到某種監聽器。
     */
    fun fireStartTracking(entity: Entity, player: ServerPlayer, admits: (WorldEntryKind) -> Boolean) = listeners.startTracking.fireAdmitted(admits) { it(entity, player) }

    /**
     * 通知停止追蹤實體。
     *
     * @param entity 不再被追蹤的實體。
     * @param player 原本追蹤的玩家。
     * @param admits 判斷這時是否收到某種監聽器。
     */
    fun fireStopTracking(entity: Entity, player: ServerPlayer, admits: (WorldEntryKind) -> Boolean) = listeners.stopTracking.fireAdmitted(admits) { it(entity, player) }

    /**
     * 詢問是否允許破壞方塊。
     *
     * @param level 方塊所在的世界。
     * @param player 破壞方塊的玩家。
     * @param pos 方塊位置。
     * @param state 方塊狀態。
     * @param admits 判斷這時是否收到某種監聽器。
     * @return 收到的監聽器全部允許時為 `true`；任一監聽器回傳 `false` 時立即回傳 `false`。
     */
    fun fireBeforePlayerBreakBlock(level: ServerLevel, player: ServerPlayer, pos: BlockPos, state: BlockState, admits: (WorldEntryKind) -> Boolean): Boolean {
        for (entry in listeners.beforeBreak) {
            if (admits(entry.kind) && !entry.listener(level, player, pos, state)) return false
        }
        return true
    }

    /**
     * 通知方塊已被破壞。
     *
     * @param level 方塊所在的世界。
     * @param player 破壞方塊的玩家。
     * @param pos 方塊位置。
     * @param state 破壞前的方塊狀態。
     * @param blockEntity 破壞前的方塊實體。沒有時為 null。
     * @param admits 判斷這時是否收到某種監聽器。
     */
    fun fireAfterPlayerBreakBlock(
        level: ServerLevel,
        player: ServerPlayer,
        pos: BlockPos,
        state: BlockState,
        blockEntity: BlockEntity?,
        admits: (WorldEntryKind) -> Boolean,
    ) = listeners.afterBreak.fireAdmitted(admits) { it(level, player, pos, state, blockEntity) }

    /**
     * 詢問實體互動的結果。
     *
     * @param player 互動的玩家。
     * @param level 實體所在的世界。
     * @param hand 使用的手。
     * @param entity 被互動的實體。
     * @param admits 判斷這時是否收到某種監聽器。
     * @return 收到的監聽器中第一個不是 [InteractionResult.PASS] 的結果；都沒有處理時為 `PASS`。
     */
    fun firePlayerUseEntity(player: ServerPlayer, level: ServerLevel, hand: InteractionHand, entity: Entity, admits: (WorldEntryKind) -> Boolean): InteractionResult {
        for (entry in listeners.useEntity) {
            if (!admits(entry.kind)) continue
            val result = entry.listener(player, level, hand, entity)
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
