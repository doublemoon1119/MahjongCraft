@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.metadata.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game.PlayerDecisionHudController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.progression.DebugRoundCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import kotlin.math.hypot
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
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

/** 俯視鏡頭比拍攝位置高多少格。 */
private const val OVERHEAD_HEIGHT = 5.5

/** 俯視鏡頭在拍攝位置北方多遠。 */
private const val OVERHEAD_DISTANCE = 4.0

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
internal suspend fun AutotestContext.waitUntilTableIdle(): Boolean = waitUntil(READY_TIMEOUT) { !isTableBusy() }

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
 * - 上一場對局已經結束、牌桌回到房間時，以 [restart] 再開一場。
 * - 檢查本機玩家在自己的座位上，這張牌桌每個 AI 座位上也都有角色。
 * - 牌局的進展是隨機的，可能很早就有人和牌而結束，因此需要牌局的步驟在開始前先呼叫。
 * - 確認這一場在牌桌上之後，它在取得檢查用的對局或之後的檢查期間結束時，從頭再準備一次，必要時再開一場。
 *   第二次準備時這一場又結束就記錄失敗。
 * - 再開一場後，在時限內一直沒讀到新場時記錄失敗，不再準備。自動測試的新場要經過發牌演出，正常進行不會在第一次讀到前
 *   結束，讀不到通常是開局被拒、延遲或故障。
 *
 * @param restart 牌桌回到房間時要求開下一場，回傳要求本機玩家坐的起家座位，要求失敗時記錄失敗並回傳 null。
 *   之後等新場出現、核對座位與其餘檢查都由這裡進行。等新場出現逾時即失敗，確認新場出現後它才結束時重試一次。
 *   null 時以房主身分讓本機玩家坐到最近一次讀到的座位的下一席，見 [requestNextMatchAtAnotherSeat]。
 * @return 坐在對局中而且對局可以接受操作時為 true。
 */
internal suspend fun AutotestContext.ensureGameRunning(restart: (suspend (tableId: Uuid) -> Int?)? = null): Boolean {
    val tableId = AutotestTable.tableId ?: return false
    return when (prepareGame(tableId, restart)) {
        PreparedGame.READY -> true
        PreparedGame.FAILED -> false
        PreparedGame.ENDED -> check("The next match stays open through its checks", prepareGame(tableId, restart) == PreparedGame.READY)
    }
}

/** [prepareGame] 與 [waitWithinMatch] 的結果。 */
private enum class PreparedGame {
    /** 條件成立。 */
    READY,

    /** 檢查失敗，已記錄。 */
    FAILED,

    /** 等待期間這一場已不在牌桌上，例如結束回到房間。 */
    ENDED,
}

/**
 * 確保牌桌有對局，並檢查本機玩家與 AI 都在座位上。牌桌已回到房間時先以 [restart] 再開一場。
 *
 * @param tableId 牌桌識別碼。
 * @param restart 開下一場的方式，見 [ensureGameRunning]。
 * @return 檢查結果。
 */
private suspend fun AutotestContext.prepareGame(tableId: Uuid, restart: (suspend (tableId: Uuid) -> Int?)?): PreparedGame {
    val settled = waitUntil(READY_TIMEOUT) { isGameReady() || hasReturnedToRoom(tableId) }
    if (!check("The table has a game or a room", settled)) return PreparedGame.FAILED
    // 對局在等待期間仍會繼續進行，是否要再開一場只看伺服器上的牌桌是不是已經回到房間。
    val requestedSeat = if (hasReturnedToRoom(tableId)) {
        (if (restart != null) restart(tableId) else requestNextMatchAtAnotherSeat(tableId)) ?: return PreparedGame.FAILED
    } else {
        null
    }
    if (requestedSeat != null) {
        val opened = waitUntil(READY_TIMEOUT) { AutotestWorldServices.services().gameRepository.getGame(tableId) != null }
        if (!check("A new match starts", opened)) return PreparedGame.FAILED
    }
    val game = AutotestWorldServices.services().gameRepository.getGame(tableId) ?: return PreparedGame.ENDED
    val matchId = game.matchId
    client.player?.let { AutotestTable.rememberSeat(game, it.uuid.toKotlinUuid()) }
    if (requestedSeat != null) {
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val seated = game.tableState.players.firstOrNull { it.id == playerId }?.initialSeatIndex
        if (!check("The new match seats the player at seat $requestedSeat", seated == requestedSeat, "seat $seated")) return PreparedGame.FAILED
    }
    client.setScreen(null)
    val seated = waitWithinMatch(tableId, matchId, SYNC_TIMEOUT) { AutotestTable.isSeated(client) }
    if (seated != PreparedGame.READY) return checkedWait("The player is seated at the table", seated)
    val atSeat = waitWithinMatch(tableId, matchId, SYNC_TIMEOUT) { seatDistance(tableId)?.let { it <= SEAT_TOLERANCE } == true }
    if (atSeat != PreparedGame.READY) return checkedWait("The player is at their seat", atSeat, "distance ${seatDistance(tableId)}")
    val characters = waitWithinMatch(tableId, matchId, SYNC_TIMEOUT) { tableCharacters(tableId)?.isComplete == true }
    if (characters != PreparedGame.READY) return checkedWait("Every AI seat at the table has a character", characters, tableCharacters(tableId).toString())
    // 檢查期間對局會繼續進行，可以接受操作的狀態放在最後確認，緊接著下一個操作。
    val ready = waitWithinMatch(tableId, matchId, READY_TIMEOUT) { isGameReady() }
    if (ready != PreparedGame.READY) return checkedWait("The game can take the next action", ready)
    return PreparedGame.READY
}

/**
 * 在 [matchId] 這一場還在牌桌上時等 [condition] 成立。
 *
 * @param tableId 牌桌識別碼。
 * @param matchId 要等的那一場。
 * @param timeout 最長等待時間。
 * @param condition 要等的條件。
 * @return 條件成立時為 [PreparedGame.READY]，這一場先不在牌桌上時為 [PreparedGame.ENDED]，逾時為 [PreparedGame.FAILED]。
 */
private suspend fun AutotestContext.waitWithinMatch(tableId: Uuid, matchId: Uuid, timeout: Duration, condition: suspend () -> Boolean): PreparedGame {
    suspend fun matchLeft() = AutotestWorldServices.services().gameRepository.getGame(tableId)?.matchId != matchId
    var ended = false
    val done = waitUntil(timeout) {
        ended = matchLeft()
        when {
            ended -> true
            condition() -> {
                // 條件可能跨過暫停點讀取，成立後再確認讀到的仍是同一場。
                ended = matchLeft()
                true
            }
            else -> false
        }
    }
    return when {
        ended -> PreparedGame.ENDED
        done -> PreparedGame.READY
        else -> PreparedGame.FAILED
    }
}

/**
 * 記錄一次沒有成立的等待。這一場已結束時不算失敗，只回傳結果。
 *
 * @param name 檢查名稱。
 * @param result [waitWithinMatch] 的結果，不是 [PreparedGame.READY]。
 * @param detail 失敗時附上的細節。
 * @return [result]。
 */
private fun AutotestContext.checkedWait(name: String, result: PreparedGame, detail: String? = null): PreparedGame {
    if (result == PreparedGame.FAILED) check(name, passed = false, detail = detail)
    return result
}

/**
 * 伺服器上這張牌桌是否已經回到房間。
 *
 * @param tableId 牌桌識別碼。
 * @return 牌桌是房間時為 true。
 */
private suspend fun hasReturnedToRoom(tableId: Uuid): Boolean = AutotestWorldServices.services().roomRepository.getRoom(tableId) != null

/**
 * 以房主身分要求再開一場，指定本機玩家坐到最近一次讀到的起家座位的下一席。
 *
 * - 讀到的座位取自 [AutotestTable.lastSeat]。還沒記下時（例如上一場在第一次讀取前就結束）坐座位 0。
 * - 換座位用來檢查新座位沒有被上一場的 AI 擋住。記下的座位若來自更早的一場，新座位可能剛好就是上一場的座位，
 *   這時只少了這項檢查，其餘檢查不受影響。
 *
 * @param tableId 牌桌識別碼。
 * @return 要求的座位。本機玩家不在房間或指令失敗時記錄失敗並回傳 null。
 */
private suspend fun AutotestContext.requestNextMatchAtAnotherSeat(tableId: Uuid): Int? {
    val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
    val members = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.playerIds
    if (!check("The player is a member of the room", members != null && playerId in members)) return null
    val seat = AutotestTable.lastSeat?.let { (it + 1) % checkNotNull(members).size } ?: 0
    return seat.takeIf { runCheckedCommand("mahjongcraft debug room start $it") }
}

/**
 * 等到伺服器在等本機玩家這一輪的動作（摸牌後或鳴牌後出牌），而且對局可以接受操作，見 [isGameReady]。
 *
 * - 這時沒有其他玩家在決定要不要回應、沒有開著的規則選擇，對局在本機玩家動作或計時用完之前不會往前。
 * - 適合在強制結束本局之前呼叫：強制結束只在穩定的摸打階段接受。
 * - 等待期間這一場結束或離開牌桌時直接記錄失敗；指定 [sameRoundAs] 時，換到別場或下一局也直接記錄失敗。
 *
 * @param sameRoundAs 要等的那一局的對局；null 時不限哪一局。
 * @return 時限內輪到本機玩家動作時為 true。
 */
internal suspend fun AutotestContext.waitForLocalTurn(sameRoundAs: Game? = null): Boolean {
    val tableId = AutotestTable.tableId ?: return false
    val playerId = checkNotNull(client.player) { "No player to wait for" }.uuid.toKotlinUuid()
    var detail = "No game at the table"
    var reached = false
    val settled = waitUntil(READY_TIMEOUT) {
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
        reached || game == null || game.isMatchOver || otherRound
    }
    return check("The local player is to act in a quiet hand", settled && reached, detail)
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
    val answered = waitUntil(SYNC_TIMEOUT) { feedback.answered }
    val replies = (feedback.successes + feedback.failures).joinToString().ifEmpty { "No reply within $SYNC_TIMEOUT" }
    return check("The round ends by command", answered && feedback.succeeded && feedback.successes == listOf(DebugRoundCommand.ROUND_ENDED_MESSAGE), replies)
}

/**
 * 中止 [venueId] 上的對局，等場地回到房間。
 *
 * - 中止以讀到的對局為依據，對局在讀取後又有更新時不會被採用，這時重讀再試，最多 [ABORT_ATTEMPTS] 次。
 * - 對局可能剛好自己結束：中止不被採用，改等它照一般流程回房。一般回房要先播完整場結算，所以等待上限是
 *   [NATURAL_RETURN_TIMEOUT]；中止被採用時是 [SYNC_TIMEOUT]。最後以場地是否回到房間為準。
 *
 * - 指定 [ownedMatchIds] 時只中止其中的場次：讀到的對局是別場時不中止，回傳 false。中止以讀到的對局為依據，讀取與中止之間
 *   換場時中止不被採用，重讀後同樣只中止其中的場次。
 *
 * @param venueId 場地識別碼。
 * @param reasonId 中止原因。
 * @param diagnostic 中止的診斷說明。
 * @param ownedMatchIds 只中止這些場次。null 時中止讀到的任何一場。
 * @return 場地在時限內是房間時為 true。場地是別場時為 false。
 */
internal suspend fun AutotestContext.endMatchAt(venueId: Uuid, reasonId: String, diagnostic: String, ownedMatchIds: Set<Uuid>? = null): Boolean {
    var aborted = false
    for (attempt in 1..ABORT_ATTEMPTS) {
        val game = AutotestWorldServices.services().gameRepository.getGame(venueId) ?: break
        if (ownedMatchIds != null && game.matchId !in ownedMatchIds) return false
        aborted = AutotestWorldServices.debug().gameAbort.abort(expectedGame = game, reasonId = reasonId, diagnostic = diagnostic)
        if (aborted) break
    }
    val timeout = if (aborted) SYNC_TIMEOUT else NATURAL_RETURN_TIMEOUT
    return waitUntil(timeout) { AutotestWorldServices.services().roomRepository.getRoom(venueId) != null }
}

/**
 * 以房主身分把房間改成 [config]，等伺服器套用。
 *
 * @param tableId 牌桌識別碼。
 * @param config 新的設定。
 * @param name 檢查名稱。
 * @return 房間已套用時為 true。逾時時已記錄失敗。
 */
internal suspend fun AutotestContext.applyRoomSettings(tableId: Uuid, config: GameConfig, name: String): Boolean {
    val playerId = checkNotNull(client.player).uuid
    onServer { server -> AutotestWorldServices.services(server).roomService.updateConfig(checkNotNull(server.playerList.getPlayer(playerId)), config) }
    val applied = waitUntil(SYNC_TIMEOUT) { AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig == config }
    return check(name, applied)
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
 * 查這張牌桌每個座位上的 AI 角色，只看這張牌桌的座位，不計其他牌桌的角色。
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
        val bots = session.world.allEntities.filter { BuiltInRegistries.ENTITY_TYPE.getKey(it.type) == BOT_ENTITY_ID }
        fun seatHasBot(index: Int): Boolean = seats.getOrNull(index)?.let { seat -> bots.any { hypot(it.x - seat.x, it.z - seat.z) <= SEAT_TOLERANCE } } == true
        TableCharacters(
            missingAiSeats = aiSeats.filterNot(::seatHasBot),
            charactersAtSeats = bots.count { bot -> seats.any { hypot(bot.x - it.x, bot.z - it.z) <= SEAT_TOLERANCE } },
            aiCount = aiSeats.size,
        )
    }
}

/** 等牌桌演出結束、換局或再開一場的最長時間。 */
private val READY_TIMEOUT = 2.minutes

/** [endMatchAt] 中止對局最多嘗試幾次。 */
private const val ABORT_ATTEMPTS = 3

/** 等用戶端收到伺服器狀態的最長時間。 */
private val SYNC_TIMEOUT = 10.seconds

/** 輪到本機玩家動作、其他人都在等的階段。 */
private val LOCAL_TURN_PHASES: Set<TurnPhase> = setOf(TurnPhase.AwaitingAction, TurnPhase.AwaitingDiscard)

/** 對局自己結束時，等它播完整場結算、照一般流程回房的上限。 */
private val NATURAL_RETURN_TIMEOUT = 1.minutes

/** 玩家或 AI 角色與座位中心水平距離的容許值，與正式入座檢查座位位置的容許值相同。 */
private const val SEAT_TOLERANCE = 0.25

/** 本 mod 內建 AI 角色的實體種類。 */
private val BOT_ENTITY_ID = resourceId(MinecraftModMetadata.MOD_ID, "mahjong_bot")
