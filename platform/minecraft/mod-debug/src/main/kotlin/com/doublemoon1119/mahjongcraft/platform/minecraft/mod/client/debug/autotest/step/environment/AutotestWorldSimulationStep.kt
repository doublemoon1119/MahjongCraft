package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.flow.client.game.ClientDecisionTimerState
import com.doublemoon1119.mahjongcraft.flow.client.game.ClientDecisionTimerStateStore
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.DecisionTimeStatus
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.ActivePlayerDecisionStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.offeredActions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.submit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitForAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilDecisionSynced
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.worldTime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.autotestPollPause
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.executeDeferred
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.performCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.serverFrozen
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import org.koin.core.context.GlobalContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 以原版的 `/tick` 指令凍結、單步與改變刻速，確認對局的遊戲時間、推進與客戶端倒數都跟著世界模擬。
 *
 * - 需要前面步驟開好的牌局。先等到輪到本機玩家出牌；在那之前輪到本機玩家回應別人的牌時選擇略過。
 * - 凍結：伺服器停止准許遊戲推進，遊戲時間、計時、對局與主世界時間在之後的伺服器 tick 都不變；客戶端收到停住的倒數。
 * - 單步一次：遊戲時間與主世界時間各前進一個 tick，計時少 50 毫秒；客戶端收到扣掉這一步、仍停住的倒數。
 * - 凍結中把刻速改成每秒 10 刻再解除凍結：客戶端倒數以一半的速率前進，遊戲時間恢復前進；改回每秒 20 刻後速率回到 1。
 * - 結束時不論成敗都解除凍結並改回每秒 20 刻。
 * - 沒有原版 `/tick` 指令的版本只記錄不適用。
 */
internal object AutotestWorldSimulationStep : AutotestStep {
    override val id: String = "world-simulation"

    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.NONE

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        if (context.onServer { server -> server.commands.dispatcher.root.getChild(TICK_COMMAND) } == null) {
            context.check("This version has no vanilla tick command to freeze, step or change the tick rate", passed = true)
            return
        }
        if (!context.check("A game is ready at the table", context.ensureGameRunning())) return
        val tableId = checkNotNull(AutotestTable.tableId)
        val playerId = checkNotNull(context.client.player).uuid.toKotlinUuid()
        if (!context.awaitOwnTurn(tableId, playerId)) return
        val server = checkNotNull(context.client.singleplayerServer) { "No integrated server" }
        try {
            checkFreezeAndStep(context, tableId, playerId)
        } finally {
            withContext(NonCancellable) { restoreTicks(server) }
        }
    }

    /**
     * 在凍結過的伺服器上解除凍結並改回每秒 20 刻，等它執行完；伺服器已停止時不做任何事。步驟被取消時也照樣執行完。
     *
     * @param server 執行過凍結的伺服器。
     */
    private suspend fun restoreTicks(server: MinecraftServer) {
        if (!server.isRunning) return
        val restored = server.executeDeferred {
            tick(server, "tick unfreeze")
            tick(server, "tick rate $NORMAL_TICK_RATE")
        }
        while (!restored.isCompleted && server.isRunning) autotestPollPause()
    }

    /**
     * 凍結、單步、改變刻速並解除凍結，逐步檢查。
     *
     * @param context 步驟環境。
     * @param tableId 牌桌。
     * @param playerId 本機玩家。
     */
    private suspend fun checkFreezeAndStep(context: AutotestContext, tableId: Uuid, playerId: Uuid) {
        if (!context.check("The world freezes", context.onServer { server -> tick(server, "tick freeze") > 0 && serverFrozen(server) == true })) return
        if (!context.check("The client countdown is held", context.waitUntil { timers().state?.pace == 0.0 })) return
        val frozen = context.onServer { server -> Snapshot.of(server, tableId, playerId) }
        if (!context.check("The server still times the local player's own turn", frozen.status?.phase == PlayerDecisionPhase.OWN_TURN, "$frozen")) return
        context.check("Gameplay is not admitted while frozen", !frozen.admitted)
        context.check("The client holds the server's remaining time", timers().state.holds(frozen.status?.time), "${timers().state} / ${frozen.status}")
        context.waitServerTicks(HELD_TICKS)
        val held = context.onServer { server -> Snapshot.of(server, tableId, playerId) }
        context.check("Game time, the timer, the game and the world time stay while frozen", held.sameAs(frozen), "$frozen -> $held")

        if (!context.check("The world steps once", context.onServer { server -> tick(server, "tick step 1") > 0 })) return
        if (!context.check("The step advances game time", context.waitUntil { context.onServer { server -> Snapshot.of(server, tableId, playerId).gameTime > frozen.gameTime } })) return
        context.waitServerTicks(HELD_TICKS)
        val stepped = context.onServer { server -> Snapshot.of(server, tableId, playerId) }
        context.check("One step is one tick of game time and world time", stepped.gameTime == frozen.gameTime + TICK && stepped.worldTime == frozen.worldTime + 1, "$frozen -> $stepped")
        val steppedTime = stepped.status?.time
        // 基本時間用完時這一刻從保留時間扣，所以看兩者的合計。
        val frozenTotal = frozen.status?.time?.let { it.baseRemaining + it.reserveRemaining }
        val steppedTotal = steppedTime?.let { it.baseRemaining + it.reserveRemaining }
        context.check("The step uses one tick of the decision time", frozenTotal != null && steppedTotal == frozenTotal - TICK, "$frozen -> $stepped")
        val synced = context.waitUntil { timers().state.let { it?.pace == 0.0 && it.holds(steppedTime) } }
        context.check("The client receives the stepped countdown, still held", synced, "${timers().state}")

        context.onServer { server -> tick(server, "tick rate $HALF_TICK_RATE") }
        context.waitServerTicks(HELD_TICKS)
        val heldPace = context.onServer { server -> AutotestWorldServices.services(server).simulationTicks.countdownPace() }
        context.check("A rate change while frozen keeps the server countdown held", heldPace == 0.0, "pace=$heldPace")
        context.check("A rate change while frozen keeps the client countdown held", timers().state?.pace == 0.0, "${timers().state}")
        val resumed = context.onServer { server ->
            tick(server, "tick unfreeze")
            serverFrozen(server) == false
        }
        if (!context.check("The world resumes", resumed)) return
        context.check("The client countdown runs at half speed", context.waitUntil { timers().state?.pace == HALF_PACE }, "${timers().state}")
        context.check("Game time advances again", context.waitUntil { context.onServer { server -> Snapshot.of(server, tableId, playerId).gameTime > stepped.gameTime } })
        context.onServer { server -> tick(server, "tick rate $NORMAL_TICK_RATE") }
        context.check("The client countdown runs at full speed again", context.waitUntil { timers().state?.pace == 1.0 }, "${timers().state}")
    }

    /**
     * 等到伺服器計時等本機玩家出牌，期間輪到本機玩家回應別人的牌時選擇略過。
     *
     * @param tableId 牌桌。
     * @param playerId 本機玩家。
     * @return 等到時為 true；失敗時已記錄。
     */
    private suspend fun AutotestContext.awaitOwnTurn(tableId: Uuid, playerId: Uuid): Boolean {
        repeat(MAX_PASSES) {
            if (!waitUntil { status(tableId, playerId) != null && waitUntilDecisionSynced() }) return check("The server waits for the local player", passed = false)
            if (status(tableId, playerId)?.phase == PlayerDecisionPhase.OWN_TURN) {
                return check("The client shows the own-turn countdown", waitUntil { timers().state?.phase == PlayerDecisionPhase.OWN_TURN })
            }
            val pass = waitForAction(BuiltInGameActionIds.PASS) ?: return check("The local player can pass the reaction", passed = false, offeredActions())
            if (!check("The local player passes the reaction", submit(pass))) return false
        }
        return check("The local player's own turn comes within $MAX_PASSES reactions", passed = false)
    }

    /**
     * 伺服器目前為本機玩家計時的決策。
     *
     * @param tableId 牌桌。
     * @param playerId 本機玩家。
     * @return 決策狀態；沒有在等本機玩家時為 null。
     */
    private suspend fun AutotestContext.status(tableId: Uuid, playerId: Uuid): ActivePlayerDecisionStatus? = onServer { server ->
        AutotestWorldServices.services(server).decisionTimerManager.getStatuses(tableId)[playerId]
    }

    /**
     * 等伺服器再經過 [ticks] 個 tick，不論世界是否凍結。
     *
     * @param ticks tick 數。
     */
    private suspend fun AutotestContext.waitServerTicks(ticks: Int) {
        val end = onServer { server -> server.tickCount } + ticks
        waitUntil { onServer { server -> server.tickCount } >= end }
    }

    /**
     * 以伺服器的身分執行一個 `/tick` 指令。需要在伺服器主執行緒上呼叫。
     *
     * @param server 伺服器。
     * @param command 指令，不含開頭斜線。
     * @return 指令的回傳值。原版的 `/tick unfreeze` 成功時也回傳 0，要從世界的狀態判斷結果。
     */
    private fun tick(server: MinecraftServer, command: String): Int = performCommand(server, server.createCommandSourceStack(), command)

    /** 客戶端的決策倒數。 */
    private fun timers(): ClientDecisionTimerStateStore = GlobalContext.get().get()

    /**
     * 客戶端記下的剩餘時間是否與 [time] 相同，基本時間與保留時間都要相同。
     *
     * @param time 伺服器的剩餘時間。沒有時為 null。
     * @return 都相同時為 true；任一方沒有時為 false。
     */
    private fun ClientDecisionTimerState?.holds(time: DecisionTimeStatus?): Boolean = this != null && time != null && baseRemainingAtSync == time.baseRemaining && reserveRemainingAtSync == time.reserveRemaining

    /**
     * 某一刻伺服器上與世界模擬有關的狀態。
     *
     * @property gameTime 對局的遊戲時間。
     * @property worldTime 主世界的時間。
     * @property status 本機玩家的計時。
     * @property game 牌桌的權威對局，以物件身分比較。
     * @property admitted 是否准許遊戲推進。
     */
    private class Snapshot(val gameTime: Duration, val worldTime: Long, val status: ActivePlayerDecisionStatus?, val game: Any?, val admitted: Boolean) {
        /**
         * 與 [other] 的遊戲時間、主世界時間、計時與對局都相同。
         *
         * @param other 另一刻的狀態。
         * @return 都相同時為 true。
         */
        fun sameAs(other: Snapshot): Boolean = gameTime == other.gameTime && worldTime == other.worldTime && status == other.status && game === other.game

        override fun toString(): String = "gameTime=$gameTime worldTime=$worldTime status=$status admitted=$admitted"

        companion object {
            /**
             * 讀取伺服器目前的狀態。需要在伺服器主執行緒上呼叫。
             *
             * @param server 伺服器。
             * @param tableId 牌桌。
             * @param playerId 本機玩家。
             * @return 狀態。
             */
            fun of(server: MinecraftServer, tableId: Uuid, playerId: Uuid): Snapshot {
                val services = AutotestWorldServices.services(server)
                return Snapshot(
                    gameTime = services.tickClock.now(),
                    worldTime = server.overworld().gameTime,
                    status = services.decisionTimerManager.getStatuses(tableId)[playerId],
                    game = services.authoritativeStore.state.value.games[tableId],
                    admitted = services.simulationTicks.isOpen(),
                )
            }
        }
    }

    /** 原版凍結、單步與改變刻速的指令名稱。 */
    private const val TICK_COMMAND = "tick"

    /** 凍結後觀察不變的伺服器 tick 數。 */
    private const val HELD_TICKS = 10

    /** 等到自己出牌之前最多略過的回應次數。 */
    private const val MAX_PASSES = 8

    /** 原版的預設刻速。 */
    private const val NORMAL_TICK_RATE = 20

    /** 改成一半的刻速。 */
    private const val HALF_TICK_RATE = 10

    /** 一半刻速時的倒數速率。 */
    private const val HALF_PACE = 0.5

    /** 一個世界模擬的 tick 的遊戲時間。 */
    private val TICK = 50.milliseconds
}
