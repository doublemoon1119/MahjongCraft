@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewRequester
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepository
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.LeaveRoomUseCase
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.DisconnectedPlayerPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.SessionBackgroundScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.PlayerReplyTarget
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 依伺服器政策處理玩家連線生命週期的兩端（[onConnected]／[onDisconnected]）：斷線時的離開政策、
 * 重連時取消逾時離開。
 *
 * @property scope 執行斷線處理工作的伺服器 coroutine scope。
 * @property timeoutScope 等待斷線逾時的背景作用域。關服時直接取消，不等待倒數結束。
 * @property dispatchers 斷線倒數在 [CoroutineDispatchers.main] 上計時：伺服器的主執行緒派送器以伺服器刻計算延遲，
 *   倒數因此與決策計時一樣隨伺服器刻前進，伺服器刻停止時（例如單人遊戲暫停）倒數也停止。
 * @property configState 提供斷線玩家處理政策的設定狀態。
 * @property membershipRepository 查詢玩家所屬麻將桌。
 * @property roomRepository 讀取等待室狀態。
 * @property gameRepository 讀取進行中的對局狀態。
 * @property leaveRoom 執行等待室離開操作。
 * @property playerIdentityStore 保存玩家最後已知普通名稱。
 * @property observerViews 快照請求時要求對請求所在的連線重新開始同步。
 * @property connections 玩家目前的連線。
 */
class PlayerConnectionLifecycleService(
    private val scope: AppCoroutineScope,
    private val timeoutScope: SessionBackgroundScope,
    private val dispatchers: CoroutineDispatchers,
    private val configState: MinecraftServerConfigState,
    private val membershipRepository: PlayerMembershipRepository,
    private val roomRepository: RoomRepository,
    private val gameRepository: GameRepository,
    private val leaveRoom: LeaveRoomUseCase,
    private val playerIdentityStore: ServerPlayerIdentityStore,
    private val observerViews: ObserverViewRequester,
    private val connections: ObserverConnectionRegistry,
) {
    /** 記錄斷線政策、延遲工作與略過離開的原因。 */
    private val logger = mahjongCraftLogger(PlayerConnectionLifecycleService::class)

    /** 依玩家 UUID 保存延遲離開的工作：倒數還沒到期時是倒數，到期之後是應用作用域中的離開工作，結束時移除。 */
    private val pendingLeaveJobs = mutableMapOf<Uuid, Job>()

    /** 保護 [pendingLeaveJobs] 的跨 coroutine 存取。 */
    private val pendingLeaveJobsLock = Any()

    /**
     * 玩家重連時取消延遲離開的工作（倒數或已開始的離開）。快照重建改由客戶端主動請求，見 [onSnapshotRequested]。
     *
     * @param playerId 重連玩家 UUID。
     */
    fun onConnected(playerId: Uuid) {
        playerIdentityStore.rememberOnline(playerId)
        cancelPendingLeaveJob(playerId)
    }

    /**
     * 取消玩家延遲離開的工作。重連與斷線都需要這個動作，見 [onConnected]／[onDisconnected]。
     * 離開工作在取得場地時檢查取消；已經取得場地的寫入照常完成。
     *
     * @param playerId 要取消延遲離開工作的玩家 UUID。
     */
    private fun cancelPendingLeaveJob(playerId: Uuid) {
        val pendingJob = synchronized(pendingLeaveJobsLock) { pendingLeaveJobs.remove(playerId) }
        if (pendingJob != null) {
            pendingJob.cancel()
            logger.debug("Cancelled pending disconnected-player timeout for player {}", playerId)
        }
    }

    /**
     * 客戶端請求重建快照時呼叫（`mahjongcraft:request_snapshot` C2S 頻道），例如剛加入、還沒收到任何快照時。
     *
     * - 畫面資料由觀察者同步依權威狀態送達，請求來自已被取代的連線時不做事。
     * - 這條連線第一次請求時開始新的同步輪次：客戶端先清掉所有桌子，再收到它目前看得到的完整內容。
     * - 同一條連線再次請求時不清掉桌子，只把已送過的桌子整份重送一次。
     *
     * @param reply 原請求的回覆對象。
     */
    fun onSnapshotRequested(reply: PlayerReplyTarget) {
        connections.of(reply)?.let(observerViews::requestInitialization)
    }

    /**
     * 玩家斷線時依政策保留座位、立即離開或安排逾時離開。
     *
     * @param playerId 斷線玩家 UUID。
     */
    fun onDisconnected(playerId: Uuid) {
        cancelPendingLeaveJob(playerId)
        val config = configState.current
        logger.debug("Applying disconnected-player policy {} to player {}", config.disconnectedPlayerPolicy, playerId)
        when (config.disconnectedPlayerPolicy) {
            DisconnectedPlayerPolicy.KEEP_SEAT -> Unit
            DisconnectedPlayerPolicy.LEAVE_IMMEDIATELY -> scope.launch { leaveWaitingRoom(playerId) }
            DisconnectedPlayerPolicy.LEAVE_AFTER_TIMEOUT -> scheduleTimeout(
                playerId = playerId,
                timeout = config.disconnectedPlayerTimeout,
            )
        }
    }

    /**
     * 依設定時間安排離開工作。倒數以伺服器刻計時，見 [dispatchers]。
     *
     * - 倒數在可以捨棄的 [timeoutScope]；到期時把離開交給應用作用域 [scope] 執行，關服時由它等待，關閉准入之後不再執行。
     * - 工作索引從倒數交給離開工作，直到離開工作結束才移除：重連或再次斷線取消的是當下持有索引的那一個工作。
     *   離開工作在取得場地時檢查取消；已經取得場地的寫入照常完成。
     *
     * @param playerId 逾時後要離開等待室的玩家 UUID。
     * @param timeout 延遲離開的時間。
     */
    private fun scheduleTimeout(playerId: Uuid, timeout: Duration) {
        logger.debug("Scheduled disconnected-player timeout of {} for player {}", timeout, playerId)
        val countdown = timeoutScope.launch(dispatchers.main, start = CoroutineStart.LAZY) {
            delay(timeout)
            logger.debug("Disconnected-player timeout expired for player {}", playerId)
            handOffLeave(playerId, countdown = checkNotNull(coroutineContext[Job]))
        }
        track(playerId, countdown)
        countdown.start()
    }

    /**
     * 倒數仍持有索引時，改由應用作用域的離開工作持有並開始它。倒數已被取消或取代時不做事。
     *
     * @param playerId 要離開等待室的玩家 UUID。
     * @param countdown 到期的倒數工作。
     */
    private fun handOffLeave(playerId: Uuid, countdown: Job) {
        val leave = synchronized(pendingLeaveJobsLock) {
            if (pendingLeaveJobs[playerId] !== countdown) return
            scope.launch(dispatchers.main, start = CoroutineStart.LAZY) { leaveWaitingRoom(playerId) }.also { track(playerId, it) }
        }
        leave.start()
    }

    /**
     * 以 [job] 作為玩家的工作索引，工作結束時只移除它自己。
     *
     * @param playerId 玩家 UUID。
     * @param job 尚未開始的工作。
     */
    private fun track(playerId: Uuid, job: Job) {
        synchronized(pendingLeaveJobsLock) { pendingLeaveJobs[playerId] = job }
        job.invokeOnCompletion {
            synchronized(pendingLeaveJobsLock) {
                if (pendingLeaveJobs[playerId] === job) pendingLeaveJobs.remove(playerId)
            }
        }
    }

    /**
     * 僅讓仍處於等待室的玩家離開。進行中的對局一律保留座位。
     *
     * @param playerId 要處理離開的玩家 UUID。
     */
    private suspend fun leaveWaitingRoom(playerId: Uuid) {
        val tableId = membershipRepository.getVenueId(playerId)
        if (tableId == null) {
            logger.debug("Skipped disconnected-player leave for player {} because no membership exists", playerId)
            return
        }
        if (gameRepository.getTableState(tableId) != null) {
            logger.debug("Retained disconnected player {} because game {} has already started", playerId, tableId)
            return
        }
        val room = roomRepository.getRoom(tableId)
        if (room == null || playerId !in room.playerIds) {
            logger.debug("Skipped disconnected-player leave for player {} because room {} is unavailable", playerId, tableId)
            return
        }
        when (val result = leaveRoom(tableId, playerId)) {
            is Outcome.Success -> logger.debug(
                "Removed disconnected player {} from waiting room {}",
                playerId,
                tableId,
            )
            is Outcome.Error -> logger.debug(
                "Failed to remove disconnected player {} from waiting room {}: {}",
                playerId,
                tableId,
                result.error,
            )
        }
    }
}
