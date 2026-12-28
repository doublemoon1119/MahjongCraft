package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.AutotestFrameCapture
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.CameraExpectation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.CameraPose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.CaptureOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.FrameCaptureRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.FrameCaptureResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.ScreenExpectation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.submit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.clientWorldFrozen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestCheck
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestPendingWaits
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestPlayEvidence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestReplayFingerprint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestServerSampling
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTickLimit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTiming
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitAnchors
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.autotestPollPause
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.awaitWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.completedValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.deferredOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.executeDeferred
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.waitLifetimeEnd
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.time.DebugRealTimeClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugCameraAccess
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.performCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestReplayArchive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.future.asDeferred
import kotlinx.serialization.json.JsonObject
import net.minecraft.client.CameraType
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.AlertScreen
import net.minecraft.client.gui.screens.BackupConfirmScreen
import net.minecraft.client.gui.screens.ConfirmScreen
import net.minecraft.client.gui.screens.DatapackLoadFailureScreen
import net.minecraft.client.gui.screens.DisconnectedScreen
import net.minecraft.client.gui.screens.ErrorScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.MinecraftServer
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level
import net.minecraft.world.phys.Vec3
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.Collections
import java.util.UUID
import java.util.concurrent.atomic.AtomicLongArray
import kotlin.uuid.Uuid

/**
 * 一個步驟執行時使用的環境：記錄檢查、截圖、等待遊戲進展。
 *
 * @property client 目前客戶端。
 * @property outputDirectory 報告所在的資料夾。
 * @property stepId 目前步驟的識別碼，用於截圖檔名與等待紀錄。
 * @property pendingWaits 這一段的等待紀錄。
 */
internal class AutotestContext(
    val client: Minecraft,
    private val outputDirectory: Path,
    private val stepId: String,
    private val pendingWaits: AutotestPendingWaits,
) {
    /** 失敗的檢查寫進遊戲記錄用的 logger。 */
    private val logger = mahjongCraftLogger(AutotestContext::class)

    /** 目前步驟的檢查。遊戲關閉時由另一條執行緒複製，所以是同步的清單。 */
    val checks: MutableList<AutotestCheck> = Collections.synchronizedList(mutableListOf())

    /** 步驟開著、還沒關的逾時擋住，見 [checkDecisionTimeoutsReleased]。只在用戶端主執行緒讀寫。 */
    val decisionTimeoutHolds: MutableSet<AutoCloseable> = mutableSetOf()

    /**
     * 步驟結束時確認沒有留下逾時擋住：留下的一律關掉，並記為一項失敗的檢查。
     */
    fun checkDecisionTimeoutsReleased() {
        if (decisionTimeoutHolds.isEmpty()) return
        val left = decisionTimeoutHolds.size
        decisionTimeoutHolds.toList().forEach(AutoCloseable::close)
        decisionTimeoutHolds.clear()
        check("The step releases its decision timeout holds", passed = false, detail = "$left left open")
    }

    /** 這一步刻意弄壞的整合名稱，見 [checkIntegrations]。只在用戶端主執行緒讀寫。 */
    val brokenOnPurpose: MutableSet<String> = mutableSetOf()

    /**
     * 步驟結束時確認這一步沒有整合因為出錯而停用：遊戲會照常運作，不檢查就看不出來。
     *
     * @param disabled 這一步期間停用的整合名稱。
     */
    fun checkIntegrations(disabled: Set<String>) {
        val failed = disabled - brokenOnPurpose
        if (failed.isNotEmpty()) check("No integration with another mod fails", passed = false, detail = "Disabled: ${failed.joinToString()}")
    }

    /** 目前步驟的截圖檔名。遊戲關閉時由另一條執行緒複製，所以是同步的清單。 */
    val screenshots: MutableList<String> = Collections.synchronizedList(mutableListOf())

    /** 目前步驟量到的耗時分布，依加入順序。遊戲關閉時由另一條執行緒複製，所以是同步的清單。 */
    val timings: MutableList<AutotestTiming> = Collections.synchronizedList(mutableListOf())

    /** 目前步驟寫出並登記的牌譜，依登記順序。遊戲關閉時由另一條執行緒複製，所以是同步的清單。 */
    val replays: MutableList<AutotestReplayFingerprint> = Collections.synchronizedList(mutableListOf())

    /** 這一步截圖各階段累計的毫秒數與截圖次數，依 [SCREENSHOT_PHASES] 的順序；步驟結束時寫成一筆耗時分布。 */
    val screenshotPhases: AtomicLongArray = AtomicLongArray(SCREENSHOT_PHASES.size)

    /** 寫出截圖檔案的工作，在 IO 執行緒上執行，不屬於步驟的工作。 */
    private val screenshotWriter = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 還沒確認結果的截圖寫出，依截圖順序。只在用戶端主執行緒讀寫。 */
    private val screenshotWrites = mutableListOf<Pair<String, Deferred<Unit>>>()

    /**
     * 整理一份牌譜寫進報告資料夾，登記到這一步的牌譜，見 [AutotestReplayArchive.publish]。
     *
     * @param rule 規則識別碼。
     * @param ordinal 這張牌桌的第幾場對局，從 0 起算。
     * @param document 牌譜文件。
     * @param matchId 這場牌譜應屬的對局。
     * @return 登記的指紋。
     * @throws IllegalArgumentException 牌譜不符合格式時。
     * @throws IllegalStateException 超過字元數上限時。
     * @throws java.nio.file.FileAlreadyExistsException 檔名已存在時。
     */
    suspend fun publishReplay(rule: String, ordinal: Int, document: JsonObject, matchId: Uuid): AutotestReplayFingerprint = AutotestReplayArchive.publish(
        folder = outputDirectory,
        rule = rule,
        ordinal = ordinal,
        document = document,
        matchId = matchId,
    ) { recorded -> recorded.also { replays += it } }

    /** `play` 每一項檢查都通過時產生的證據，由報告的用戶端證據寫出；沒有時為 null。 */
    @Volatile
    var playEvidence: AutotestPlayEvidence? = null

    /** 要求停止之後所有步驟的原因；沒有要求時為 null。 */
    var abortReason: String? = null
        private set

    /**
     * 要求停止之後所有步驟：測試環境已無法保證之後的步驟有效（例如刻速改不回來）。第一次要求時在這個步驟記一項失敗的檢查，所以要求
     * 的步驟本身一定失敗；之後選到的步驟都記為失敗，不執行。
     *
     * @param reason 原因。
     */
    fun abortRun(reason: String) {
        if (abortReason != null) return
        abortReason = reason
        check("The run stays usable for later steps", false, reason)
    }

    /**
     * 記錄一項檢查。失敗時同時寫進遊戲記錄，之後的步驟卡住而沒有報告時仍看得出是哪一項。
     *
     * @param name 檢查內容。
     * @param passed 是否通過。
     * @param detail 補充說明。沒有時為 null。
     * @return [passed]。
     */
    fun check(name: String, passed: Boolean, detail: String? = null): Boolean {
        checks += AutotestCheck(name, passed, detail)
        if (!passed) logger.warn("Autotest step {} check failed: {} ({})", stepId, name, detail)
        return passed
    }

    /**
     * 在單人世界的伺服器執行緒上執行一段程式，等它執行完。
     *
     * 程式還沒執行完而那個伺服器已停止，或用戶端換了整合伺服器時，丟出例外：排入的程式可能永遠不會執行。
     *
     * @param action 要執行的程式。
     * @return [action] 的結果。
     * @throws IllegalStateException 沒有整合伺服器，或等待期間伺服器停止或換掉時丟出。
     * @throws java.util.concurrent.RejectedExecutionException 伺服器不接受程式時丟出。
     * @throws Throwable [action] 丟出的例外本身，不另外包裝；[action] 丟出的取消例外包成 [IllegalStateException]，
     *   不會被當成等待的一方被取消。
     */
    suspend fun <T> onServer(action: (MinecraftServer) -> T): T {
        val server = checkNotNull(client.singleplayerServer) { "No integrated server" }
        val result = server.executeDeferred { action(server) }
        while (!result.isCompleted) {
            check(server.isRunning && client.singleplayerServer === server) { "The integrated server stopped before running the action" }
            autotestPollPause()
        }
        return result.completedValue("The action on the server")
    }

    /**
     * 以本機玩家的身分在伺服器上執行指令，等伺服器執行完。
     *
     * - 指令的回饋不送到聊天欄，記在回傳的結果中。
     * - 之後才送出的回饋（例如非同步載入的結果）也會記進同一份結果。
     *
     * @param command 不含開頭斜線的指令。
     * @return 指令的結果與回饋。
     */
    suspend fun runCommand(command: String): AutotestCommandFeedback {
        val playerId = checkNotNull(client.player) { "No player to run the command" }.uuid
        val feedback = AutotestCommandFeedback(command)
        val result = onServer { server ->
            val player = checkNotNull(server.playerList.getPlayer(playerId)) { "The player is not on the server" }
            performCommand(server, player.createCommandSourceStack().withSource(feedback), command)
        }
        feedback.result = result
        return feedback
    }

    /**
     * 以本機玩家的身分在伺服器上取得指令的補全，套用到指令文字上。補全在伺服器主執行緒上開始，等待時不佔用它。
     *
     * @param command 不含開頭斜線、到游標為止的指令文字。
     * @return 套用每個候選後的指令文字。等待沒能結束（見 [awaitDeferred]）時為空，原因已記為一項檢查。
     */
    suspend fun commandSuggestions(command: String): List<String> {
        val playerId = checkNotNull(client.player) { "No player to complete the command" }.uuid
        val suggestions = onServer { server ->
            val player = checkNotNull(server.playerList.getPlayer(playerId)) { "The player is not on the server" }
            val dispatcher = server.commands.dispatcher
            dispatcher.getCompletionSuggestions(dispatcher.parse(command, player.createCommandSourceStack())).asDeferred()
        }
        return when (val result = awaitDeferred("the suggestions for /$command", suggestions)) {
            is AutotestWaitResult.Ready -> result.value.list.map { it.apply(command) }
            is AutotestWaitResult.Failed -> emptyList<String>().also { check("The suggestions for /$command arrive", passed = false, detail = result.reason) }
        }
    }

    /**
     * 以本機玩家的身分在伺服器上執行指令，並把指令成功記為一項檢查。
     *
     * @param command 不含開頭斜線的指令。
     * @return 指令成功時為 true。
     */
    suspend fun runCheckedCommand(command: String): Boolean {
        val feedback = runCommand(command)
        return check("Command /$command succeeds", feedback.succeeded, feedback.failures.joinToString().ifEmpty { null })
    }

    /**
     * 執行用戶端指令。用戶端指令在送出時就在用戶端執行完。
     *
     * @param command 不含開頭斜線的指令。
     */
    fun runClientCommand(command: String) {
        checkNotNull(client.player) { "No player to run the command" }.connection.sendCommand(command)
    }

    /**
     * 清空本機玩家的背包，等用戶端收到。
     *
     * - 背包已經是空的時不執行指令，因為原版對空背包執行清除會回報錯誤。
     *
     * @return 清空時為 true。
     */
    suspend fun clearInventory(): Boolean {
        val player = checkNotNull(client.player) { "No player to clear" }
        if (!player.inventory.isEmpty && !runCheckedCommand("clear @s")) return false
        return check("Inventory is empty", waitUntil { player.inventory.isEmpty })
    }

    /**
     * 把本機玩家傳送到指定位置與方向，等用戶端收到新的位置。
     *
     * - 到達以位置在容許差內、角度完全相等判斷。
     * - 原版把水平角度換算到 -180（含）到 180（不含）之間，例如 180 會變成 -180，永遠不等於傳入的值；所以 [yaw] 必須已在這個
     *   範圍內，否則直接丟出例外，不等待。朝北請用 -180。
     *
     * @param x 腳下的 x 座標。
     * @param y 腳下的 y 座標。
     * @param z 腳下的 z 座標。
     * @param yaw 水平角度，-180（含）到 180（不含）。
     * @param pitch 俯仰角度。
     * @return 到達時為 true。
     * @throws IllegalArgumentException [yaw] 不在 -180（含）到 180（不含）之間。
     */
    suspend fun teleport(x: Double, y: Double, z: Double, yaw: Float, pitch: Float): Boolean {
        require(yaw >= -HALF_TURN && yaw < HALF_TURN) { "Yaw $yaw is outside [-180, 180); the game would wrap it and the arrival check would never pass" }
        if (!runCheckedCommand("tp @s $x $y $z $yaw $pitch")) return false
        val target = Vec3(x, y, z)
        val arrived = waitUntil {
            val player = client.player
            player != null && player.position().distanceToSqr(target) < POSITION_TOLERANCE && player.yRot == yaw && player.xRot == pitch
        }
        return check("Teleported to $x $y $z", arrived)
    }

    /**
     * 等待指定的遊戲刻數。
     *
     * - 以用戶端世界的遊戲時間計算，刻加速時跟著變快。離開這個世界時提早結束。
     * - 只用在截圖時機，例如等演出播到某個畫面。其他等待一律等明確的條件。
     *
     * @param ticks 遊戲刻數。
     * @throws IllegalStateException 遊戲暫停中，遊戲時間不會前進。
     */
    suspend fun waitTicks(ticks: Int) {
        val level = checkNotNull(client.level) { "No world to count ticks in" }
        val end = level.gameTime + ticks
        while (client.level === level && level.gameTime < end) {
            check(!client.isPaused) { "The game is paused, so $ticks game ticks never pass" }
            autotestPollPause()
        }
    }

    /**
     * 等待用戶端跑完指定的刻數。沒有世界也會前進，用於主選單上的畫面。
     *
     * @param ticks 用戶端刻數。
     */
    suspend fun waitClientTicks(ticks: Int) {
        val end = AutotestClientTicks.completed + ticks
        while (AutotestClientTicks.completed < end) autotestPollPause()
    }

    /**
     * 等到條件成立，最多等整合伺服器與用戶端各跑 [maxTicks] 刻，見 [awaitOutcome]。
     *
     * - 用戶端離開開始等待時的世界、連線換掉，或整合伺服器換掉或停止時，等待失敗，原因記為一項檢查。
     * - 整合伺服器與用戶端從開始等待起都跑過 [maxTicks] 刻仍沒有等到時，等待失敗，見 [AutotestTickLimit]。上限以刻數計算，
     *   不看真實時間：機器忙時刻也跟著慢，其中一端較慢時等它跑滿，結果不受機器快慢影響。世界停在觀察暫停中、或刻加速時，
     *   兩端照樣計刻。
     * - 這個上限只是兜底：等待的狀態不可能再發生時能直接判斷的，改用 [awaitOutcome] 給出明確的失敗條件。
     * - 沒有整合伺服器時沒有刻數上限。
     * - 等待紀錄以呼叫的位置（檔名與行號）表示在等什麼。
     * - 要等的就是進入或離開世界時，改用 [waitToEnterWorld] 或 [waitToLeaveWorld]。
     *
     * @param maxTicks 整合伺服器與用戶端各自最多跑的刻數。
     * @param condition 每次檢查的條件。
     * @return 條件成立時為 true。
     */
    suspend fun waitUntil(maxTicks: Int = DEFAULT_WAIT_TICKS, condition: suspend () -> Boolean): Boolean {
        val captured = waitAnchors()
        val server = captured.server as? MinecraftServer
        val operation = callSite()
        val limit = server?.let { AutotestTickLimit(maxTicks = maxTicks, serverTicks = { it.tickCount.toLong() }, clientTicks = { AutotestClientTicks.completed }) }
        val result = awaitOutcome(operation, captured) {
            limit?.poll(condition) ?: if (condition()) AutotestWaitOutcome.Ready(Unit) else AutotestWaitOutcome.Pending("Not yet")
        }
        return result is AutotestWaitResult.Ready || check("The wait at $operation can finish", passed = false, detail = (result as AutotestWaitResult.Failed).reason)
    }

    /**
     * 等本機玩家換到另一個維度的過程結束，並把結果記為一項檢查。與 [waitUntil] 相同，但用戶端的世界在等待期間可以換掉。
     *
     * @param name 檢查的名稱。
     * @param condition 每次檢查的條件。
     * @return 條件成立時為 true。整合伺服器停止或超過刻數上限時失敗。
     */
    suspend fun waitAcrossDimensions(name: String, condition: suspend () -> Boolean): Boolean {
        val server = checkNotNull(client.singleplayerServer) { "No integrated server for $name" }
        val limit = AutotestTickLimit(maxTicks = DEFAULT_WAIT_TICKS, serverTicks = { server.tickCount.toLong() }, clientTicks = { AutotestClientTicks.completed })
        val result = awaitWithLifetime<Unit>(operation = callSite(), lifetime = { if (server.isRunning) null else "The integrated server stopped" }) { limit.poll(condition) }
        return check(name, passed = result is AutotestWaitResult.Ready, detail = (result as? AutotestWaitResult.Failed)?.reason)
    }

    /**
     * 等本機玩家進入世界，畫面與載入都結束，沒有時限，並把結果記為一項檢查。
     *
     * 原版放棄進入時以失敗結束：
     * - 顯示 [returnScreen]，也就是進入失敗或取消時回到的畫面；
     * - 顯示斷線、錯誤、警告或要玩家確認的畫面。自動測試不回答這些畫面，進入不會再繼續。
     *
     * @param name 檢查的名稱。
     * @param returnScreen 開始進入時交給原版的失敗畫面。
     * @return 進入世界時為 true。
     */
    suspend fun waitToEnterWorld(name: String, returnScreen: Screen): Boolean {
        val result = awaitWithLifetime(operation = callSite(), lifetime = { null }) {
            val screen = client.screen
            when {
                client.level != null && client.player != null && screen == null && client.overlay == null -> AutotestWaitOutcome.Ready(Unit)
                screen === returnScreen -> AutotestWaitOutcome.Failed("The game returned to the menu instead of entering the world")
                screen is DisconnectedScreen ||
                    screen is ErrorScreen ||
                    screen is AlertScreen ||
                    screen is ConfirmScreen ||
                    screen is BackupConfirmScreen ||
                    screen is DatapackLoadFailureScreen ->
                    AutotestWaitOutcome.Failed("The game shows ${screen.javaClass.simpleName} \"${screen.title.string}\" instead of entering the world")
                else -> AutotestWaitOutcome.Pending("Screen ${screen?.javaClass?.simpleName}")
            }
        }
        return check(name, passed = result is AutotestWaitResult.Ready, detail = (result as? AutotestWaitResult.Failed)?.reason)
    }

    /**
     * 等用戶端離開世界、整合伺服器結束，沒有時限，並把結果記為一項檢查。伺服器停不下來時一直等，由等待紀錄指出卡在這裡。
     *
     * @param name 檢查的名稱。
     * @return 離開世界時為 true。
     */
    suspend fun waitToLeaveWorld(name: String): Boolean {
        val result = awaitWithLifetime(operation = callSite(), lifetime = { null }) {
            if (client.level == null && client.singleplayerServer == null) AutotestWaitOutcome.Ready(Unit) else AutotestWaitOutcome.Pending("Still in the world")
        }
        return check(name, passed = result is AutotestWaitResult.Ready, detail = (result as? AutotestWaitResult.Failed)?.reason)
    }

    /**
     * 呼叫等待的程式位置：第一個不屬於這個類別的呼叫框。
     *
     * @return 檔名與行號。
     */
    private fun callSite(): String = Throwable().stackTrace
        .firstOrNull { it.className.substringBefore('$') != AutotestContext::class.java.name }
        ?.let { "${it.fileName}:${it.lineNumber}" } ?: "an unknown place"

    /**
     * 等到 [poll] 回報等到或不可能等到，沒有時限，見 [awaitWaitOutcome]。
     *
     * - 用戶端離開 [captured] 的世界、連線換掉，或整合伺服器換掉或停止時，以失敗結束。
     * - 兩次檢查之間以 [autotestPollPause] 暫停。這只是檢查已保留資料的頻率，檢查幾次不影響結果。
     * - 等待期間登記在這一段的等待紀錄。
     *
     * @param operation 在等什麼，寫進等待紀錄與失敗原因。
     * @param captured 等待依附的世界、連線與伺服器。預設為開始等待時的，見 [waitAnchors]。
     * @param poll 每次檢查。
     * @return 等到的值或失敗原因。
     */
    suspend fun <T> awaitOutcome(operation: String, captured: AutotestWaitAnchors = waitAnchors(), poll: suspend () -> AutotestWaitOutcome<T>): AutotestWaitResult<T> {
        val server = captured.server as? MinecraftServer
        return awaitWithLifetime(operation, lifetime = { waitLifetimeEnd(operation, captured, waitAnchors(), serverRunning = server?.isRunning == true) }, poll = poll)
    }

    /**
     * 以指定的結束條件等待，登記在這一段的等待紀錄，見 [awaitWaitOutcome]。
     *
     * @param operation 在等什麼。
     * @param lifetime 等待已不可能結束的原因。還可以結束時為 null。
     * @param poll 每次檢查。
     * @return 等到的值或失敗原因。
     */
    suspend fun <T> awaitWithLifetime(operation: String, lifetime: () -> String?, poll: suspend () -> AutotestWaitOutcome<T>): AutotestWaitResult<T> = awaitWaitOutcome(
        registration = pendingWaits.register(owner = OWNER, step = stepId, operation = operation, gameTime = client.level?.gameTime),
        lifetime = lifetime,
        gameTime = { client.level?.gameTime },
        pause = ::autotestPollPause,
        poll = poll,
    )

    /**
     * 等一個在別處執行的工作完成，沒有時限，見 [awaitOutcome] 與 [deferredOutcome]。等待的一方被取消不影響工作。
     *
     * @param operation 在等什麼。
     * @param work 工作。
     * @param captured 等待依附的世界、連線與伺服器，見 [awaitOutcome]。
     * @return 工作的結果或失敗原因。
     */
    suspend fun <T> awaitDeferred(operation: String, work: Deferred<T>, captured: AutotestWaitAnchors = waitAnchors()): AutotestWaitResult<T> = awaitOutcome(operation, captured) { deferredOutcome(operation, work) }

    /**
     * 在整合伺服器讀取、在這裡判斷，直到判斷等到或不可能等到，見 [awaitOutcome] 與 [AutotestServerSampling]。
     *
     * - [sample] 在伺服器執行緒執行，同時最多一次；[evaluate] 在這裡執行，可以記錄檢查。
     * - [captured] 沒有整合伺服器、伺服器不接受讀取或讀取丟出例外時失敗。
     *
     * @param operation 在等什麼。
     * @param captured 等待依附的世界、連線與伺服器，見 [awaitOutcome]。
     * @param sample 在伺服器讀一次。
     * @param evaluate 判斷讀到的內容。
     * @return 等到的值或失敗原因。
     */
    suspend fun <S, T> awaitServerOutcome(
        operation: String,
        captured: AutotestWaitAnchors = waitAnchors(),
        sample: (MinecraftServer) -> S,
        evaluate: (S) -> AutotestWaitOutcome<T>,
    ): AutotestWaitResult<T> {
        val server = captured.server as? MinecraftServer ?: return AutotestWaitResult.Failed("No integrated server for $operation")
        val sampling = AutotestServerSampling(executor = server) { sample(server) }
        return awaitOutcome(operation, captured) { sampling.poll(evaluate) }
    }

    /**
     * 目前的世界、連線與整合伺服器，供等待比對。要讓幾段等待依附同一組對象時先取得，再交給 [awaitOutcome]。
     *
     * @return 目前的對象。
     */
    fun waitAnchors() = AutotestWaitAnchors(world = client.level, connection = client.connection, server = client.singleplayerServer)

    /**
     * 等待並把結果記為一項檢查，見 [awaitOutcome]。
     *
     * @param name 檢查內容。
     * @param operation 在等什麼。
     * @param poll 每次檢查。
     * @return 等到的值。沒有等到時為 null，失敗原因已記在檢查中。
     */
    suspend fun <T : Any> awaitCheck(name: String, operation: String, poll: suspend () -> AutotestWaitOutcome<T>): T? = when (val result = awaitOutcome(operation = operation, poll = poll)) {
        is AutotestWaitResult.Ready -> result.value.also { check(name, passed = true) }
        is AutotestWaitResult.Failed -> null.also { check(name, passed = false, detail = result.reason) }
    }

    /**
     * 等一個排入的工作結束，沒有時限，見 [awaitOutcome]。只在沒有等到時記一項失敗的檢查；工作的結果由呼叫端再讀一次確認。
     *
     * @param name 檢查的名稱。
     * @param job 排入的工作。null 表示操作沒有排入。
     * @return 工作正常結束時為 true。
     */
    suspend fun awaitJob(name: String, job: Job?): Boolean {
        if (job == null) return check(name, passed = false, detail = "The operation was not queued")
        val result = awaitOutcome("the queued operation for: $name") {
            when {
                !job.isCompleted -> AutotestWaitOutcome.Pending("The operation is running")
                job.isCancelled -> AutotestWaitOutcome.Failed("The operation was cancelled or failed")
                else -> AutotestWaitOutcome.Ready(Unit)
            }
        }
        return result is AutotestWaitResult.Ready || check(name, passed = false, detail = (result as AutotestWaitResult.Failed).reason)
    }

    /**
     * 等到下一次世界繪製開始，由載入器的世界繪製開始事件得知（Fabric 為 `WorldRenderEvents.START`，Forge 與 NeoForge 為 `AFTER_SKY`）。
     *
     * 步驟在用戶端主執行緒上、兩幀之間執行，所以回傳時已有一幀在呼叫之後開始繪製世界，並依那一幀開始時的狀態算好顯示結果，例如本人
     * 手牌的擺放位置。呼叫之後到那一幀開始之間，狀態可能已經改變。
     *
     * @return 有新的一次世界繪製開始時為 true。
     */
    suspend fun waitForWorldRenderStart(): Boolean {
        val start = AutotestRenderFrames.started
        return waitUntil { AutotestRenderFrames.started > start }
    }

    /**
     * 移除測試世界中玩家與本 mod 實體以外的實體，例如區塊生成時出現的動物與掉落物，讓截圖只留下要看的東西。
     * 帶有 [KEEP_ENTITY_TAG] 標籤的實體保留。
     *
     * @return 在用戶端目前所在維度移除的實體。
     */
    suspend fun removeStrayEntities(): Set<UUID> {
        val dimension = client.level?.dimension()
        return onServer { server ->
            server.allLevels.flatMap { level ->
                val strays = level.allEntities.toList().filter {
                    it !is Player && KEEP_ENTITY_TAG !in it.tags && BuiltInRegistries.ENTITY_TYPE.getKey(it.type).namespace != MinecraftModMetadata.MOD_ID
                }
                strays.forEach(Entity::discard)
                if (level.dimension() == dimension) strays.map(Entity::getUUID) else emptyList()
            }.toSet()
        }
    }

    /**
     * 截一張圖，存成 PNG：在畫出那一幀的同一刻驗證並擷取，見 [AutotestFrameCapture]。
     *
     * - 在主選單上也可以使用，此時沒有實體要移除。
     * - 先移除雜散實體、清掉聊天與提示，再等 [SCREENSHOT_SETTLE_TICKS] 刻讓狀態送達。
     * - [expectedScreen] 不為 null 時，擷取的那一幀最上面畫的就是它；它被關掉時以失敗結束。
     * - 擷取不到時記為一項失敗的檢查，不寫檔、不加入 [screenshots]。
     * - 擷取到的影像在背景存成 PNG，步驟結束時才登記到 [screenshots]；寫不出來時記為一項失敗的檢查。
     *
     * @param name 截圖名稱，會加上步驟識別碼作為檔名。
     * @param expectedScreen 預期畫在最上面的畫面；為 null 時不看。
     * @param keepToasts 是否保留右上角的提示，用於確認提示本身。
     * @param keepChat 是否保留聊天訊息，用於確認訊息本身。
     * @return 擷取到那一幀、已排入寫出時為 true。寫出的結果在步驟結束時確認，見 [finishScreenshotWrites]。
     */
    suspend fun screenshot(name: String, expectedScreen: Screen? = null, keepToasts: Boolean = false, keepChat: Boolean = false): Boolean {
        val anchors = waitAnchors()
        val removed = if (anchors.world == null) emptySet() else removeStrayEntities()
        if (!sameSession(name, anchors)) return false
        // 聊天訊息與右上角的提示會遮住畫面，截圖前清掉。
        if (!keepChat) client.gui.chat.clearMessages(false)
        if (!keepToasts) client.toasts.clear()
        if (!timedPhase(SETTLE_PHASE) { settle(name, anchors) }) return false
        val screen = expectedScreen?.let(ScreenExpectation::Exactly) ?: ScreenExpectation.Unspecified
        return capture(name, FrameCaptureRequest(generation = AutotestFrameCapture.generation, screen = screen, camera = null), removed, anchors)
    }

    /**
     * 執行截圖的一個階段，並把耗時加到 [screenshotPhases]。
     *
     * @param phase [SCREENSHOT_PHASES] 中的位置。
     * @param block 階段本體。
     * @return [block] 的結果。
     */
    private inline fun <T> timedPhase(phase: Int, block: () -> T): T {
        val mark = DebugRealTimeClock.elapsed.markNow()
        try {
            return block()
        } finally {
            screenshotPhases.addAndGet(phase, mark.elapsedNow().inWholeMilliseconds)
        }
    }

    /**
     * 從指定位置與方向截圖，不移動玩家：暫時把鏡頭交給一個不在世界中的隱形盔甲座，並隱藏介面與手、切成第一人稱，截完圖再還原。
     *
     * - 擷取的那一幀要以這個鏡頭、這個位置與朝向畫世界。
     * - 截圖時不畫本機玩家：鏡頭不是玩家時，Forge 與 NeoForge 會畫出玩家，從玩家眼睛位置拍只會看到模型內部。Fabric 本來就不畫。
     * - 鏡頭的眼高直接設成盔甲座的眼高，不從前一個鏡頭補間。
     * - 視角與隱藏介面在仍是這裡設的值時還原；鏡頭實體與眼高只在同一個世界、鏡頭仍是這個盔甲座時還原。
     * - 沒有世界時記為一項失敗的檢查。
     *
     * @param name 截圖名稱。
     * @param eye 鏡頭的位置。
     * @param yaw 鏡頭的水平角度，與原版相同：0 朝南（z 增加的方向）。
     * @param pitch 鏡頭的俯仰角度，正值朝下。
     * @param beforeCapture 鏡頭就位後、截圖前執行，例如等鏡頭附近的地形畫好。
     * @return 擷取到那一幀、已排入寫出時為 true。寫出的結果在步驟結束時確認，見 [finishScreenshotWrites]。
     */
    suspend fun screenshotFrom(name: String, eye: Vec3, yaw: Float, pitch: Float, beforeCapture: suspend () -> Unit = {}): Boolean {
        val anchors = waitAnchors()
        val level = client.level ?: return check("Screenshot $name has a world to capture", passed = false)
        val camera = cameraStand(level, eye, yaw, pitch)
        val previous = client.cameraEntity ?: client.player
        val cameraAccess = client.gameRenderer.mainCamera as DebugCameraAccess
        val previousEyeHeight = cameraAccess.`mahjongcraft$eyeHeight`()
        val hideGui = client.options.hideGui
        val cameraType = client.options.cameraType
        val player = client.player
        val playerInvisible = player?.isInvisible == true
        client.options.hideGui = true
        player?.isInvisible = true
        client.options.cameraType = CameraType.FIRST_PERSON
        client.setCameraEntity(camera)
        cameraAccess.`mahjongcraft$setEyeHeight`(camera.eyeHeight)
        try {
            beforeCapture()
            if (!sameSession(name, anchors)) return false
            val removed = removeStrayEntities()
            if (!sameSession(name, anchors)) return false
            client.gui.chat.clearMessages(false)
            client.toasts.clear()
            if (!settle(name, anchors)) return false
            if (client.cameraEntity !== camera) return check("Screenshot $name keeps its temporary camera until capture", passed = false, detail = "${client.cameraEntity}")
            // 等待中鏡頭的眼高可能被原版的刻更新；送出前再設一次。
            cameraAccess.`mahjongcraft$setEyeHeight`(camera.eyeHeight)
            val expected = CameraExpectation(entity = camera, pose = CameraPose(x = eye.x, y = eye.y, z = eye.z, yaw = yaw, pitch = pitch))
            val request = FrameCaptureRequest(generation = AutotestFrameCapture.generation, screen = ScreenExpectation.Unspecified, camera = expected)
            return capture(name, request, removed, anchors)
        } finally {
            if (client.options.cameraType == CameraType.FIRST_PERSON) client.options.cameraType = cameraType
            if (client.options.hideGui) client.options.hideGui = hideGui
            player?.isInvisible = playerInvisible
            if (waitLifetimeEnd("screenshot $name", anchors, waitAnchors(), serverRunning = true) == null && client.cameraEntity === camera) {
                previous?.let(client::setCameraEntity)
                cameraAccess.`mahjongcraft$setEyeHeight`(previousEyeHeight)
            }
        }
    }

    /**
     * 建立一個不在世界中的隱形盔甲座當鏡頭，眼睛在 [eye]，朝向 [yaw]、[pitch]，上一刻的位置與朝向相同（不補間）。
     *
     * @param level 用戶端世界。
     * @param eye 眼睛的位置。
     * @param yaw 水平角度。
     * @param pitch 俯仰角度。
     * @return 盔甲座。
     */
    internal fun cameraStand(level: Level, eye: Vec3, yaw: Float, pitch: Float): ArmorStand {
        val camera = ArmorStand(level, eye.x, eye.y, eye.z)
        camera.setPos(eye.x, eye.y - camera.eyeHeight, eye.z)
        camera.isInvisible = true
        camera.setNoGravity(true)
        camera.yRot = yaw
        camera.yRotO = yaw
        camera.yHeadRot = yaw
        camera.yHeadRotO = yaw
        camera.xRot = pitch
        camera.xRotO = pitch
        camera.setOldPosAndRot()
        return camera
    }

    /**
     * 送出擷取請求並等它結束，見 [AutotestFrameCapture]。等待依附 [anchors]；結束時（含取消）沒有取走的影像會釋放。
     *
     * @param operation 在等什麼。
     * @param request 條件。
     * @param removed 要在畫世界時觀察是否還在的實體。
     * @param anchors 等待依附的世界、連線與伺服器。
     * @return 結果與不符合的幀的原因。結果是擷取到的影像時由呼叫端釋放。
     */
    internal suspend fun awaitFrame(operation: String, request: FrameCaptureRequest, removed: Set<UUID> = emptySet(), anchors: AutotestWaitAnchors = waitAnchors()): FrameCaptureResult {
        val capture = AutotestFrameCapture.submit(request, anchors, removed)
        var taken = false
        try {
            val result = awaitOutcome(operation, anchors) {
                when (val outcome = capture.outcome) {
                    null -> AutotestWaitOutcome.Pending(if (client.noRender) "Rendering is off" else capture.lastSkip ?: "No frame finished since the request")
                    else -> AutotestWaitOutcome.Ready(outcome)
                }
            }
            val outcome = when (result) {
                is AutotestWaitResult.Ready -> result.value
                is AutotestWaitResult.Failed -> CaptureOutcome.Failed(result.reason)
            }
            taken = outcome === capture.outcome
            return FrameCaptureResult(outcome = outcome, skipCount = capture.skipCount, skipKinds = capture.skipKinds.toSet(), lastSkip = capture.lastSkip)
        } finally {
            AutotestFrameCapture.finish(capture, taken)
        }
    }

    /**
     * 截圖途中等待之後確認仍是開始截圖時的世界、連線與伺服器；不是時記為一項失敗的檢查。
     *
     * @param name 截圖名稱。
     * @param anchors 開始截圖時的世界、連線與伺服器。
     * @return 仍相同時為 true。
     */
    private fun sameSession(name: String, anchors: AutotestWaitAnchors): Boolean {
        val server = anchors.server as? MinecraftServer
        val ended = waitLifetimeEnd("screenshot $name", anchors, waitAnchors(), serverRunning = server?.isRunning == true) ?: return true
        return check("Screenshot $name is captured", passed = false, detail = ended)
    }

    /**
     * 截圖前等 [SCREENSHOT_SETTLE_TICKS] 個用戶端世界刻讓狀態送達；等待依附 [anchors]，換了世界、連線或伺服器，或伺服器停止時
     * 記為一項失敗的檢查。開始時沒有世界（主選單）則等同樣多的用戶端刻。
     *
     * 用戶端世界凍結或遊戲暫停時不等：世界時間不前進，觀察暫停已等用戶端處理到凍結通知（見 [holdWorld]）。會暫停遊戲的畫面打開後，
     * 用戶端到下一幀才暫停，所以等待途中暫停時也立刻結束。
     *
     * @param name 截圖名稱。
     * @param anchors 開始截圖時的世界、連線與伺服器。
     * @return 等完且仍是同一個工作階段時為 true。
     */
    private suspend fun settle(name: String, anchors: AutotestWaitAnchors): Boolean {
        if (anchors.world == null) {
            waitClientTicks(SCREENSHOT_SETTLE_TICKS)
            return true
        }
        val level = client.level ?: return check("Screenshot $name is captured", passed = false, detail = "No world")
        // 凍結中世界時間不前進；觀察暫停已等用戶端處理到凍結通知，之前的狀態都已送達。
        if (clientWorldFrozen(level)) return true
        val end = level.gameTime + SCREENSHOT_SETTLE_TICKS
        val settled = awaitOutcome("the settling ticks before screenshot $name", anchors) {
            // 遊戲暫停時世界時間同樣不前進，要拍的是暫停遊戲的那個畫面。
            if (client.isPaused || level.gameTime >= end) AutotestWaitOutcome.Ready(Unit) else AutotestWaitOutcome.Pending("World time ${level.gameTime} of $end")
        }
        return settled is AutotestWaitResult.Ready || check("Screenshot $name is captured", passed = false, detail = (settled as AutotestWaitResult.Failed).reason)
    }

    /**
     * 擷取一幀並排入背景寫出 PNG；擷取不到時記為一項失敗的檢查。
     *
     * @param name 截圖名稱。
     * @param request 條件。
     * @param removed 要在畫世界時觀察是否還在的實體。
     * @param anchors 等待依附的世界、連線與伺服器。
     * @return 擷取到那一幀、已排入寫出時為 true。寫出的結果在步驟結束時確認，見 [finishScreenshotWrites]。
     */
    private suspend fun capture(name: String, request: FrameCaptureRequest, removed: Set<UUID>, anchors: AutotestWaitAnchors): Boolean {
        val frame = timedPhase(FRAME_PHASE) { awaitFrame("the frame for screenshot $name", request, removed, anchors).outcome }
        return when (frame) {
            is CaptureOutcome.Failed -> check("Screenshot $name is captured", passed = false, detail = frame.reason)
            is CaptureOutcome.Captured -> {
                frame.world?.removedPresent?.takeIf { it.isNotEmpty() }?.let { present ->
                    LOGGER.info("Screenshot {} was drawn while removed entities were still in the client world: {}", name, present)
                }
                val fileName = screenshotFile(name)
                val file = outputDirectory.resolve(fileName)
                // 與原版截圖相同，在 IO 執行緒寫檔；步驟結束時確認結果，見 [finishScreenshotWrites]。
                screenshotWrites += fileName to screenshotWriter.async {
                    frame.image.use { image ->
                        timedPhase(WRITE_PHASE) {
                            Files.createDirectories(file.parent)
                            image.writeToFile(file)
                        }
                    }
                }
                screenshotPhases.incrementAndGet(COUNT_PHASE)
                true
            }
        }
    }

    /**
     * 等這一步的截圖都寫完，取得其中一張的檔案，讓步驟檢查截圖的內容。
     *
     * @param name [screenshot] 使用的截圖名稱。
     * @return 截圖檔。沒有寫出來時為 null。
     */
    suspend fun finishedScreenshot(name: String): Path? {
        finishScreenshotWrites()
        val fileName = screenshotFile(name)
        return outputDirectory.resolve(fileName).takeIf { fileName in screenshots }
    }

    /**
     * 截圖在報告資料夾中的路徑。
     *
     * @param name 截圖名稱。
     * @return 相對路徑。
     */
    private fun screenshotFile(name: String): String = "screenshots/$stepId-$name.png"

    /**
     * 等這一步的截圖都寫完：寫好的依截圖順序登記到 [screenshots]，寫不出來的記為一項失敗的檢查。步驟結束時在用戶端主執行緒呼叫。
     */
    suspend fun finishScreenshotWrites() {
        val writes = screenshotWrites.toList()
        screenshotWrites.clear()
        for ((fileName, write) in writes) {
            try {
                write.await()
                screenshots += fileName
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: IOException) {
                check("Screenshot $fileName is written", passed = false, detail = failure.toString())
            } catch (failure: IllegalStateException) {
                check("Screenshot $fileName is written", passed = false, detail = failure.toString())
            }
        }
    }

    companion object {
        /** 截圖耗時分布的名稱。 */
        const val SCREENSHOT_TIMING = "screenshot"

        /** 截圖耗時分布的欄位，依序為等狀態送達、等那一幀畫好、存成 PNG 的毫秒數，以及截圖次數。 */
        val SCREENSHOT_PHASES = listOf("settleMillis", "frameMillis", "writeMillis", "count")

        /**
         * [waitUntil] 預設最多等的刻數：遊戲時間 5 分鐘。
         *
         * 一般的等待在幾刻到幾百刻之內結束。需要更久的等待（例如整場加速打完）在呼叫時給出自己的上限。
         */
        internal const val DEFAULT_WAIT_TICKS = 6000

        private const val SETTLE_PHASE = 0
        private const val FRAME_PHASE = 1
        private const val WRITE_PHASE = 2
        private const val COUNT_PHASE = 3

        /** 等待紀錄中用戶端等待的標示。 */
        private const val OWNER = "client"

        /** 截圖前等待狀態送達的遊戲刻數。逐步驟換成各自的回執之前保留。 */
        private const val SCREENSHOT_SETTLE_TICKS = 2

        /** 記錄截圖觀察的紀錄器。 */
        private val LOGGER: Logger = LoggerFactory.getLogger(AutotestContext::class.java)

        /** 半圈的角度，原版水平角度的範圍是 -180（含）到 180（不含）。 */
        private const val HALF_TURN = 180f

        /** 傳送後位置相同的容許誤差，為距離的平方。 */
        private const val POSITION_TOLERANCE = 1.0e-4
    }
}

/** 步驟生成的其他模組實體帶有這個標籤時，截圖前不會被移除。 */
internal const val KEEP_ENTITY_TAG: String = "mahjongcraft_autotest_keep"
