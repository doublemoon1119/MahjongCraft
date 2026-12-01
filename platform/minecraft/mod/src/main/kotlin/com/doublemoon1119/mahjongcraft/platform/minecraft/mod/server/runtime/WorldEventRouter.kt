package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import net.minecraft.server.MinecraftServer
import net.minecraft.world.InteractionResult

/**
 * 把載入器的伺服器事件轉送到發布中的執行環境的 [WorldServerEvents]。
 *
 * - [install] 在 mod 初始化時呼叫一次，對每種事件向載入器註冊一個監聽器。
 * - 一般事件以事件提供的伺服器呼叫 [WorldRuntimeHolder.find]。沒有執行環境時：一般事件忽略，破壞方塊之前回傳允許，
 *   互動實體回傳 [InteractionResult.PASS]。
 * - started、stopping、stopped 以 [WorldRuntimeHolder.findOwnedBy] 找出這個伺服器自己的執行環境，舊伺服器晚到的事件忽略。
 * - 生命週期事件依執行環境的轉送階段處理，每種事件最多轉送一次；監聽器內同步觸發的事件也依同一套規則處理：
 *   - started：還沒轉送任何事件時轉送，其他時候忽略。
 *   - stopping：還沒轉送或 started 已轉送時轉送；started 轉送途中收到時，等 started 轉送完再轉送。
 *   - stopped：還沒轉送 stopping 時先轉送 stopping；stopping 轉送途中收到時等它轉送完；之後轉送 stopped。
 *     有的載入器在開服途中失敗時只觸發 stopped，存檔的收尾仍要執行。
 * - 清理時機：stopped 轉送完後清理。沒有轉送過 started 的執行環境（開服途中失敗）在 stopping 轉送完後就清理：開服失敗時
 *   原版的關服流程可能在途中出錯，載入器排在關服最後的 stopped 不一定觸發。
 * - 每次轉送都執行該事件的全部監聽器；監聽器與清理的例外依發生順序收集，最外層的事件處理完才拋出第一個，其餘為它的 suppressed。
 * - 伺服器即將啟動與指令登記不經這裡轉送。
 *
 * @property holder 保存目前執行環境的 [WorldRuntimeHolder]。
 */
@MahjongCraftInternalApi
class WorldEventRouter(private val holder: WorldRuntimeHolder) {
    /**
     * 向載入器註冊轉送用的監聽器。
     *
     * @param events 載入器的伺服器事件。
     */
    fun install(events: ServerEvents) {
        events.onServerStarted { server -> dispatchLifecycle(server = server, event = WorldLifecycleEvent.STARTED) }
        events.onServerStopping { server -> dispatchLifecycle(server = server, event = WorldLifecycleEvent.STOPPING) }
        events.onServerStopped { server -> dispatchLifecycle(server = server, event = WorldLifecycleEvent.STOPPED) }
        events.onServerTickStart { server -> holder.find(server)?.events?.fireTickStart(server) }
        events.onServerTickEnd { server -> holder.find(server)?.events?.fireTickEnd(server) }
        events.onPlayerJoin { player -> holder.find(player.server)?.events?.firePlayerJoin(player) }
        events.onPlayerDisconnect { player -> holder.find(player.server)?.events?.firePlayerDisconnect(player) }
        events.onChunkLoad { level, chunk -> holder.find(level.server)?.events?.fireChunkLoad(level, chunk) }
        events.onChunkUnload { level, chunk -> holder.find(level.server)?.events?.fireChunkUnload(level, chunk) }
        events.onEntityLoad { entity, level -> holder.find(level.server)?.events?.fireEntityLoad(entity, level) }
        events.onEntityUnload { entity, level -> holder.find(level.server)?.events?.fireEntityUnload(entity, level) }
        events.onBlockEntityLoad { blockEntity, level -> holder.find(level.server)?.events?.fireBlockEntityLoad(blockEntity, level) }
        events.onStartTracking { entity, player -> holder.find(player.server)?.events?.fireStartTracking(entity, player) }
        events.onStopTracking { entity, player -> holder.find(player.server)?.events?.fireStopTracking(entity, player) }
        events.onBeforePlayerBreakBlock { level, player, pos, state ->
            holder.find(level.server)?.events?.fireBeforePlayerBreakBlock(level, player, pos, state) ?: true
        }
        events.onAfterPlayerBreakBlock { level, player, pos, state, blockEntity ->
            holder.find(level.server)?.events?.fireAfterPlayerBreakBlock(level, player, pos, state, blockEntity)
        }
        events.onPlayerUseEntity { player, level, hand, entity ->
            holder.find(level.server)?.events?.firePlayerUseEntity(player, level, hand, entity) ?: InteractionResult.PASS
        }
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
        try {
            runtime.events.fireLifecycle(kind = WorldLifecycleEvent.STARTED, server = server, failures = failures)
        } finally {
            state.phase = WorldLifecyclePhase.STARTED_SENT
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
