package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlStateStore
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInAutomaticControlIds
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.observeWhen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestDecision
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentPrompt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.dispatchAsLocalPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.offeredActions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.submit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.tableScreenshots
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitForAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilTableIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.stopWatchingTableTicks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.tableRecordingAfterNow
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.watchTableTicks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationEffectEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugTileKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.findManagedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.MahjongTileMotionTimings
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 四川麻將和牌後本局繼續時，和牌張的去向、贏家的手牌在桌上的樣子與之後的行為。本人當莊家，載入後直接自摸，或讓別家和本人的牌。
 *
 * - 自摸、榮和與搶槓的和牌張都在和牌演出結束之後，才正面朝上移到贏家面前；兩家和同一張牌時放在第一位贏家面前。
 * - 搶槓的和牌張一直留在槓的副露，直接從那裡移到贏家面前，不回到摸牌位。
 * - 血戰到底：手牌先翻開，等和牌張落定才照攤開的順序蓋起來，由伺服器每刻的紀錄確認。蓋好之後，其他玩家繼續打牌，這些牌不再移動、轉向或換姿態。
 * - 血流成河而且不能自由換牌：手牌一直立著。輪到本人時剛摸到的牌自動打出，不出現操作提示，立著的牌不變也不翻開。
 * - 每種都開一局再載入場景，結束時中止對局讓牌桌回到房間。
 */
internal object AutotestSichuanContinuingWinStep : AutotestStep {
    override val id: String = "sichuan-continuing-win"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("The table is set up", tableId != null)) return
        checkNotNull(tableId)
        try {
            watchTableTicks(tableId)
            val battle = context.selfDraw(tableId, "blood battle", BLOOD_BATTLE_SCENARIO_ID) ?: return
            if (!context.checkLaidDownHandStaysPut(battle)) return
            if (!context.check("The blood battle match ends", context.endMatch(tableId))) return
            val flow = context.selfDraw(tableId, "blood flow", BLOOD_FLOW_SCENARIO_ID) ?: return
            if (!context.checkStandingHandIsLocked(flow)) return
            if (!context.check("The blood flow match ends", context.endMatch(tableId))) return
            if (!context.checkClaimedWin(tableId, "robbed kan", BLOOD_FLOW_CLAIMED_SCENARIO_ID, robsKan = true)) return
            if (!context.check("The robbed kan match ends", context.endMatch(tableId))) return
            context.checkClaimedWin(tableId, "discard win", BLOOD_BATTLE_CLAIMED_SCENARIO_ID, robsKan = false)
        } finally {
            withContext(NonCancellable) {
                stopWatchingTableTicks(tableId)
                context.check("The table is a room at the end of the step", context.endMatch(tableId))
            }
        }
    }

    /**
     * 開一局、載入場景並自摸。
     *
     * @param tableId 牌桌。
     * @param name 檢查名稱裡的稱呼。
     * @param scenarioId 場景。
     * @return 自摸後的贏家。任一步失敗時為 null。
     */
    private suspend fun AutotestContext.selfDraw(tableId: Uuid, name: String, scenarioId: String): Winner? {
        if (!loadScenario(name, scenarioId)) return null
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val game = AutotestWorldServices.services().gameRepository.getGame(tableId)
        val hand = game?.playerOf(playerId)?.hand
        if (!check("The $name winner holds a hand and a drawn tile", hand?.lastDrawn != null) || game == null || hand == null) return null
        val tsumo = waitForAction(BuiltInGameActionIds.TSUMO)
        if (!check("Tsumo is offered in $name", tsumo != null, offeredActions()) || tsumo == null) return null
        if (!check("Tsumo is accepted in $name", submit(tsumo))) return null
        val wonTile = WonTile(
            tableId = tableId,
            matchId = game.matchId,
            roundSerial = game.tableState.roundSerial,
            tileId = checkNotNull(hand.lastDrawn).id,
            holderId = playerId,
        )
        if (!checkWonTileSetAside(name, wonTile)) return null
        return Winner(
            tableId = tableId,
            matchId = game.matchId,
            roundSerial = game.tableState.roundSerial,
            playerId = playerId,
            handTileIds = hand.tiles.map { it.id },
            wonTileId = wonTile.tileId,
            tsumoDecisionKey = tsumo.prompt.decisionKey,
        )
    }

    /**
     * 開一局並載入場景，等載入的演出播完。
     *
     * @param name 檢查名稱裡的稱呼。
     * @param scenarioId 場景。
     * @return 都成功時為 true。
     */
    private suspend fun AutotestContext.loadScenario(name: String, scenarioId: String): Boolean {
        if (!check("A game is ready before the $name win", ensureGameRunning())) return false
        val feedback = runCommand("mahjongcraft debug scenario load $scenarioId")
        // 指令只排程載入，結果之後才以回饋送回。
        val answered = waitUntil { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result" }
        return check("The $name scenario loads", answered && feedback.succeeded, detail) &&
            check("The $name scenario presentation finishes", waitUntilTableIdle())
    }

    /**
     * 載入場景後打出或加槓剛摸到的牌，讓下家與對家一起和這張牌；確認演出收尾之後，牌移到下家面前。
     *
     * 特效播放途中與移牌之後各截兩張圖。
     *
     * @param tableId 牌桌。
     * @param name 檢查名稱裡的稱呼。
     * @param scenarioId 場景。
     * @param robsKan 是否加槓讓兩家搶槓；否則直接打出。
     * @return 檢查都通過時為 true。
     */
    private suspend fun AutotestContext.checkClaimedWin(tableId: Uuid, name: String, scenarioId: String, robsKan: Boolean): Boolean {
        if (!loadScenario(name, scenarioId)) return false
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val game = AutotestWorldServices.services().gameRepository.getGame(tableId)
        val drawn = game?.playerOf(playerId)?.hand?.lastDrawn
        if (!check("The $name player holds a drawn tile", drawn != null) || game == null || drawn == null) return false
        val players = game.tableState.players
        val firstWinnerId = players[(players.indexOfFirst { it.id == playerId } + 1) % players.size].id
        val wonTile = WonTile(tableId, game.matchId, game.tableState.roundSerial, drawn.id, firstWinnerId)
        val kan = waitForAction(BuiltInGameActionIds.KAN_ADDED)
        if (!check("The added kan is offered in $name", kan != null, offeredActions()) || kan == null) return false
        var effectSeenAt: Long? = null
        val effectShown = observeWhen(
            subject = "the win effect of the $name",
            // 沒有人和牌、對局往下走時也停下，由之後的檢查說明原因。
            condition = { server ->
                val now = server.overworld().gameTime
                if (effectSeenAt == null && server.overworld().allEntities.any { it is WinCelebrationEffectEntity }) effectSeenAt = now
                effectSeenAt?.let { now >= it + EFFECT_SCREENSHOT_TICKS } == true || sampleWonTile(server, wonTile)?.passedWithoutWin != false
            },
            trigger = {
                val accepted = if (robsKan) submit(kan) else discardInsteadOf(kan, tableId, playerId, drawn.id)
                check("The tile is played in $name", accepted)
            },
            observe = {
                tableScreenshots("sichuan-${name.replace(' ', '-')}-effect")
                true
            },
        )
        if (!effectShown) return false
        if (!checkWonTileSetAside(name, wonTile)) return false
        if (robsKan && !checkRobbedTileStayedInMeld(wonTile)) return false
        tableScreenshots("sichuan-${name.replace(' ', '-')}-set-aside")
        return true
    }

    /**
     * 不採用等到的加槓，改打出指定的牌，並關掉加槓提示擋住的逾時。
     *
     * @param kan 等到的加槓。
     * @param tableId 牌桌。
     * @param playerId 本機玩家。
     * @param tileId 要打出的牌。
     * @return 伺服器採用時為 true。
     */
    private suspend fun AutotestContext.discardInsteadOf(kan: AutotestDecision, tableId: Uuid, playerId: Uuid, tileId: Uuid): Boolean = try {
        dispatchAsLocalPlayer(tableId, playerId, GameCommand.Discard(tileId)).accepted
    } finally {
        kan.timeoutHold.close()
        decisionTimeoutHolds -= kan.timeoutHold
    }

    /**
     * 等和牌張正面朝上停在贏家面前。演出收尾之前就移走、放到別人面前或沒有人和牌時失敗。
     *
     * @param name 檢查名稱裡的稱呼。
     * @param wonTile 和牌張與預期的贏家。
     * @return 檢查通過時為 true。
     */
    private suspend fun AutotestContext.checkWonTileSetAside(name: String, wonTile: WonTile): Boolean {
        val result = awaitServerOutcome(
            operation = "The won tile of the $name moves in front of the winner",
            sample = { server -> sampleWonTile(server, wonTile) },
            evaluate = { sample ->
                when {
                    sample == null -> AutotestWaitOutcome.Failed("The round or the won tile is gone")
                    sample.passedWithoutWin -> AutotestWaitOutcome.Failed("Play went on without a win")
                    sample.holderIds.isEmpty() -> AutotestWaitOutcome.Pending("Not set aside yet, win settled ${sample.winSettled}")
                    sample.holderIds != listOf(wonTile.holderId) -> AutotestWaitOutcome.Failed("Set aside by ${sample.holderIds}, expected ${wonTile.holderId}")
                    !sample.winSettled -> AutotestWaitOutcome.Failed("The tile moved before the win effects had settled")
                    sample.tile.pose == MahjongTilePose.FACE_UP && !sample.tile.animating && sample.tile.position != sample.initialPosition -> AutotestWaitOutcome.Ready(Unit)
                    else -> AutotestWaitOutcome.Pending("${sample.tile}")
                }
            },
        )
        return check(
            name = "The won tile of the $name lies face up in front of the first winner after the win effects",
            passed = result is AutotestWaitResult.Ready,
            detail = (result as? AutotestWaitResult.Failed)?.reason,
        )
    }

    /**
     * 確認被搶的牌停過的位置依序是摸牌位、槓的副露與贏家面前，沒有回到停過的位置。
     *
     * @param wonTile 被搶的牌。
     * @return 檢查通過時為 true。
     */
    private suspend fun AutotestContext.checkRobbedTileStayedInMeld(wonTile: WonTile): Boolean {
        val rests = tableRecordingAfterNow(wonTile.tableId)?.tiles?.get(DebugTileKey(wonTile.matchId, wonTile.tileId)).orEmpty()
            .mapNotNull { it.state?.takeIf { state -> state.queuedSteps.isEmpty() }?.position }
            .fold(emptyList<Vec3>()) { seen, position -> if (seen.lastOrNull() == position) seen else seen + position }
        return check(
            name = "The robbed tile goes from the kan straight to the winner",
            passed = rests.size >= ROBBED_TILE_RESTS && rests.distinct().size == rests.size,
            detail = "Rested at $rests",
        )
    }

    /**
     * 讀對局與和牌張。在伺服器執行緒呼叫。
     *
     * @param server 伺服器。
     * @param wonTile 和牌張。
     * @return 狀態。已經換場、換局或牌不在世界上時為 null。
     */
    private fun sampleWonTile(server: MinecraftServer, wonTile: WonTile): WonTileSample? {
        val players = AutotestWorldServices.services(server).authoritativeStore.state.value.games[wonTile.tableId]
            ?.takeIf { it.matchId == wonTile.matchId && it.tableState.roundSerial == wonTile.roundSerial }
            ?.tableState?.players
            ?: return null
        val tile = findManagedTile(server, wonTile.matchId, wonTile.tileId) ?: return null
        val recording = AutotestWorldServices.debug().tableTickRecorder.recording(wonTile.tableId)
        val won = players.any { player -> player.actionHistory.any { it == GameAction.Tsumo || it is GameAction.Ron } }
        return WonTileSample(
            holderIds = players.filter { player -> player.setAsideTiles.any { it.id == wonTile.tileId } }.map { it.id },
            tile = TileState(pose = tile.tilePose, position = tile.position(), yaw = tile.yRot, animating = tile.isAnimating),
            initialPosition = recording?.tiles?.get(DebugTileKey(wonTile.matchId, wonTile.tileId))?.firstNotNullOfOrNull { it.state?.position },
            winSettled = AutotestWorldServices.debug().winPresentationProbe.observations(wonTile.tableId).settled
                .any { it.matchId == wonTile.matchId && it.operation == WIN_OPERATION },
            passedWithoutWin = !won && players.any { it.actionHistory.lastOrNull() == GameAction.Draw },
        )
    }

    /**
     * 等贏家的手牌蓋好而且演出收尾，確認每張牌之前都翻開過，記下位置；再等其他玩家打出 [LATER_DISCARDS] 張牌、桌面停下，這段期間那些牌都不能動。
     *
     * @param winner 自摸的贏家。
     * @return 檢查都通過時為 true。
     */
    private suspend fun AutotestContext.checkLaidDownHandStaysPut(winner: Winner): Boolean {
        val settled = awaitWinnerTiles(
            name = "The blood battle winner's hand is put face down",
            winner = winner,
        ) { sample ->
            val finished = winner.playerId in sample.game.tableState.finishedPlayerIds
            if (finished && sample.winSettled && sample.tiles.values.all { it.pose == MahjongTilePose.FACE_DOWN && !it.animating }) {
                AutotestWaitOutcome.Ready(sample)
            } else {
                AutotestWaitOutcome.Pending("finished $finished, win settled ${sample.winSettled}, tiles ${sample.tiles.values}")
            }
        } ?: return false
        val recording = tableRecordingAfterNow(winner.tableId)
        if (!check("The server recorded the blood battle win", recording != null) || recording == null) return false
        val neverShown = winner.handTileIds.filter { tileId ->
            recording.tiles[DebugTileKey(winner.matchId, tileId)].orEmpty().none { it.state?.pose == MahjongTilePose.FACE_UP }
        }
        if (!check("Every tile of the blood battle winner's hand was face up before it was put away", neverShown.isEmpty(), "Never face up: $neverShown")) return false
        // 手牌只沿著一個座標軸排開，整排平移不影響比較。
        val shownOrder = winner.handTileIds.sortedBy { tileId ->
            recording.tiles[DebugTileKey(winner.matchId, tileId)].orEmpty()
                .firstNotNullOfOrNull { sample -> sample.state?.takeIf { it.pose == MahjongTilePose.FACE_UP } }
                ?.position?.let { it.x + it.z }
        }
        val putAwayOrder = settled.tiles.entries.sortedBy { it.value.position.x + it.value.position.z }.map { it.key }
        val keptOrder = check(
            name = "The blood battle winner's hand is put away in the order it was shown",
            passed = shownOrder == putAwayOrder,
            detail = "Shown $shownOrder, put away $putAwayOrder",
        )
        if (!keptOrder) return false
        val wonTileMovedAt = recording.tiles[DebugTileKey(winner.matchId, winner.wonTileId)].orEmpty()
            .let { samples -> samples.firstOrNull { it.state?.position == samples.last().state?.position }?.gameTime }
        val concealedAt = winner.handTileIds.mapNotNull { tileId ->
            recording.tiles[DebugTileKey(winner.matchId, tileId)].orEmpty()
                .dropWhile { it.state?.pose != MahjongTilePose.FACE_UP }
                .firstOrNull { it.state?.pose == MahjongTilePose.FACE_DOWN }?.gameTime
        }.minOrNull()
        val movedFirst = check(
            name = "The blood battle winner's hand is put away after the won tile has landed",
            passed = wonTileMovedAt != null && concealedAt != null && concealedAt >= wonTileMovedAt + MahjongTileMotionTimings.DISCARD_FLIGHT_DURATION_TICKS - 1,
            detail = "Won tile moved at $wonTileMovedAt, hand put away at $concealedAt",
        )
        if (!movedFirst) return false
        tableScreenshots("sichuan-blood-battle-put-away")
        val later = awaitWinnerTiles(
            name = "The face-down hand stays where the presentation put it while the others play on",
            winner = winner,
        ) { sample ->
            val moved = sample.tiles.filter { (tileId, tile) -> tile != settled.tiles[tileId] }
            val discards = sample.discardCount - settled.discardCount
            when {
                moved.isNotEmpty() -> AutotestWaitOutcome.Failed("Tiles changed after the presentation: ${moved.map { (tileId, tile) -> "$tileId ${settled.tiles[tileId]} -> $tile" }}")
                discards >= LATER_DISCARDS && !sample.tableBusy -> AutotestWaitOutcome.Ready(sample)
                else -> AutotestWaitOutcome.Pending("$discards later discards, table busy ${sample.tableBusy}")
            }
        }
        return later != null
    }

    /**
     * 等贏家下一次摸到的牌自動打出。這段期間手牌的內容不變、不翻開，也不出現新的操作提示。
     *
     * @param winner 自摸的贏家。
     * @return 檢查都通過時為 true。
     */
    private suspend fun AutotestContext.checkStandingHandIsLocked(winner: Winner): Boolean {
        val expected = AutotestWorldServices.services().gameRepository.getGame(winner.tableId)?.playerOf(winner.playerId)?.hand?.tiles?.map { it.id }.orEmpty()
        if (!check("The blood flow winner keeps the hand", expected.toSet() == winner.handTileIds.toSet(), "$expected")) return false
        val discarded = awaitWinnerTiles(
            name = "The blood flow winner's drawn tile is discarded without asking",
            winner = winner,
        ) { sample ->
            val prompt = currentPrompt?.takeIf { it.decisionKey != winner.tsumoDecisionKey }
            val player = checkNotNull(sample.game.playerOf(winner.playerId))
            val flat = sample.tiles.filterValues { it.pose != MahjongTilePose.STANDING }
            when {
                prompt != null -> AutotestWaitOutcome.Failed("The winner was asked to act: ${prompt.actions.map { it.actionId }}")
                flat.isNotEmpty() -> AutotestWaitOutcome.Failed("Standing tiles were turned: $flat")
                player.hand.tiles.map { it.id }.toSet() != winner.handTileIds.toSet() -> AutotestWaitOutcome.Failed("The hand changed: ${player.hand.tiles}")
                player.discardPile.entries.isEmpty() -> AutotestWaitOutcome.Pending("No discard by the winner yet")
                !sample.winSettled || sample.tableBusy || sample.tiles.values.any { it.animating } -> AutotestWaitOutcome.Pending("The table is still moving")
                else -> AutotestWaitOutcome.Ready(sample)
            }
        } ?: return false
        // 等桌面停下的期間可能又輪到贏家，所以可以不只打出一張。
        val discards = discarded.game.playerOf(winner.playerId)?.discardPile?.entries.orEmpty().map { it.tile }
        check("The winner discarded only drawn tiles, no hand tile", discards.isNotEmpty() && discards.none { it.id in winner.handTileIds }, "$discards")
        val forced = awaitCheck("The client shows the forced automatic discard", "the forced automatic discard on the client") {
            val snapshot = GlobalContext.get().get<ClientAutomaticControlStateStore>().snapshot()
            when {
                AutotestWorldServices.services().gameRepository.getGame(winner.tableId)?.matchId != winner.matchId -> AutotestWaitOutcome.Failed("The match ended")
                snapshot?.matchId == winner.matchId && BuiltInAutomaticControlIds.AUTO_TSUMOGIRI in snapshot.forcedControlIds -> AutotestWaitOutcome.Ready(Unit)
                else -> AutotestWaitOutcome.Pending("snapshot $snapshot")
            }
        }
        if (forced == null) return false
        tableScreenshots("sichuan-blood-flow-locked")
        return true
    }

    /**
     * 在伺服器反覆讀贏家的手牌，直到 [evaluate] 判斷完成。換場、換局或牌不在世界上時以失敗結束。
     *
     * @param name 檢查名稱。
     * @param winner 自摸的贏家。
     * @param evaluate 依讀到的狀態判斷。
     * @return 等到的狀態。失敗時為 null，結果已記為檢查。
     */
    private suspend fun AutotestContext.awaitWinnerTiles(
        name: String,
        winner: Winner,
        evaluate: (WinnerSample) -> AutotestWaitOutcome<WinnerSample>,
    ): WinnerSample? {
        val result = awaitServerOutcome(
            operation = name,
            sample = { server -> sampleWinner(server, winner) },
            evaluate = { sample -> sample?.let(evaluate) ?: AutotestWaitOutcome.Failed("The round or the winner's tiles are gone") },
        )
        check(name, result is AutotestWaitResult.Ready, (result as? AutotestWaitResult.Failed)?.reason)
        return (result as? AutotestWaitResult.Ready)?.value
    }

    /**
     * 讀對局與贏家的手牌。在伺服器執行緒呼叫。
     *
     * @param server 伺服器。
     * @param winner 自摸的贏家。
     * @return 狀態。已經換場、換局或有牌不在世界上時為 null。
     */
    private fun sampleWinner(server: MinecraftServer, winner: Winner): WinnerSample? {
        val services = AutotestWorldServices.services(server)
        val game = services.authoritativeStore.state.value.games[winner.tableId]
            ?.takeIf { it.matchId == winner.matchId && it.tableState.roundSerial == winner.roundSerial }
            ?: return null
        val tiles = winner.handTileIds.associateWith { tileId ->
            val tile = findManagedTile(server, winner.matchId, tileId) ?: return null
            TileState(pose = tile.tilePose, position = tile.position(), yaw = tile.yRot, animating = tile.isAnimating)
        }
        return WinnerSample(
            game = game,
            tiles = tiles,
            tableBusy = services.presentationBusyTracker.isBusy(winner.tableId),
            winSettled = AutotestWorldServices.debug().winPresentationProbe.observations(winner.tableId).settled
                .any { it.matchId == winner.matchId && it.operation == WIN_OPERATION },
        )
    }

    /**
     * 中止牌桌上的對局。
     *
     * @param tableId 牌桌。
     * @return 牌桌回到房間時為 true。
     */
    private suspend fun AutotestContext.endMatch(tableId: Uuid): Boolean = endMatchAt(
        venueId = tableId,
        reasonId = ABORT_REASON_ID,
        diagnostic = "Autotest ends a continuing Sichuan win",
    )

    /**
     * 對局中的玩家。
     *
     * @param playerId 玩家。
     * @return 玩家。不在這一局時為 null。
     */
    private fun Game.playerOf(playerId: Uuid): MahjongPlayer? = tableState.players.firstOrNull { it.id == playerId }

    /**
     * 自摸的本機玩家。
     *
     * @property tableId 牌桌。
     * @property matchId 場次。
     * @property roundSerial 自摸的那一局。
     * @property playerId 玩家。
     * @property handTileIds 自摸前的立牌，不含摸進來的牌。
     * @property wonTileId 自摸的牌。
     * @property tsumoDecisionKey 自摸的操作提示。
     */
    private class Winner(
        val tableId: Uuid,
        val matchId: Uuid,
        val roundSerial: Int,
        val playerId: Uuid,
        val handTileIds: List<Uuid>,
        val wonTileId: Uuid,
        val tsumoDecisionKey: String,
    )

    /**
     * 某一刻在伺服器上的對局與贏家的手牌。
     *
     * @property game 對局。
     * @property tiles 贏家的手牌。
     * @property tableBusy 牌桌是否在播演出。
     * @property winSettled 這次和牌的演出是否已收尾。
     */
    private class WinnerSample(val game: Game, val tiles: Map<Uuid, TileState>, val tableBusy: Boolean, val winSettled: Boolean) {
        /** 全桌打出過的牌數。 */
        val discardCount: Int get() = game.tableState.players.sumOf { it.discardPile.entries.size }
    }

    /**
     * 一張牌在伺服器上的狀態。
     *
     * @property pose 目前的姿態。
     * @property position 位置。
     * @property yaw 水平方向。
     * @property animating 是否還有沒播完的動畫。
     */
    private data class TileState(val pose: MahjongTilePose, val position: Vec3, val yaw: Float, val animating: Boolean)

    /**
     * 要追蹤的和牌張。
     *
     * @property tableId 牌桌。
     * @property matchId 場次。
     * @property roundSerial 和牌的那一局。
     * @property tileId 和牌張。
     * @property holderId 預期拿到這張牌的贏家。
     */
    private class WonTile(val tableId: Uuid, val matchId: Uuid, val roundSerial: Int, val tileId: Uuid, val holderId: Uuid)

    /**
     * 某一刻在伺服器上的和牌張。
     *
     * @property holderIds 面前放著這張牌的玩家。
     * @property tile 牌的狀態。
     * @property initialPosition 開始追蹤時牌的位置。沒有紀錄時為 null。
     * @property winSettled 這次和牌的演出是否已收尾。
     * @property passedWithoutWin 是否沒有人和牌就已經有人摸了下一張牌。
     */
    private class WonTileSample(
        val holderIds: List<Uuid>,
        val tile: TileState,
        val initialPosition: Vec3?,
        val winSettled: Boolean,
        val passedWithoutWin: Boolean,
    )

    /** 血戰到底自摸的場景。 */
    private const val BLOOD_BATTLE_SCENARIO_ID = "mahjongcraft:sichuan/debug/blood_battle_win"

    /** 血流成河自摸的場景。 */
    private const val BLOOD_FLOW_SCENARIO_ID = "mahjongcraft:sichuan/debug/blood_flow_win"

    /** 血戰到底、兩家和本人打出的牌的場景。 */
    private const val BLOOD_BATTLE_CLAIMED_SCENARIO_ID = "mahjongcraft:sichuan/debug/blood_battle_claimed_win"

    /** 血流成河、兩家搶本人加槓的場景。 */
    private const val BLOOD_FLOW_CLAIMED_SCENARIO_ID = "mahjongcraft:sichuan/debug/blood_flow_claimed_win"

    /** 和牌特效出現後幾刻截圖。 */
    private const val EFFECT_SCREENSHOT_TICKS = 10L

    /** 和牌演出的呈現工作名稱。 */
    private const val WIN_OPERATION = "publishWinPresentation"

    /** 手牌收尾之後要再看其他玩家打出幾張牌。 */
    private const val LATER_DISCARDS = 3

    /** 被搶的牌至少停過幾個位置：摸牌位、槓的副露與贏家面前。 */
    private const val ROBBED_TILE_RESTS = 3

    /** 中止對局的原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_sichuan_continuing_win"
}
