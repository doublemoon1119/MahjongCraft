package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table.v0.MahjongTableStructureBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.gameServer
import net.minecraft.core.BlockPos
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionResult
import net.minecraft.world.level.block.state.BlockState

/**
 * 把載入器的伺服器事件轉送到發布中的執行環境的 [WorldServerEvents]。
 *
 * - [install] 在 mod 初始化時呼叫一次，對每種事件向載入器註冊一個監聽器。
 * - 一般事件以事件提供的伺服器呼叫 [WorldRuntimeHolder.findOwnedBy] 找到這個伺服器的執行環境，再依它的 [WorldAdmission]
 *   對每個監聽器在呼叫前各自判斷是否收到（見 [WorldServerEvents]）。沒有執行環境時：一般事件忽略，破壞方塊之前回傳允許，
 *   互動實體回傳 [InteractionResult.PASS]。
 * - 破壞方塊之前：執行環境不在 [WorldAdmission.READY] 時，麻將桌（[MahjongTableStructureBlock] 的任何部位）一律拒絕；就緒時
 *   監聽器全部允許後、回傳允許之前再確認一次仍就緒。其他方塊維持監聽器的結果。
 * - 准入階段：收到 stopping 或 stopped（含 started 轉送途中記為待處理、監聽器內同步重入的通知）時立即推進到停止；started 的
 *   全部監聽器轉送完、沒有新的失敗而且沒有收到停止通知時推進到就緒。
 * - started、stopping、stopped 以 [WorldRuntimeHolder.findOwnedBy] 找出這個伺服器自己的執行環境，舊伺服器晚到的事件忽略。
 * - 生命週期事件依執行環境的轉送階段處理，每種事件最多轉送一次；監聽器內同步觸發的事件也依同一套規則處理：
 *   - started：還沒轉送任何事件時轉送，其他時候忽略。
 *   - stopping：還沒轉送或 started 已轉送時轉送；started 轉送途中收到時，等 started 轉送完再轉送。
 *   - stopped：還沒轉送 stopping 時先轉送 stopping；started 或 stopping 轉送途中收到時，等該輪轉送完；之後轉送 stopped。
 * - 清理時機：stopped 轉送完後清理。從未轉送 started，而且 stopping 轉送完時沒有待處理的 stopped，則在 stopping 轉送完後就清理。
 * - 每次轉送都執行該事件的全部監聽器；監聽器與清理的例外依發生順序收集，最外層的事件處理完才拋出第一個，其餘為它的 suppressed。
 * - 伺服器即將啟動與指令登記不經這裡轉送。
 *
 * @property holder 保存目前執行環境的 [WorldRuntimeHolder]。
 */
@MahjongCraftPlatformApi
class WorldEventRouter(private val holder: WorldRuntimeHolder) {
    /** 記錄破壞判斷觀察者的失敗。 */
    private val logger = mahjongCraftLogger(WorldEventRouter::class)

    /**
     * 向載入器註冊轉送用的監聽器。
     *
     * @param events 載入器的伺服器事件。
     */
    fun install(events: ServerEvents) {
        events.onServerStarted { server -> dispatchLifecycle(server = server, event = WorldLifecycleEvent.STARTED) }
        events.onServerStopping { server -> dispatchLifecycle(server = server, event = WorldLifecycleEvent.STOPPING) }
        events.onServerStopped { server -> dispatchLifecycle(server = server, event = WorldLifecycleEvent.STOPPED) }
        events.onServerTickStart { server -> holder.findOwnedBy(server)?.let { it.events.fireTickStart(server, it::admits) } }
        events.onServerTickEnd { server -> holder.findOwnedBy(server)?.let { it.events.fireTickEnd(server, it::admits) } }
        events.onPlayerJoin { player -> holder.findOwnedBy(player.gameServer)?.let { it.events.firePlayerJoin(player, it::admits) } }
        events.onPlayerDisconnect { player -> holder.findOwnedBy(player.gameServer)?.let { it.events.firePlayerDisconnect(player, it::admits) } }
        events.onChunkLoad { level, chunk -> holder.findOwnedBy(level.server)?.let { it.events.fireChunkLoad(level, chunk, it::admits) } }
        events.onChunkUnload { level, chunk -> holder.findOwnedBy(level.server)?.let { it.events.fireChunkUnload(level, chunk, it::admits) } }
        events.onEntityLoad { entity, level -> holder.findOwnedBy(level.server)?.let { it.events.fireEntityLoad(entity, level, it::admits) } }
        events.onEntityUnload { entity, level -> holder.findOwnedBy(level.server)?.let { it.events.fireEntityUnload(entity, level, it::admits) } }
        events.onBlockEntityLoad { blockEntity, level ->
            holder.findOwnedBy(level.server)?.let { it.events.fireBlockEntityLoad(blockEntity, level, it::admits) }
        }
        events.onStartTracking { entity, player -> holder.findOwnedBy(player.gameServer)?.let { it.events.fireStartTracking(entity, player, it::admits) } }
        events.onStopTracking { entity, player -> holder.findOwnedBy(player.gameServer)?.let { it.events.fireStopTracking(entity, player, it::admits) } }
        events.onBeforePlayerBreakBlock(::beforePlayerBreakBlock)
        events.onAfterPlayerBreakBlock { level, player, pos, state, blockEntity ->
            holder.findOwnedBy(level.server)?.let { it.events.fireAfterPlayerBreakBlock(level, player, pos, state, blockEntity, it::admits) }
        }
        events.onPlayerUseEntity { player, level, hand, entity ->
            holder.findOwnedBy(level.server)?.let { it.events.firePlayerUseEntity(player, level, hand, entity, it::admits) } ?: InteractionResult.PASS
        }
    }

    /**
     * 每次破壞判斷完成時，以玩家、方塊位置與判斷結果（允許為 `true`）在伺服器主執行緒同步呼叫，供除錯工具觀察本 mod 交給載入器回呼的
     * 結果；沒有觀察者時為 null。
     *
     * - 觀察者只能讀取，不得改變世界或重入這個路由。
     * - 觀察者拋出的 [Exception] 只記錄，不改變判斷結果。
     * - 同時只有一個觀察者；設定的一方負責在結束時恢復原本的值。
     */
    @Volatile var breakDecisionObserver: ((ServerPlayer, BlockPos, Boolean) -> Unit)? = null

    /**
     * 判斷玩家能否破壞方塊，並把結果交給 [breakDecisionObserver]。
     *
     * @param level 方塊所在的世界。
     * @param player 破壞方塊的玩家。
     * @param pos 方塊位置。
     * @param state 方塊狀態。
     * @return 允許時為 `true`。
     */
    internal fun beforePlayerBreakBlock(level: ServerLevel, player: ServerPlayer, pos: BlockPos, state: BlockState): Boolean {
        val allowed = decideBreak(level, player, pos, state)
        try {
            breakDecisionObserver?.invoke(player, pos, allowed)
        } catch (failure: Exception) {
            logger.error("The break decision observer failed", failure)
        }
        return allowed
    }

    /**
     * 判斷玩家能否破壞方塊。
     *
     * - 沒有這個伺服器的存檔時允許。
     * - 麻將桌在存檔不是就緒時拒絕；監聽器內可能同步觸發停止，回傳允許前再確認一次仍就緒。
     * - 其餘交給存檔登記的破壞監聽器。
     *
     * @param level 方塊所在的世界。
     * @param player 破壞方塊的玩家。
     * @param pos 方塊位置。
     * @param state 方塊狀態。
     * @return 允許時為 `true`。
     */
    private fun decideBreak(level: ServerLevel, player: ServerPlayer, pos: BlockPos, state: BlockState): Boolean {
        val runtime = holder.findOwnedBy(level.server) ?: return true
        val table = state.block is MahjongTableStructureBlock
        if (table && runtime.admission != WorldAdmission.READY) return false
        val allowed = runtime.events.fireBeforePlayerBreakBlock(level, player, pos, state, runtime::admits)
        return allowed && !(table && runtime.admission != WorldAdmission.READY)
    }

    /**
     * 處理一個生命週期事件。最外層的處理建立共用的失敗收集，處理完才拋出；監聽器內同步觸發的事件沿用它。
     *
     * @param server 事件的伺服器。
     * @param event 事件種類。
     */
    internal fun dispatchLifecycle(server: MinecraftServer, event: WorldLifecycleEvent) {
        val runtime = holder.findOwnedBy(server) ?: return
        val state = runtime.lifecycle
        val outermost = state.depth == 0
        val failures = state.failures ?: WorldFailures().also { state.failures = it }
        state.depth++
        try {
            handle(runtime = runtime, server = server, event = event, failures = failures)
        } finally {
            state.depth--
            if (outermost) state.failures = null
        }
        if (outermost) failures.throwIfAny()
    }

    /**
     * 依轉送階段處理一個生命週期事件。
     *
     * @param runtime 收到事件的執行環境。
     * @param server 事件的伺服器。
     * @param event 事件種類。
     * @param failures 收集失敗的地方。
     */
    private fun handle(runtime: WorldRuntime, server: MinecraftServer, event: WorldLifecycleEvent, failures: WorldFailures) {
        val state = runtime.lifecycle
        // 停止通知一到就封閉一般入口，不等轉送；started 轉送中的停止通知雖然等轉送完才處理，准入也立即改變。
        if (event != WorldLifecycleEvent.STARTED) runtime.advanceAdmission(WorldAdmission.STOPPING)
        when (event) {
            WorldLifecycleEvent.STARTED -> if (state.phase == WorldLifecyclePhase.NOT_STARTED) sendStarted(runtime, server, failures)

            WorldLifecycleEvent.STOPPING -> when (state.phase) {
                WorldLifecyclePhase.NOT_STARTED, WorldLifecyclePhase.STARTED_SENT ->
                    sendStopping(runtime = runtime, server = server, failures = failures, stoppedReceived = false)
                WorldLifecyclePhase.STARTED_SENDING -> state.pendingStop = true
                else -> Unit
            }

            WorldLifecycleEvent.STOPPED -> when (state.phase) {
                WorldLifecyclePhase.STARTED_SENDING -> {
                    state.pendingStop = true
                    state.pendingStopped = true
                }
                WorldLifecyclePhase.NOT_STARTED, WorldLifecyclePhase.STARTED_SENT ->
                    sendStopping(runtime = runtime, server = server, failures = failures, stoppedReceived = true)
                WorldLifecyclePhase.STOPPING_SENDING -> state.pendingStopped = true
                WorldLifecyclePhase.STOPPING_SENT -> sendStopped(runtime, server, failures)
                WorldLifecyclePhase.STOPPED_SENDING, WorldLifecyclePhase.CLEANED -> Unit
            }
        }
    }

    /**
     * 轉送 started；轉送途中收到停止通知時，轉送完接著轉送 stopping。
     *
     * @param runtime 收到事件的執行環境。
     * @param server 事件的伺服器。
     * @param failures 收集失敗的地方。
     */
    private fun sendStarted(runtime: WorldRuntime, server: MinecraftServer, failures: WorldFailures) {
        val state = runtime.lifecycle
        state.phase = WorldLifecyclePhase.STARTED_SENDING
        state.startedReceived = true
        val failuresBefore = failures.all.size
        try {
            runtime.events.fireLifecycle(kind = WorldLifecycleEvent.STARTED, server = server, failures = failures)
        } finally {
            state.phase = WorldLifecyclePhase.STARTED_SENT
            // 監聽器全部成功才就緒；已收到停止通知時准入已是停止，不會倒退。
            if (failures.all.size == failuresBefore) runtime.advanceAdmission(WorldAdmission.READY)
            if (state.pendingStop) {
                state.pendingStop = false
                sendStopping(runtime = runtime, server = server, failures = failures, stoppedReceived = false)
            }
        }
    }

    /**
     * 轉送 stopping，再依情況轉送 stopped 或清理。
     *
     * @param runtime 收到事件的執行環境。
     * @param server 事件的伺服器。
     * @param failures 收集失敗的地方。
     * @param stoppedReceived 這次處理的事件本來就是 stopped。
     */
    private fun sendStopping(runtime: WorldRuntime, server: MinecraftServer, failures: WorldFailures, stoppedReceived: Boolean) {
        val state = runtime.lifecycle
        state.phase = WorldLifecyclePhase.STOPPING_SENDING
        try {
            runtime.events.fireLifecycle(kind = WorldLifecycleEvent.STOPPING, server = server, failures = failures)
        } finally {
            state.phase = WorldLifecyclePhase.STOPPING_SENT
            when {
                stoppedReceived || state.pendingStopped -> {
                    state.pendingStopped = false
                    sendStopped(runtime, server, failures)
                }
                !state.startedReceived -> runtime.close(holder, failures)
                else -> Unit
            }
        }
    }

    /**
     * 轉送 stopped，之後清理。
     *
     * @param runtime 收到事件的執行環境。
     * @param server 事件的伺服器。
     * @param failures 收集失敗的地方。
     */
    private fun sendStopped(runtime: WorldRuntime, server: MinecraftServer, failures: WorldFailures) {
        runtime.lifecycle.phase = WorldLifecyclePhase.STOPPED_SENDING
        try {
            runtime.events.fireLifecycle(kind = WorldLifecycleEvent.STOPPED, server = server, failures = failures)
        } finally {
            runtime.close(holder, failures)
        }
    }
}
