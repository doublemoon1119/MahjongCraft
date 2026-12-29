package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.AbortGameUseCase
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.MahjongRooms
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.KEEP_ENTITY_TAG
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.PlayerDecisionHudController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitAnchors
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.PreparationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.PreparedGame
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.TableHelperWaits
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.VenueSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.executeDeferred
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugFastCountdown
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.progression.DebugRoundCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.room.DebugRoomCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.MahjongTableRoomService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.MinecraftServer
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import java.util.concurrent.RejectedExecutionException
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/** 自動測試中開局的牌桌位置，以及開局後記下的牌桌識別碼，供之後的步驟使用。 */
internal object AutotestTable {
    /** 牌桌的位置。 */
    val POSITION: BlockPos = BlockPos(0, -60, 6)

    /** 開局的牌桌識別碼，還沒開局時為 null。每次設定都清掉 [lastSeat]。 */
    var tableId: Uuid? = null
        set(value) {
            field = value
            lastSeat = null
        }

    /**
     * 本機玩家在這張牌桌的起家座位（開場座位順序的位置），取自最近一次讀到、而且本機玩家在其中的對局。還沒讀到時為 null。
     *
     * - 回房後的房間名單是開局前的成員順序，不是座位順序，所以上一場的座位只能在對局還在時記下。
     * - 對局的玩家名單換局時會重新排列，所以取玩家記錄的起家座位，不取名單中的位置。
     */
    var lastSeat: Int? = null
        private set

    /**
     * 記下本機玩家在 [game] 中的起家座位。[game] 不在 [tableId] 或本機玩家不在其中時不變。
     *
     * @param game 伺服器上這張牌桌目前的對局。
     * @param playerId 本機玩家。
     */
    fun rememberSeat(game: Game, playerId: Uuid) {
        if (game.id != tableId) return
        game.tableState.players.firstOrNull { it.id == playerId }?.let { lastSeat = it.initialSeatIndex }
    }

    /**
     * 本機玩家是否坐在開局的牌桌對局中。
     *
     * @param client 目前客戶端。
     * @return 坐在這張牌桌時為 true。
     */
    fun isSeated(client: Minecraft): Boolean {
        val playerId = client.player?.uuid?.toKotlinUuid() ?: return false
        return tableId != null && GlobalContext.get().get<ClientMahjongStateStore>().findTableWhereSeated(playerId) == tableId
    }
}

/**
 * 截兩張牌桌的圖。
 *
 * - 一張是玩家目前的視角，另一張從牌桌前上方俯視整張桌子，四家的牌河與副露都在畫面中。
 * - 截圖前等本機玩家收到伺服器目前的操作提示，並關掉其他畫面。
 * - 有等玩家操作時打開操作介面，兩張圖都拍到它。
 *
 * @param name 截圖名稱。俯視的那張加上 `-overhead`。
 */
internal suspend fun AutotestContext.tableScreenshots(name: String) {
    check("The decision prompt reaches the client before $name", waitUntilDecisionSynced(), offeredActions())
    client.setScreen(null)
    GlobalContext.get().get<PlayerDecisionHudController>().reopen()
    screenshot(name)
    overheadScreenshot("$name-overhead", Vec3.atBottomCenterOf(AutotestTable.POSITION))
}

/**
 * 從指定位置的北方上方俯視截圖，與俯視牌桌的鏡頭相同距離與角度。
 *
 * @param name 截圖名稱。
 * @param center 要拍的位置。
 */
internal suspend fun AutotestContext.overheadScreenshot(name: String, center: Vec3) {
    screenshotFrom(name, Vec3(center.x, center.y + OVERHEAD_HEIGHT, center.z - OVERHEAD_DISTANCE), yaw = 0f, pitch = OVERHEAD_PITCH)
}

/**
 * 從坐在桌邊的眼睛高度看浮在桌上的面板截圖，與玩家實際看到直立面板的角度相同。
 *
 * 鏡頭在指定位置的北方，準星稍微朝下、落在桌面以下：面板會依玩家看著哪一行切換明細，準星不落在面板上，截到的才是自動輪流的畫面。
 *
 * @param name 截圖名稱。
 * @param stage 面板所屬表演的位置，也就是面板下方舞台的高度。
 */
internal suspend fun AutotestContext.seatedScreenshot(name: String, stage: Vec3) {
    val eye = Vec3(stage.x, stage.y - SEATED_EYE_BELOW_STAGE, stage.z - SEATED_DISTANCE)
    val pitch = Math.toDegrees(atan2(SEATED_AIM_BELOW_STAGE - SEATED_EYE_BELOW_STAGE, SEATED_DISTANCE)).toFloat()
    screenshotFrom(name, eye, yaw = 0f, pitch = pitch)
}

/**
 * 從坐著的本人眼睛位置往下看自己的手牌截圖，用來確認手牌牌面看得清楚。鏡頭朝向與本人相同，只把視線壓低。
 *
 * @param name 截圖名稱。
 * @return 截圖成功時為 true。
 */
internal suspend fun AutotestContext.handScreenshot(name: String): Boolean {
    val player = client.player ?: return check("Screenshot $name has a local player", passed = false)
    return screenshotFrom(name, player.getEyePosition(1.0f), yaw = player.yRot, pitch = HAND_PITCH)
}

/** 本機玩家離牌桌中心多遠以內算站在桌邊，在伺服器接受開局的距離之內。 */
private const val BESIDE_TABLE_DISTANCE: Double = 5.0

/** 傳送到桌邊時站在牌桌北方多遠。 */
private const val STANDING_DISTANCE: Double = 3.0

/** 看手牌的鏡頭俯角，坐著時手牌整排都在畫面下半部。 */
private const val HAND_PITCH = 55f

/** 俯視鏡頭比拍攝位置高多少格。 */
private const val OVERHEAD_HEIGHT = 5.5

/** 俯視鏡頭在拍攝位置北方多遠。 */
private const val OVERHEAD_DISTANCE = 4.0

/** 坐著看面板的鏡頭在拍攝位置北方多遠，整個排名面板都在畫面中。 */
private const val SEATED_DISTANCE = 7.0

/** 坐著看面板的眼睛比舞台低多少格，約是坐在桌邊時眼睛的高度。 */
private const val SEATED_EYE_BELOW_STAGE = 1.0

/** 坐著看面板的準星對準舞台下方多低，比桌面低，面板最低也在桌面之上。 */
private const val SEATED_AIM_BELOW_STAGE = 1.9

/** 俯視鏡頭的俯角。 */
private const val OVERHEAD_PITCH = 52f

/**
 * 牌桌目前是否在播演出：直接查伺服器判斷能否接受下一個操作的同一份狀態。
 *
 * @return 在播演出，或還沒開局時為 true。
 */
internal suspend fun AutotestContext.isTableBusy(): Boolean {
    val tableId = AutotestTable.tableId ?: return true
    return onServer { server -> AutotestWorldServices.services(server).presentationBusyTracker.isBusy(tableId) }
}

/**
 * 等到牌桌沒有在播演出。
 *
 * @return 在時限內停下時為 true。
 */
internal suspend fun AutotestContext.waitUntilTableIdle(): Boolean = waitUntil { !isTableBusy() }

/**
 * 伺服器上這張牌桌的對局是否可以接受下一個操作，條件與 debug 場景載入時相同：
 *
 * - 對局進行中，不在換局或結束的途中。
 * - 牌桌沒有在播演出。
 *
 * - 對局狀態與牌桌是否在播演出在同一個伺服器執行緒回呼內檢查。權威狀態由背景工作更新，所以查完演出後再讀一次對局，
 *   對局已有更新時當作還不能操作，由呼叫端下次輪詢再判斷。
 * - 讀到對局時順便記下本機玩家的座位，見 [AutotestTable.lastSeat]。
 *
 * @return 可以接受操作時為 true。
 */
internal suspend fun AutotestContext.isGameReady(): Boolean {
    val tableId = AutotestTable.tableId ?: return false
    val (game, ready) = onServer { server ->
        val services = AutotestWorldServices.services(server)
        val game = services.authoritativeStore.state.value.games[tableId]
        val ready = game != null && !game.isMatchOver && game.pendingTransition == null && !services.presentationBusyTracker.isBusy(tableId)
        game to (ready && services.authoritativeStore.state.value.games[tableId] === game)
    }
    if (game == null) return false
    client.player?.let { AutotestTable.rememberSeat(game, it.uuid.toKotlinUuid()) }
    return ready
}

/**
 * 確保本機玩家坐在開局的牌桌對局中，而且對局可以接受下一個操作。
 *
 * - 先等牌桌有可以接受操作的對局，或回到房間。牌桌回到房間時以 [restart] 再開一場，等開局完成並確認牌桌上是要求的那一場。
 * - 之後的檢查都針對確認的那一場：本機玩家在自己的座位上，這張牌桌每個 AI 座位上也都有角色，對局可以接受操作。
 * - 每一步的牌局固定，但可能很早就有人和牌而結束，因此需要牌局的步驟在開始前先呼叫。
 * - 確認的那一場在檢查期間回到房間時再準備一次：牌桌必須是那一場回來的房間，從那個房間再開一場；
 *   牌桌已換成別的場次或別的房間時記錄失敗，不改用別的場次。第二次準備時又結束就記錄失敗。
 * - 牌桌換成別的場次或被移除時記錄失敗，不改用別的場次。
 *
 * @param captured 準備依附的世界、連線與伺服器，例如呼叫端在更早的時候記下的；預設為現在的。
 * @param restart 牌桌回到房間時要求開下一場，收到讀到的房間，交回要求；要求失敗時記錄失敗並回傳 null。
 *   等開局完成、核對場次與座位及其餘檢查都由這裡進行。null 時以房主身分讓本機玩家坐到最近一次讀到的座位的下一席，
 *   見 [requestNextMatchAtAnotherSeat]。
 * @return 坐在對局中而且對局可以接受操作時為 true。
 */
internal suspend fun AutotestContext.ensureGameRunning(
    captured: AutotestWaitAnchors = waitAnchors(),
    restart: (suspend (tableId: Uuid, room: Room) -> RequestedStart?)? = null,
): Boolean {
    val tableId = AutotestTable.tableId ?: return false
    return when (TableHelperWaits.prepareTwice { returnedFrom -> prepareGame(tableId, restart, captured, returnedFrom) }) {
        PreparationResult.READY -> true
        PreparationResult.READY_AFTER_RETURN -> check("The next match stays open through its checks", passed = true)
        PreparationResult.FAILED -> false
        PreparationResult.ENDED_TWICE -> check("The next match stays open through its checks", passed = false)
    }
}

/**
 * 開下一場的要求。
 *
 * @property seat 要求本機玩家坐的起家座位。
 * @property matchId 要求的場次。
 * @property start 排入開局的結果：開局的工作，沒有排入時為 null。
 */
internal class RequestedStart(val seat: Int, val matchId: Uuid, val start: Deferred<Job?>)

/** [waitWithinMatch] 的結果。 */
private enum class WithinMatch {
    /** 條件成立。 */
    READY,

    /** 這一場先回到房間。 */
    ENDED,

    /** 等待沒能結束，例如離開了世界；原因已記為一項檢查。 */
    INTERRUPTED,

    /** 牌桌換成別的場次或被移除，已記錄失敗。 */
    REPLACED,
}

/**
 * 在伺服器執行緒讀一次場地。權威狀態由背景工作更新，查完演出後對局已換掉時當作還不能操作。
 *
 * @param server 整合伺服器。
 * @param venueId 場地識別碼。
 * @return 讀到的場地。
 */
private fun sampleVenue(server: MinecraftServer, venueId: Uuid): VenueSnapshot = VenueSnapshot.read(AutotestWorldServices.services(server), venueId)

/**
 * 確保牌桌有對局，並檢查本機玩家與 AI 都在座位上。牌桌已回到房間時先以 [restart] 再開一場。
 *
 * @param tableId 牌桌識別碼。
 * @param restart 開下一場的方式，見 [ensureGameRunning]。
 * @param captured 準備開始時的世界、連線與伺服器，兩次準備共用。
 * @param returnedFrom 上一次準備確認的那一場已回到房間時為它：牌桌必須是它回來的房間，見 [TableHelperWaits.returnedRoom]。
 *   第一次準備時為 null。
 * @return 檢查結果。
 */
private suspend fun AutotestContext.prepareGame(
    tableId: Uuid,
    restart: (suspend (tableId: Uuid, room: Room) -> RequestedStart?)?,
    captured: AutotestWaitAnchors,
    returnedFrom: Uuid?,
): PreparedGame {
    val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
    val checkName = if (returnedFrom == null) "The table has a game or a room" else "The table is the room match $returnedFrom returned to"
    val settled = awaitServerOutcome(
        operation = if (returnedFrom == null) "a game or a room at the table" else "the room match $returnedFrom returned to",
        captured = captured,
        sample = { sampleVenue(it, tableId) },
        evaluate = { venue ->
            // 讀到對局就記下本機玩家的座位，換座位才不會沿用過時的座位，見 [AutotestTable.lastSeat]。
            venue.game?.let { AutotestTable.rememberSeat(it, playerId) }
            if (returnedFrom == null) TableHelperWaits.gameOrRoom(venue) else TableHelperWaits.returnedRoom(venue, returnedFrom)
        },
    )
    val venue = when (settled) {
        is AutotestWaitResult.Ready -> settled.value.also { check(checkName, passed = true) }
        is AutotestWaitResult.Failed -> return PreparedGame.Failed.also { check(checkName, passed = false, detail = settled.reason) }
    }
    val game = when (val room = venue.room) {
        null -> checkNotNull(venue.readyGame)
        else -> startRequestedMatch(tableId, room, captured, restart) ?: return PreparedGame.Failed
    }
    val matchId = game.matchId
    AutotestTable.rememberSeat(game, playerId)
    client.setScreen(null)
    val seated = waitWithinMatch(tableId, matchId) { AutotestTable.isSeated(client) }
    if (seated != WithinMatch.READY) return checkedWait("The player is seated at the table", seated, matchId) { null }
    val atSeat = waitWithinMatch(tableId, matchId) { seatDistance(tableId)?.let { it <= SEAT_TOLERANCE } == true }
    if (atSeat != WithinMatch.READY) return checkedWait("The player is at their seat", atSeat, matchId) { "distance ${seatDistance(tableId)}" }
    val characters = waitWithinMatch(tableId, matchId) { tableCharacters(tableId)?.isComplete == true }
    if (characters != WithinMatch.READY) return checkedWait("Every AI seat at the table has a character", characters, matchId) { tableCharacters(tableId).toString() }
    // 檢查期間對局會繼續進行，可以接受操作的狀態放在最後確認，緊接著下一個操作。
    val ready = waitWithinMatch(tableId, matchId) { isGameReady() }
    if (ready != WithinMatch.READY) return checkedWait("The game can take the next action", ready, matchId) { null }
    return PreparedGame.Ready
}

/**
 * 以 [restart] 要求開下一場，等開局完成，確認牌桌上是要求的那一場、本機玩家坐在要求的座位。
 *
 * - 排入開局被拒、開局的工作被取消或失敗、開局完成後牌桌不是要求的那一場（被拒、被換掉或已中止）都記錄失敗。
 * - 等待都依附 [captured]，世界、連線或伺服器換掉時失敗。
 * - 要求之前先讓本機玩家站到桌邊，見 [standBesideTable]。
 *
 * @param tableId 牌桌識別碼。
 * @param room 讀到的房間，開局以它為準。
 * @param captured 準備開始時的世界、連線與伺服器。
 * @param restart 開下一場的方式，見 [ensureGameRunning]。
 * @return 開好的那一場。失敗時為 null，已記錄。
 */
private suspend fun AutotestContext.startRequestedMatch(
    tableId: Uuid,
    room: Room,
    captured: AutotestWaitAnchors,
    restart: (suspend (tableId: Uuid, room: Room) -> RequestedStart?)?,
): Game? {
    if (!standBesideTable()) return null
    val requested = (if (restart != null) restart(tableId, room) else requestNextMatchAtAnotherSeat(room, captured)) ?: return null
    val job = when (val queued = awaitDeferred("the match start request", requested.start, captured)) {
        is AutotestWaitResult.Failed -> return null.also { check("The match start is queued", passed = false, detail = queued.reason) }
        is AutotestWaitResult.Ready -> queued.value
    }
    if (job == null) return null.also { check("The match start is queued", passed = false, detail = "The player is not on the server or the data is unavailable") }
    check("The match start is queued", passed = true)
    val finished = CompletableDeferred<Throwable?>()
    job.invokeOnCompletion { cause -> finished.complete(cause) }
    val failure = when (val completed = awaitDeferred("the match start", finished, captured)) {
        is AutotestWaitResult.Failed -> completed.reason
        is AutotestWaitResult.Ready -> completed.value?.let { "The start did not complete: $it" }
    }
    if (failure != null) return null.also { check("A new match starts", passed = false, detail = failure) }
    val started = awaitServerOutcome(
        operation = "the requested match at the table",
        captured = captured,
        sample = { sampleVenue(it, tableId) },
        evaluate = { TableHelperWaits.startedMatch(it, requested.matchId) },
    )
    val game = when (started) {
        is AutotestWaitResult.Ready -> started.value.also { check("A new match starts", passed = true) }
        is AutotestWaitResult.Failed -> return null.also { check("A new match starts", passed = false, detail = started.reason) }
    }
    val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
    val seated = game.tableState.players.firstOrNull { it.id == playerId }?.initialSeatIndex
    return game.takeIf { check("The new match seats the player at seat ${requested.seat}", seated == requested.seat, "seat $seated") }
}

/**
 * 在 [matchId] 這一場還在牌桌上時等 [condition] 成立。
 *
 * - 這一場是否還在牌桌上以同一份權威狀態判斷，見 [TableHelperWaits.preparedMatch]。
 * - 牌桌換成別的場次或被移除時記錄失敗，不改用別的場次。
 *
 * @param tableId 牌桌識別碼。
 * @param matchId 要等的那一場。
 * @param condition 要等的條件。
 * @return 等待的結果。
 */
private suspend fun AutotestContext.waitWithinMatch(tableId: Uuid, matchId: Uuid, condition: suspend () -> Boolean): WithinMatch {
    fun placement() = TableHelperWaits.preparedMatch(
        venue = VenueSnapshot.of(state = AutotestWorldServices.services().authoritativeStore.state.value, venueId = tableId, presentationBusy = false),
        matchId = matchId,
    )
    var left: TableHelperWaits.PreparedMatch? = null
    val done = waitUntil {
        left = placement().takeIf { it !is TableHelperWaits.PreparedMatch.Same }
        when {
            left != null -> true
            condition() -> {
                // 條件可能跨過暫停點讀取，成立後再確認讀到的仍是同一場。
                left = placement().takeIf { it !is TableHelperWaits.PreparedMatch.Same }
                true
            }
            else -> false
        }
    }
    return when (val change = left) {
        is TableHelperWaits.PreparedMatch.Replaced -> WithinMatch.REPLACED.also { check("The prepared match stays at the table", passed = false, detail = change.detail) }
        TableHelperWaits.PreparedMatch.Returned -> WithinMatch.ENDED
        else -> if (done) WithinMatch.READY else WithinMatch.INTERRUPTED
    }
}

/**
 * 記錄一次沒有成立的等待。這一場已回到房間時不算失敗；被換掉時失敗已記錄。
 *
 * @param name 檢查名稱。
 * @param result [waitWithinMatch] 的結果，不是 [WithinMatch.READY]。
 * @param matchId 等待的那一場。
 * @param detail 逾時時附上的細節，只在逾時時讀取。
 * @return 準備的結果。
 */
private suspend fun AutotestContext.checkedWait(name: String, result: WithinMatch, matchId: Uuid, detail: suspend () -> String?): PreparedGame = when (result) {
    WithinMatch.ENDED -> PreparedGame.Ended(matchId)
    WithinMatch.INTERRUPTED -> PreparedGame.Failed.also { check(name, passed = false, detail = detail()) }
    WithinMatch.READY, WithinMatch.REPLACED -> PreparedGame.Failed
}

/**
 * 本機玩家離牌桌太遠時傳送到桌邊。伺服器只接受在牌桌附近的玩家開局，之前的步驟可能把玩家留在別處，例如別人的牌桌旁。
 *
 * @return 已在桌邊或傳送成功時為 true。失敗時已記錄。
 */
private suspend fun AutotestContext.standBesideTable(): Boolean {
    val table = Vec3.atBottomCenterOf(AutotestTable.POSITION)
    if (checkNotNull(client.player).position().distanceTo(table) <= BESIDE_TABLE_DISTANCE) return true
    return teleport(x = table.x, y = table.y, z = table.z - STANDING_DISTANCE, yaw = 0f, pitch = 30f)
}

/**
 * 以房主身分要求再開一場，指定本機玩家坐到最近一次讀到的起家座位的下一席。
 *
 * - 讀到的座位取自 [AutotestTable.lastSeat]。還沒記下時（例如上一場在第一次讀取前就結束）坐座位 0。
 * - 換座位用來檢查新座位沒有被上一場的 AI 擋住。記下的座位若來自更早的一場，新座位可能剛好就是上一場的座位，
 *   這時只少了這項檢查，其餘檢查不受影響。
 * - 開局以 [room] 為準：房間在排入前換掉時開局被拒，見 [MahjongTableRoomService.start]。
 *
 * @param room 讀到的房間。
 * @param captured 準備開始時的世界、連線與伺服器。
 * @return 要求。本機玩家不在房間或伺服器不接受排入時記錄失敗並回傳 null。
 */
private fun AutotestContext.requestNextMatchAtAnotherSeat(room: Room, captured: AutotestWaitAnchors): RequestedStart? {
    val playerId = checkNotNull(client.player).uuid
    val members = room.playerIds
    if (!check("The player is a member of the room", playerId.toKotlinUuid() in members)) return null
    val server = captured.server as? MinecraftServer ?: return null.also { check("The match start is queued", passed = false, detail = "No integrated server") }
    val seat = AutotestTable.lastSeat?.let { (it + 1) % members.size } ?: 0
    val seatOrder = DebugRoomCommand.seatOrder(members, playerId.toKotlinUuid(), seat)
    val matchId = Uuid.random()
    val start = try {
        server.executeDeferred {
            server.playerList.getPlayer(playerId)?.let {
                AutotestWorldServices.services(server).roomService.start(player = it, seatOrder = seatOrder, matchId = matchId, expectedRoom = room)
            }
        }
    } catch (rejected: RejectedExecutionException) {
        return null.also { check("The match start is queued", passed = false, detail = "The start could not be scheduled: $rejected") }
    }
    return RequestedStart(seat = seat, matchId = matchId, start = start)
}

/**
 * 等到伺服器在等本機玩家這一輪的動作（摸牌後或鳴牌後出牌），而且對局可以接受操作，見 [isGameReady]。
 *
 * - 這時沒有其他玩家在決定要不要回應、沒有開著的規則選擇，對局在本機玩家動作或計時用完之前不會往前。
 * - 等待期間這一場結束或離開牌桌時直接記錄失敗；指定 [sameRoundAs] 時，換到別場或下一局也直接記錄失敗。
 *
 * @param sameRoundAs 要等的那一局的對局；null 時不限哪一局。
 * @return 輪到本機玩家動作時讀到的對局。等不到時已記錄失敗並回傳 null。
 */
private suspend fun AutotestContext.awaitLocalTurn(sameRoundAs: Game? = null): Game? {
    val tableId = AutotestTable.tableId ?: return null
    val playerId = checkNotNull(client.player) { "No player to wait for" }.uuid.toKotlinUuid()
    var detail = "No game at the table"
    var reached = false
    var sample: Game? = null
    val settled = waitUntil {
        val game = AutotestWorldServices.services().gameRepository.getGame(tableId)
        val state = game?.tableState
        detail = "phase ${state?.turnPhase}, current ${state?.currentPlayer?.id}, decision ${game?.pendingRuleDecision}, match over ${game?.isMatchOver}"
        reached = game != null &&
            game.pendingRuleDecision == null &&
            state?.currentPlayer?.id == playerId &&
            state.turnPhase in LOCAL_TURN_PHASES &&
            isGameReady() &&
            serverDecisionKey() != null
        val otherRound = sameRoundAs != null &&
            (game?.matchId != sameRoundAs.matchId || game.tableState.roundSerial != sameRoundAs.tableState.roundSerial)
        reached = reached && !otherRound
        sample = game
        reached || game == null || game.isMatchOver || otherRound
    }
    return sample.takeIf { check("The local player is to act in a quiet hand", settled && reached, detail) }
}

/**
 * 等到輪到本機玩家動作（見 [awaitLocalTurn]），停住牌桌的決策計時，讓對局停在這一輪直到交出的持有關掉。
 *
 * - 這一輪只等本機玩家，計時停住之後對局不會自己前進，例如之後的步驟要強制結束本局或存檔離開。
 * - 停住之前計時可能剛好用完：停住並校正之後再確認仍是等待成立時讀到的那個決策（同一場、同一個決策修訂）；
 *   不是時放開，等下一次輪到本機玩家。
 * - 等待期間本機玩家可能先要回應別人的捨牌。測試不回應，由逾時代為跳過，所以回應的倒數跟著伺服器加速，見 [DebugFastCountdown]。
 *   本機玩家自己這一輪的倒數不加速，不會在讀到之前用完。
 * - 每一次重試都要對局前進過；這一場結束、離開牌桌或換成別場時失敗而結束。指定 [sameRoundAs] 時換到下一局也失敗而結束。
 *
 * @param sameRoundAs 要停在的那一局的對局；null 時不限哪一局。
 * @return 持有，關掉時計時恢復。等不到本機玩家這一輪時已記錄失敗並回傳 null。
 */
internal suspend fun AutotestContext.holdLocalTurn(sameRoundAs: Game? = null): AutoCloseable? {
    val tableId = AutotestTable.tableId ?: return null
    val services = AutotestWorldServices.services()
    val debug = AutotestWorldServices.debug()
    var expectedMatch: Uuid? = null
    while (true) {
        val turn = debug.fastCountdown.open(tableId) { it.phase in REACTION_PHASES }.use { awaitLocalTurn(sameRoundAs) } ?: return null
        if (expectedMatch != null && turn.matchId != expectedMatch) {
            return null.also { check("The local player's turn stays in match $expectedMatch", passed = false, detail = "now match ${turn.matchId}") }
        }
        expectedMatch = turn.matchId
        val hold = debug.decisionTimerHold.open(tableId)
        var kept = false
        try {
            // 停住之後校正一次：之前讀到「沒有停住」的校正都已結束，它們建立的計時在這次校正暫停。
            withContext(services.dispatchers.main) { debug.decisionAvailability.reconcile(tableId) }
            val held = services.gameRepository.getGame(tableId)
            kept = held != null && held.matchId == turn.matchId && held.decisionRevision == turn.decisionRevision
        } finally {
            if (!kept) hold.close()
        }
        if (kept) return hold
    }
}

/**
 * 以 `/mahjongcraft debug round end` 強制結束目前這一局，等指令回覆，回覆是本局已結束時才算成功。拒絕或規則失敗都記為失敗。
 *
 * @param options 選項文字，例如 `[combo=1]`；null 時不寫選項。
 * @return 本局已強制結束時為 true。
 */
internal suspend fun AutotestContext.endRoundByCommand(options: String? = null): Boolean {
    val feedback = runCommand(listOfNotNull("mahjongcraft debug round end", options).joinToString(" "))
    // 指令在背景寫入，結果之後才以回饋送回。
    val answered = waitUntil { feedback.answered }
    val replies = (feedback.successes + feedback.failures).joinToString().ifEmpty { "No reply" }
    return check("The round ends by command", answered && feedback.succeeded && feedback.successes == listOf(DebugRoundCommand.ROUND_ENDED_MESSAGE), replies)
}

/**
 * 中止 [venueId] 上的對局，等場地回到房間。
 *
 * - 先讀一次場地。已經是房間時直接成功，例如新建的房間。
 * - 否則記下讀到的那一場，以場次中止，見 [AbortGameUseCase.abortMatch]：不論它之後又進行到哪一局都會中止，
 *   後來換上的別場不會被中止。那一場已經自己結束時不中止，改等它照一般流程回房。
 * - 接著等場地成為那一場回來的房間，見 [TableHelperWaits.matchReturn]。換成別場、牌桌被移除、或結束卻沒有排定回房時失敗。
 * - 一般回房要先播完整場結算，由伺服器的心跳推進，這裡不設時限。
 * - 指定 [ownedMatchIds] 時只中止其中的場次：讀到的對局是別場時不中止，回傳 false。
 *
 * @param venueId 場地識別碼。
 * @param reasonId 中止原因。
 * @param diagnostic 中止的診斷說明。
 * @param ownedMatchIds 只中止這些場次。null 時中止讀到的任何一場。
 * @param captured 讀取與等待依附的世界、連線與伺服器；預設為現在的。
 * @return 場地成為那一場回來的房間，或一開始就是房間時為 true。讀到的是別場時為 false。其他失敗已記錄並回傳 false。
 */
internal suspend fun AutotestContext.endMatchAt(
    venueId: Uuid,
    reasonId: String,
    diagnostic: String,
    ownedMatchIds: Set<Uuid>? = null,
    captured: AutotestWaitAnchors = waitAnchors(),
): Boolean {
    val first = awaitServerOutcome(
        operation = "the venue before ending its match",
        captured = captured,
        sample = { sampleVenue(it, venueId) },
        evaluate = { AutotestWaitOutcome.Ready(it) },
    )
    val venue = when (first) {
        is AutotestWaitResult.Ready -> first.value
        is AutotestWaitResult.Failed -> return false.also { check("The venue can be read before ending its match", passed = false, detail = first.reason) }
    }
    val game = venue.game
    if (game == null) return venue.room != null
    val matchId = game.matchId
    if (ownedMatchIds != null && matchId !in ownedMatchIds) return false
    val server = captured.server as? MinecraftServer ?: return false
    AutotestWorldServices.debug(server).matchAbort.abortMatch(venueId = venueId, matchId = matchId, reasonId = reasonId, diagnostic = diagnostic)
    return awaitMatchReturn(venueId, matchId, captured)
}

/**
 * 等 [matchId] 這一場回到 [venueId] 的房間，見 [TableHelperWaits.matchReturn]。換成別場、牌桌被移除、或結束卻沒有排定回房時失敗。
 *
 * @param venueId 場地識別碼。
 * @param matchId 要等的那一場。
 * @param captured 讀取與等待依附的世界、連線與伺服器；預設為現在的。
 * @return 回到房間時為 true；失敗已記為檢查。
 */
internal suspend fun AutotestContext.awaitMatchReturn(venueId: Uuid, matchId: Uuid, captured: AutotestWaitAnchors = waitAnchors()): Boolean {
    val returned = awaitServerOutcome(
        operation = "match $matchId back to the room",
        captured = captured,
        sample = { sampleVenue(it, venueId) },
        evaluate = { TableHelperWaits.matchReturn(it, matchId) },
    )
    return when (returned) {
        is AutotestWaitResult.Ready -> true
        is AutotestWaitResult.Failed -> false.also { check("Match $matchId returns to the room", passed = false, detail = returned.reason) }
    }
}

/**
 * 以房主身分把房間改成 [config]，確認伺服器套用。只用來準備測試要的房間設定。
 *
 * - 直接寫入房間設定，不經玩家從房間畫面送出設定時的審查與回饋（見 [MahjongTableRoomService.updateConfig]），
 *   所以不能用來驗證玩家送出的設定。[config] 必須是房間畫面做得到的設定。
 * - 先讀一次房間，只改讀到的那個房間實例：房間在中間換掉、本機玩家不是房主或設定不被接受時，更新被拒絕，記錄失敗。
 *   寫入丟出例外時同樣記錄失敗，見 [TableHelperWaits.settingsWriteFailure]。
 * - 更新被接受後再讀一次，房間必須仍是那個實例、設定仍是 [config]。
 *
 * @param tableId 牌桌識別碼。
 * @param config 新的設定。
 * @param name 檢查名稱。
 * @return 房間已套用時為 true。失敗時已記錄。
 */
internal suspend fun AutotestContext.applyRoomSettings(tableId: Uuid, config: GameConfig, name: String): Boolean {
    val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
    val captured = waitAnchors()
    val server = captured.server as? MinecraftServer ?: return check(name, passed = false, detail = "No integrated server")
    val read = awaitServerOutcome(
        operation = "the room before its settings change",
        captured = captured,
        sample = { sampleVenue(it, tableId).room },
        evaluate = { room -> room?.let { AutotestWaitOutcome.Ready(it) } ?: AutotestWaitOutcome.Failed("The venue is not a room") },
    )
    val room = when (read) {
        is AutotestWaitResult.Ready -> read.value
        is AutotestWaitResult.Failed -> return check(name, passed = false, detail = read.reason)
    }
    val instanceId = room.admission.instanceId
    val failure = TableHelperWaits.settingsWriteFailure(config) {
        AutotestWorldServices.debug(server).updateRoomConfig(roomId = tableId, operatorId = playerId, newConfig = config, expectedInstanceId = instanceId)
    }
    if (failure != null) return check(name, passed = false, detail = failure)
    val applied = awaitServerOutcome(
        operation = "the room after its settings change",
        captured = captured,
        sample = { sampleVenue(it, tableId).room },
        evaluate = { current ->
            when {
                current?.admission?.instanceId != instanceId -> AutotestWaitOutcome.Failed("The room was replaced: ${current?.admission?.instanceId}")
                current.gameConfig != config -> AutotestWaitOutcome.Failed("The room has other settings")
                else -> AutotestWaitOutcome.Ready(Unit)
            }
        },
    )
    return check(name, applied is AutotestWaitResult.Ready, (applied as? AutotestWaitResult.Failed)?.reason)
}

/**
 * 伺服器上本機玩家與自己座位的水平距離。
 *
 * @param tableId 牌桌識別碼。
 * @return 水平距離。不在對局中或座位無法解析時為 null。
 */
private suspend fun AutotestContext.seatDistance(tableId: Uuid): Double? {
    val playerId = checkNotNull(client.player).uuid
    val runtime = AutotestWorldServices.runtime()
    val roster = runtime.services.gameRepository.getGame(tableId)?.tableState?.players?.map { it.id } ?: return null
    val index = roster.indexOf(playerId.toKotlinUuid()).takeIf { it >= 0 } ?: return null
    return onServer { server ->
        // 名單與座位必須來自同一次開服；已換成另一次開服時不計算。
        val current = AutotestWorldServices.runtime(server)
        if (current !== runtime) return@onServer null
        val seat = current.services.seatingSessionFactory.prepare(tableId, roster)?.requests?.get(index)?.seat ?: return@onServer null
        val player = server.playerList.getPlayer(playerId) ?: return@onServer null
        hypot(player.x - seat.x, player.z - seat.z)
    }
}

/**
 * 這張牌桌座位上的 AI 角色。
 *
 * @property missingAiSeats 沒有角色的 AI 座位，以對局名單中的位置表示。
 * @property charactersAtSeats 坐在這張牌桌任一座位上的 AI 角色數量。
 * @property aiCount 對局中的 AI 人數。
 */
private data class TableCharacters(val missingAiSeats: List<Int>, val charactersAtSeats: Int, val aiCount: Int) {
    /** 每個 AI 座位都有角色，而且沒有多出來的角色。 */
    val isComplete: Boolean get() = missingAiSeats.isEmpty() && charactersAtSeats == aiCount
}

/**
 * 查這張牌桌每個座位上的 AI 角色，只看這張牌桌的座位，不計其他牌桌的角色。步驟生成並參加這場對局的其他模組實體也算。
 *
 * @param tableId 牌桌識別碼。
 * @return 座位上的角色。不在對局中或座位無法解析時為 null。
 */
private suspend fun AutotestContext.tableCharacters(tableId: Uuid): TableCharacters? {
    val runtime = AutotestWorldServices.runtime()
    val game = runtime.services.gameRepository.getGame(tableId) ?: return null
    val roster = game.tableState.players.map { it.id }
    val aiSeats = roster.indices.filter { roster[it] in game.aiPlayerIds }
    return onServer { server ->
        // 名單與座位必須來自同一次開服；已換成另一次開服時不計算。
        val current = AutotestWorldServices.runtime(server)
        if (current !== runtime) return@onServer null
        val session = current.services.seatingSessionFactory.prepare(tableId, roster) ?: return@onServer null
        val seats = session.requests.map { it.seat }
        val bots = session.world.allEntities.filter {
            BuiltInRegistries.ENTITY_TYPE.getKey(it.type) == BOT_ENTITY_ID || (KEEP_ENTITY_TAG in it.tags && MahjongRooms.findMembership(it)?.tableId == tableId)
        }
        fun seatHasBot(index: Int): Boolean = seats.getOrNull(index)?.let { seat -> bots.any { hypot(it.x - seat.x, it.z - seat.z) <= SEAT_TOLERANCE } } == true
        TableCharacters(
            missingAiSeats = aiSeats.filterNot(::seatHasBot),
            charactersAtSeats = bots.count { bot -> seats.any { hypot(bot.x - it.x, bot.z - it.z) <= SEAT_TOLERANCE } },
            aiCount = aiSeats.size,
        )
    }
}

/** 輪到本機玩家動作、其他人都在等的階段。 */
private val LOCAL_TURN_PHASES: Set<TurnPhase> = setOf(TurnPhase.AwaitingAction, TurnPhase.AwaitingDiscard)

/** 回應別人動作的決策。 */
private val REACTION_PHASES: Set<PlayerDecisionPhase> = setOf(PlayerDecisionPhase.DISCARD_REACTION, PlayerDecisionPhase.ROBBING_REACTION)

/** 玩家或 AI 角色與座位中心水平距離的容許值，與正式入座檢查座位位置的容許值相同。 */
private const val SEAT_TOLERANCE = 0.25

/** 本 mod 內建 AI 角色的實體種類。 */
private val BOT_ENTITY_ID = resourceId(MinecraftModMetadata.MOD_ID, "mahjong_bot")
