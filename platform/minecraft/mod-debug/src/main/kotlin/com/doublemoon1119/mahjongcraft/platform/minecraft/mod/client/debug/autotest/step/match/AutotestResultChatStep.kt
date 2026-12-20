package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableController
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestClientResultLog
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.markerReceipt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.withMatchAcceleration
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitMatchReturn
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitWhileMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.isGameReady
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.startAutomaticOneHandMatch
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.tableScreenshots
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.ManagedTileEntityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugTablePresentationGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.result.DebugResultMarkerScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.result.DebugResultMarkerTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.room.DebugRoomCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.server.MinecraftServer
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

/**
 * 打完一場一局戰，檢查客戶端實際收到結果並印出聊天：每一局的結算各一則，終局一則，終局排在最後。
 *
 * - 中止牌桌上的對局，把房間改成一局戰再開一場，本機玩家開啟自動操作，不需要任何輸入就打到終局。從開這一場到牌桌回到房間
 *   可以加速，見 [withMatchAcceleration]；之後的檢查都以原速進行。
 * - 一局戰可能因連莊或流局重來打不只一局，結算的則數以伺服器上這一場開過的局數為準。
 * - 這一場打完之後，在回到房間之前由回房等待點停住，讀取結束的對局之後才放行；不然回房可能在兩次讀取之間完成，對局已經不在。
 * - 截圖兩組：開局之後、開啟自動操作之前拍「打牌中」；終局停在回房等待點時拍「局終」。原速與加速拍的張數相同。
 *   每組都先等用戶端顯示這一場的牌，而且桌旁沒有其他場的牌。
 * - 終局訊息列出的名次與分數和伺服器固定的終局結果相同，本機玩家的名字在其中。
 * - 終局之後牌桌自行回到房間。一回到房間就關上牌桌的呈現等待點、以同樣的座位開下一場，新場的座位工作停在等待點時：
 *   - 伺服器與客戶端都已沒有剛結束那一場的牌。
 *   - 在桌上擺一張屬於剛結束那一場的牌，代表清理沒趕上而留下的牌；新場仍在等待點時它就自己移除。
 *   - 伺服器至少再跑兩個 tick（重試待送的結果），之後才送出的聊天到達時，聊天中的結果則數不變，沒有重印。
 *   - 之後打開等待點，停住的那一場照常開局到可以操作，本機玩家坐在同樣的座位，牌桌呈現那一場。
 * - 步驟結束時（包括檢查失敗而提早結束時）中止牌桌上的對局，讓共用牌桌回到房間，並還原房間原本的設定。程式例外中斷時不做這個收尾。
 */
internal object AutotestResultChatStep : AutotestStep {
    override val id: String = "result-chat"

    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.SELF

    /** 這次執行的標記識別，區分不同執行送出的結果標記。 */
    private val runId = Uuid.random().toString()

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("The table is set up", tableId != null)) return
        checkNotNull(tableId)
        if (!context.check("The table is a room before the step", context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table for a one-hand match"))) return
        val original = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig
        if (!context.check("The room has settings", original != null)) return
        checkNotNull(original)
        val server = context.client.singleplayerServer
        if (!context.check("An integrated server runs the table", server != null)) return
        val played = context.withMatchAcceleration(checkNotNull(server), tableId) {
            val played = context.playOneHandMatch(tableId, original) ?: return@withMatchAcceleration null
            played.takeIf { context.awaitMatchReturn(tableId, played.ended.matchId) }
        }
        if (played != null) context.checkImmediateRematch(tableId, played.first)
        val inRoom = context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the result chat step")
        if (!context.check("The table is a room at the end of the step", inRoom)) return
        if (AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig != original) {
            context.applyRoomSettings(tableId, original, "The room uses its original settings")
        }
    }

    /**
     * 把房間改成一局戰，開一場自動打到終局，檢查結果聊天。
     *
     * @param tableId 牌桌識別碼。
     * @param original 房間原本的設定。
     * @return 打完的這一場與終局印出時聊天中的結果則數。沒有打到終局印出結果時為 `null`。
     */
    private suspend fun AutotestContext.playOneHandMatch(tableId: Uuid, original: GameConfig): PlayedMatch? {
        // 開局到可以操作之前，這一場的第一局不會結算，所以清掉聊天之後記到的結果都屬於這一場。
        val returnGate = AutotestWorldServices.debug().returnGate
        returnGate.arm(tableId)
        val game = try {
            val started = startAutomaticOneHandMatch(tableId, original, beforeAutomaticPlay = { beforeAutomaticPlay(tableId, it.matchId) }) ?: return null
            val held = awaitWhileMatchAt("The one-hand match plays to its end and waits before returning to the room", tableId, started.matchId) {
                returnGate.heldMatch(tableId) == started.matchId
            }
            if (!held) return null
            val ended = AutotestWorldServices.services().gameRepository.getGame(tableId)?.takeIf { it.matchId == started.matchId && it.isMatchOver }
            if (!check("The ended match is still at the table", ended != null)) return null
            matchScreenshots(tableId, started.matchId, "round-over")
            // 等這一場的終局送出必須在放行之前：放行之後牌桌回到房間，標記的範圍就不再成立。
            if (!awaitMatchResultSent(tableId, checkNotNull(ended))) return null
            ended
        } finally {
            returnGate.release(tableId)
        }
        val result = game.matchResult
        if (!check("The ended match has a fixed result", result != null)) return null
        // 同一條連線依序送達，收到標記時終局（如果送出了）已經印在聊天中。
        val printed = AutotestRuntime.peekChat().any { it.hasKey(MinecraftMessageKeys.RANKING_LINE) }
        if (!check("The match result is printed in chat", printed)) return null

        val results = resultMessages()
        val rounds = results.count { it.hasKey(MinecraftMessageKeys.ROUND_RESULT_PLAYER_LINE) }
        val matches = results.filter { it.hasKey(MinecraftMessageKeys.RANKING_LINE) }
        check("Every hand of the match prints one round result", rounds == game.tableState.roundSerial + 1, "printed $rounds, hands ${game.tableState.roundSerial + 1}")
        check("The match result prints once", matches.size == 1, "printed ${matches.size}")
        check("The match result is the last result printed", results.lastOrNull()?.hasKey(MinecraftMessageKeys.RANKING_LINE) == true)
        val lines = matches.first().arguments(MinecraftMessageKeys.RANKING_LINE)
        val expected = checkNotNull(result).players.sortedBy { it.rank }.map { listOf(it.rank.toString(), it.finalScore.toString()) }
        check("The match result lists the server's ranks and scores", lines.map { listOf(it[0], it[2]) } == expected, "printed $lines, expected $expected")
        val playerName = checkNotNull(client.player).gameProfile.name
        check("The match result names the local player", lines.any { it[1] == playerName }, "printed $lines")
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        check("The local player is in the match result", result.players.any { it.playerId == playerId })
        return PlayedMatch(ended = game, printed = results.size)
    }

    /**
     * 開啟自動操作之前：清掉聊天，再拍「打牌中」。
     *
     * @param tableId 牌桌識別碼。
     * @param matchId 開出的這一場。
     */
    private suspend fun AutotestContext.beforeAutomaticPlay(tableId: Uuid, matchId: Uuid) {
        AutotestRuntime.clearChat()
        matchScreenshots(tableId, matchId, "playing")
    }

    /**
     * 等用戶端顯示 [matchId] 這一場的牌、桌旁沒有其他場的牌，再拍牌桌的截圖；等不到時不拍。
     *
     * @param tableId 牌桌識別碼。
     * @param matchId 要拍的那一場。
     * @param name 截圖名稱。
     */
    private suspend fun AutotestContext.matchScreenshots(tableId: Uuid, matchId: Uuid, name: String) {
        val shown = awaitWhileMatchAt("The client shows only this match's tiles before $name", tableId, matchId) {
            tilesOnClient(tableId) { it == matchId } > 0 && tilesOnClient(tableId) { it != matchId } == 0
        }
        if (shown) tableScreenshots(name)
    }

    /**
     * 打完的一場。
     *
     * @property ended 終局時讀到的對局。
     * @property printed 終局印出時聊天中的結果則數。
     */
    private data class PlayedMatch(val ended: Game, val printed: Int)

    /**
     * 牌桌剛回到房間時立刻開下一場。新場的呈現停在等待點時，檢查剛結束那一場的牌已經離開桌子、留下的舊場牌會自己移除，
     * 結果沒有重印；之後放行新場，確認它照常開局。
     *
     * @param tableId 牌桌識別碼。
     * @param played 剛打完的那一場。
     */
    private suspend fun AutotestContext.checkImmediateRematch(tableId: Uuid, played: PlayedMatch) {
        val ended = played.ended
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val seat = ended.tableState.players.firstOrNull { it.id == playerId }?.initialSeatIndex
        if (!check("The player sits in the ended match", seat != null)) return
        val gate = AutotestWorldServices.debug().presentationGate
        gate.close(tableId)
        val nextMatchId = try {
            heldRematch(tableId, played, gate, checkNotNull(seat)) ?: return
        } finally {
            gate.open(tableId)
        }
        if (!awaitWhileMatchAt("The next match opens and can take the next action", tableId, nextMatchId) { isGameReady() }) return
        val next = AutotestWorldServices.services().gameRepository.getGame(tableId)
        check("The match that opens is the one that waited at the gate", next?.matchId == nextMatchId, "current ${next?.matchId}")
        val nextSeat = next?.tableState?.players?.firstOrNull { it.id == playerId }?.initialSeatIndex
        check("The next match seats the player at seat $seat, as in the ended match", nextSeat == seat, "seat $nextSeat")
        val presented = onServer { server -> presentedMatchId(server, tableId) }
        check("The table presents the next match after its opening", presented == nextMatchId, "presented $presented")
    }

    /**
     * 在關上的等待點後面開下一場，並在它停住時做檢查。
     *
     * @param tableId 牌桌識別碼。
     * @param played 剛打完的那一場。
     * @param gate 已關上這張牌桌的等待點。
     * @param seat 本機玩家要坐的座位。
     * @return 停在等待點的下一場。檢查失敗時為 null。
     */
    private suspend fun AutotestContext.heldRematch(tableId: Uuid, played: PlayedMatch, gate: DebugTablePresentationGate, seat: Int): Uuid? {
        val ended = played.ended
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val room = AutotestWorldServices.services().roomRepository.getRoom(tableId)
        if (!check("The table is a room before the next match", room != null) || room == null) return null
        val nextMatchId = Uuid.random()
        val started = onServer { server ->
            server.playerList.getPlayer(playerId.toJavaUuid())?.let { player ->
                AutotestWorldServices.services(server).roomService.start(
                    player = player,
                    seatOrder = DebugRoomCommand.seatOrder(room.playerIds, playerId, seat),
                    matchId = nextMatchId,
                    expectedRoom = room,
                )
            }
        }
        if (!check("The next match start is queued", started != null) || started == null) return null
        // 開局的工作結束而牌桌上不是這一場時，開局被拒或失敗，座位工作不會再來。
        awaitCheck("The seats of the next match wait at the gate", "the next match's seats at the gate") {
            val current = AutotestWorldServices.services().authoritativeStore.state.value.games[tableId]?.matchId
            when {
                gate.held(tableId).any { it.matchId == nextMatchId && it.operation == SEAT_OPERATION } -> AutotestWaitOutcome.Ready(Unit)
                started.isCompleted && current != nextMatchId -> AutotestWaitOutcome.Failed("The start ended with match $current at the table")
                else -> AutotestWaitOutcome.Pending("Held ${gate.held(tableId)}, current $current")
            }
        } ?: return null
        if (!checkWaiting(tableId, gate, nextMatchId, "after it starts")) return null
        if (!checkNoReprint(played.printed)) return null
        val serverLeft = onServer { server -> endedTilesOnServer(server, tableId, ended.matchId) }
        check("The server has no tiles of the ended match while the next match waits", serverLeft == 0, "left $serverLeft")
        val clientLoaded = client.level != null && client.level?.isLoaded(AutotestTable.POSITION) == true
        check("The client has the table loaded", clientLoaded)
        if (clientLoaded) {
            awaitWhileMatchAt("The client no longer shows the ended match's tiles", tableId, nextMatchId) { endedTilesOnClient(tableId, ended.matchId) == 0 }
        }
        val leftover = onServer { server ->
            val level = server.overworld()
            val center = Vec3.atCenterOf(AutotestTable.POSITION)
            ManagedTileEntityIds.create(ModEntities.mahjongTile, level, tableId, ended.matchId, Uuid.random(), TableTileLayoutProfile.STANDARD.tileScale).also { it.moveTo(center.x, center.y + 1.0, center.z, 0f, 0f) }.takeIf { level.addFreshEntity(it) }
        }
        if (!check("A leftover tile of the ended match is placed on the table", leftover != null)) return null
        val removed = awaitWhileMatchAt("The leftover tile of the ended match removes itself while the next match waits", tableId, nextMatchId) {
            onServer { _ -> checkNotNull(leftover).isRemoved }
        }
        if (!removed) onServer { _ -> checkNotNull(leftover).discard() }
        return nextMatchId.takeIf { checkWaiting(tableId, gate, it, "after the leftover tile is checked") }
    }

    /**
     * 檢查下一場仍停在等待點，而且它就是權威狀態中牌桌目前的那一場。
     *
     * @param tableId 牌桌識別碼。
     * @param gate 已關上這張牌桌的等待點。
     * @param matchId 停在等待點的下一場。
     * @param moment 檢查時機，用於檢查名稱。
     * @return 通過時為 true。
     */
    private suspend fun AutotestContext.checkWaiting(tableId: Uuid, gate: DebugTablePresentationGate, matchId: Uuid, moment: String): Boolean {
        val waiting = gate.held(tableId).any { it.matchId == matchId && it.operation == SEAT_OPERATION }
        val current = AutotestWorldServices.services().gameRepository.getGame(tableId)?.matchId
        return check("The next match waits at the gate and is the table's current match $moment", waiting && current == matchId, "waiting $waiting, current $current")
    }

    /**
     * 伺服器上牌桌目前呈現的場次。
     *
     * @param server 伺服器。
     * @param tableId 牌桌識別碼。
     * @return 呈現的場次。找不到這張牌桌時為 null。
     */
    private fun presentedMatchId(server: MinecraftServer, tableId: Uuid): Uuid? = (server.overworld().getBlockEntity(AutotestTable.POSITION) as? MahjongTableController)?.mahjongTableState?.takeIf { it.tableId == tableId }?.presentedMatchId

    /**
     * 伺服器上桌旁屬於 [matchId] 這一場的牌數。
     *
     * @param server 伺服器。
     * @param tableId 牌桌識別碼。
     * @param matchId 場次。
     * @return 牌數。
     */
    private fun endedTilesOnServer(server: MinecraftServer, tableId: Uuid, matchId: Uuid): Int = server.overworld()
        .getEntitiesOfClass(MahjongTileEntity::class.java, AABB(AutotestTable.POSITION).inflate(TILE_SEARCH_RADIUS)) { tile ->
            !tile.isRemoved && tile.managedTableId == tableId && tile.managedMatchId == matchId
        }
        .size

    /**
     * 客戶端載入的牌中屬於 [matchId] 這一場的牌數。
     *
     * @param tableId 牌桌識別碼。
     * @param matchId 場次。
     * @return 牌數。
     */
    private fun AutotestContext.endedTilesOnClient(tableId: Uuid, matchId: Uuid): Int = tilesOnClient(tableId) { it == matchId }

    /**
     * 請伺服器在這一場的終局交付排出之後送出標記，等客戶端收到。這一場必須仍停在回房等待點。
     *
     * - 交付回報這條連線已越過終局時伺服器送出標記，包括這條連線沒有收件資格的時候，那時之後的「印出終局」檢查失敗。
     * - 牌桌換成別的對局、連線換掉、交付不再認得這一場或一直送不出時，伺服器以例外結束標記，記為失敗。
     *
     * @param tableId 牌桌識別碼。
     * @param ended 停在回房等待點、已結束的這一場。
     * @return 客戶端收到標記時為 true。失敗已記錄。
     */
    private suspend fun AutotestContext.awaitMatchResultSent(tableId: Uuid, ended: Game): Boolean {
        val debug = AutotestWorldServices.debug()
        val store = AutotestWorldServices.services().authoritativeStore
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val clientConnection = client.connection
        val cursor = AutotestClientResultLog.startRecording()
        try {
            val request = onServer { _ ->
                val loadGeneration = store.published.value.loadGeneration
                val source = debug.tableStateDelivery.capture(tableId)
                val connection = debug.resultMarkers.connectionOf(playerId)
                if (source == null || connection == null) {
                    null
                } else {
                    val scope = DebugResultMarkerScope(
                        venueId = tableId,
                        loadGeneration = loadGeneration,
                        matchId = ended.matchId,
                        openingGeneration = ended.openingGeneration,
                        allowedRoundSerials = setOf(ended.tableState.roundSerial),
                        source = source,
                    )
                    debug.resultMarkers.request(runId, connection, scope, DebugResultMarkerTarget.MatchFinal(ResultMatchKey(loadGeneration, ended.matchId)))
                }
            }
            if (!check("The server can mark the match result delivery", request != null, "no table source or player connection") || request == null) return false
            try {
                val sent = when (val outcome = awaitDeferred("the match result marker on the server", request.result)) {
                    is AutotestWaitResult.Ready -> outcome.value
                    is AutotestWaitResult.Failed -> return check("The server sends the marker after the match result", passed = false, detail = outcome.reason)
                }
                return awaitCheck("The client receives the marker after the match result", "the match result marker on the client") {
                    if (client.connection !== clientConnection) {
                        AutotestWaitOutcome.Failed("The client connection changed")
                    } else {
                        markerReceipt(AutotestClientResultLog.eventsSince(cursor), sent, clientConnection)
                    }
                } != null
            } finally {
                debug.resultMarkers.cancel(request)
            }
        } finally {
            AutotestClientResultLog.stopRecording()
        }
    }

    /**
     * 客戶端載入的這張牌桌的牌中，場次符合 [match] 的牌數。
     *
     * @param tableId 牌桌識別碼。
     * @param match 場次的條件。
     * @return 牌數。
     */
    private fun AutotestContext.tilesOnClient(tableId: Uuid, match: (Uuid?) -> Boolean): Int = client.level?.entitiesForRendering()
        ?.count { it is MahjongTileEntity && !it.isRemoved && it.managedTableId == tableId && match(it.managedMatchId) }
        ?: 0

    /**
     * 牌桌回到房間之後，等伺服器重試過待送的結果並送到客戶端，再確認結果沒有重印。
     *
     * @param printed 終局印出時聊天中的結果則數。
     * @return 沒有重印時為 true。
     */
    private suspend fun AutotestContext.checkNoReprint(printed: Int): Boolean {
        val start = onServer { it.tickCount }
        val ticked = waitUntil { onServer { it.tickCount } >= start + RETRY_TICKS }
        if (!check("The server retries pending results after the room returns", ticked)) return false
        // 同一條連線依序送達：標記訊息出現時，之前排出的結果都已處理完。
        val marker = "Autotest result chat marker ${Uuid.random()}"
        val playerId = checkNotNull(client.player).uuid
        val sent = onServer { server -> server.playerList.getPlayer(playerId)?.sendSystemMessage(Component.literal(marker)) != null }
        if (!check("The server sends the chat marker to the player", sent)) return false
        val arrived = waitUntil { AutotestRuntime.peekChat().any { it.string == marker } }
        if (!check("Results sent before the marker reach the client", arrived)) return false
        val after = resultMessages().size
        return check("No result is printed again after the table returns to the room", after == printed, "printed $printed, now $after")
    }

    /**
     * 聊天中的局結算與終局訊息，依收到順序。
     *
     * @return 結果訊息。
     */
    private fun resultMessages(): List<Component> = AutotestRuntime.peekChat().filter { it.hasKey(MinecraftMessageKeys.ROUND_RESULT_PLAYER_LINE) || it.hasKey(MinecraftMessageKeys.RANKING_LINE) }

    /**
     * 這則訊息或其中任何部分是否使用 [key] 翻譯。
     *
     * @param key 翻譯鍵。
     * @return 使用時為 true。
     */
    private fun Component.hasKey(key: String): Boolean = parts().any { (it.contents as? TranslatableContents)?.key == key }

    /**
     * 訊息中每個以 [key] 翻譯的部分的參數文字，依出現順序。
     *
     * @param key 翻譯鍵。
     * @return 每個部分的參數文字。
     */
    private fun Component.arguments(key: String): List<List<String>> = parts()
        .mapNotNull { (it.contents as? TranslatableContents)?.takeIf { contents -> contents.key == key } }
        .map { contents -> contents.args.map { argument -> (argument as? Component)?.string ?: argument.toString() } }
        .toList()

    /**
     * 訊息顯示的部分，再接上滑鼠移上去時顯示的說明文字的部分。
     *
     * - 同一段說明掛在好幾個部分上（例如「[詳細]」的括號與文字）時只算一次。
     *
     * @return 全部部分。
     */
    private fun Component.parts(): Sequence<Component> {
        val shown = shownParts().toList()
        val hovers = shown.mapNotNull { it.style.hoverEvent?.getValue(HoverEvent.Action.SHOW_TEXT) }.distinct()
        return shown.asSequence() + hovers.asSequence().flatMap { it.shownParts() }
    }

    /**
     * 訊息本身、後接的部分與翻譯參數中的訊息，依出現順序。
     *
     * @return 顯示的部分。
     */
    private fun Component.shownParts(): Sequence<Component> = sequence {
        yield(this@shownParts)
        (contents as? TranslatableContents)?.args?.forEach { argument -> if (argument is Component) yieldAll(argument.shownParts()) }
        siblings.forEach { yieldAll(it.shownParts()) }
    }

    /** 這一步中止對局時使用的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_result_chat"

    /** 新場座位工作在等待點上的操作名稱，是開局的第一個項目。 */
    private const val SEAT_OPERATION = "publishGameStarted"

    /** 在桌旁找牌的範圍。 */
    private const val TILE_SEARCH_RADIUS = 16.0

    /** 回房之後等伺服器跑過的 tick 數，期間會重試待送的結果。 */
    private const val RETRY_TICKS = 2
}
