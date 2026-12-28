package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.checkHandOrderAtRest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.checkTilePositions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.currentMatchTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.handOrderSample
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.matchTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilTableIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.AutotestHandRenderObservation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.AutotestHandRenderRecorder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientMahjongStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitAnchors
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.executeDeferred
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.nestedDeferredOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.ManagedTileEntityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestPacketGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugGameScenarioLoader
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugHeldScenarioOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugHeldScenarioShape
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugHeldScenarioWait
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugScenarioFixtureHold
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandOrderSample
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.client.CameraType
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import java.util.concurrent.RejectedExecutionException
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

/**
 * 載入場景換成新的開局時，本人手牌在新對局狀態與手牌排列紀錄以不同順序到達時的擺放與視線選取。
 *
 * - 排列紀錄先到：扣住送給本人的桌子視圖，等新開局的排列已生效、用戶端仍是舊開局的對局狀態時，手牌依新開局的排列擺放，
 *   視線對準的牌就是選到的牌。放行後擺放不變，沿同一個視線方向仍選到同一張牌。
 * - 對局狀態先到：扣住送給本人的手牌排列紀錄，新的對局狀態套用後，新開局還沒有時間軸，手牌依快照擺放，視線對準的牌就是選到的牌。
 *   放行後改用新開局的排列。
 * - 只有新開局的開頭先到：扣住送給本人的桌子視圖與排列項目，伺服器保持載入的局面。載入的呈現播完、鏡頭就位後，
 *   第一次算數的完整世界繪製要用舊開局的快照與時間軸，新的牌都以預設的方式畫出，沒有本機手牌布局；視線對準的牌就是選到的牌。
 *   放行後改用新開局的排列。
 * - 視線對準牌看得見的位置：本幀擺放位置底面中心往上半個牌厚，不經過受測的選取範圍計算。
 *   優先挑視線不會穿過伺服器包圍盒的牌，這時只有用本幀擺放選取才選得到它；沒有這種牌時，改為檢查每張牌的本幀擺放位置與伺服器位置相同。
 * - 每種順序都在視線對準時截圖，放行後都檢查手牌靜止時的排列與擺放，見 [checkHandOrderAtRest]。
 */
internal object AutotestHandOrderArrivalStep : AutotestStep {
    override val id: String = "hand-order-arrival"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        context.entriesFirst()
        context.gameFirst()
        context.resetFirst()
    }

    /**
     * 新開局的排列紀錄先於新的對局狀態到達：情境換上的是新的一場，排列紀錄先收下，手牌仍照舊開局擺放，
     * 新的對局狀態到達後立即改用收下的紀錄。
     */
    private suspend fun AutotestContext.entriesFirst() {
        val label = "entries before the game"
        if (!check("A game is ready ($label)", ensureGameRunning())) return
        val tableId = checkNotNull(AutotestTable.tableId)
        val store = GlobalContext.get().get<ClientMahjongStateStore>()
        val controller = GlobalContext.get().get<ClientHandTileLayoutController>()
        val old = checkNotNull(store.opening(tableId))
        withHeldPackets(MahjongChannels.observerView.channelId) { gate ->
            if (!loadScenario(label)) return@withHeldPackets null
            val newMatchId = AutotestWorldServices.services().gameRepository.getGame(tableId)?.matchId
            if (!check("The scenario is a new match ($label)", newMatchId != null && newMatchId != old.matchId, "match $newMatchId")) return@withHeldPackets null
            checkNotNull(newMatchId)
            val received = waitUntil { controller.handOrderTimelineGenerations(tableId, newMatchId).isNotEmpty() }
            if (!check("The new match's hand order arrives before its game ($label)", received)) return@withHeldPackets null
            if (!check("The table is idle ($label)", waitUntilTableIdle())) return@withHeldPackets null
            val gameHeld = store.opening(tableId) == old && gate.heldCounts.isNotEmpty()
            if (!check("The client still has the old opening's game ($label)", gameHeld, "opening ${store.opening(tableId)}, held ${gate.heldCounts}")) return@withHeldPackets null
            val sample = handOrderSample(tableId)
            val keepsOld = sample != null && !sample.isFromAnotherOpeningThan(old)
            check("The hand keeps the old opening's order until its game arrives ($label)", keepsOld, sample.toString()).takeIf { it }
        } ?: return
        val applied = waitUntil { store.opening(tableId) != old }
        if (!check("The new game applies after its release ($label)", applied)) return
        if (!waitForCurrentTimeline(label, tableId)) return
        checkHandOrderAtRest(label = "after the held game arrives", requireTimeline = true)
    }

    /** 新的對局狀態先於新開局的排列紀錄到達。 */
    private suspend fun AutotestContext.gameFirst() {
        val label = "game before the hand order"
        if (!check("A game is ready ($label)", ensureGameRunning())) return
        val tableId = checkNotNull(AutotestTable.tableId)
        val store = GlobalContext.get().get<ClientMahjongStateStore>()
        val controller = GlobalContext.get().get<ClientHandTileLayoutController>()
        val old = checkNotNull(store.opening(tableId))
        withHeldPackets(MahjongChannels.handOrderReset.channelId, MahjongChannels.handOrderEntry.channelId) { gate ->
            if (!loadScenario(label)) return@withHeldPackets null
            val applied = waitUntil { store.opening(tableId) != old }
            if (!check("The new game applies before its hand order ($label)", applied)) return@withHeldPackets null
            if (!check("The table is idle ($label)", waitUntilTableIdle())) return@withHeldPackets null
            waitTicks(1)
            val newGeneration = checkNotNull(store.openingGeneration(tableId))
            val generations = controller.handOrderTimelineGenerations(tableId, checkNotNull(store.matchId(tableId)))
            val heldOrder = (gate.heldCounts[MahjongChannels.handOrderReset.channelId] ?: 0) > 0 && newGeneration !in generations
            if (!check("The new opening has no hand order timeline yet ($label)", heldOrder, "generation $newGeneration, timelines $generations, held ${gate.heldCounts}")) return@withHeldPackets null
            val sample = handOrderSample(tableId)
            if (!check("The hand follows the snapshot until its hand order arrives ($label)", sample != null && !sample.fromTimeline, sample.toString())) return@withHeldPackets null
            val rendered = checkTilePositions(label, tableId) { !it.sample.fromTimeline } ?: return@withHeldPackets null
            HandView.capture(this, label, rendered.sample, screenshotName = "game-first-held")
        } ?: return
        if (!waitForCurrentTimeline(label, tableId)) return
        checkHandOrderAtRest(label = "after the held hand order arrives", requireTimeline = true)
    }

    /**
     * 新開局的排列紀錄開頭先到，對局狀態與排列項目都還沒到。
     *
     * 載入的局面由伺服器保持不變直到觀察結束（見 [DebugScenarioFixtureHold]），觀察期間每次檢查都確認伺服器的對局仍是載入的局面。
     * 載入的呈現播完、鏡頭就位後，綁定之後第一次算數的完整世界繪製要以舊開局的快照與時間軸擺放，新的手牌都以預設的方式畫出，
     * 沒有用本機手牌布局，也沒有播共享動畫，見 [AutotestHandRenderRecorder]：
     *
     * - 開始時有新手牌在播共享動畫的繪製不算，繼續等下一次。
     * - 開始時有新手牌以本機手牌布局擺放時仍然失敗。
     */
    private suspend fun AutotestContext.resetFirst() {
        val label = "reset before the game and entries"
        if (!check("A game is ready ($label)", ensureGameRunning())) return
        val tableId = checkNotNull(AutotestTable.tableId)
        val store = GlobalContext.get().get<ClientMahjongStateStore>()
        val controller = GlobalContext.get().get<ClientHandTileLayoutController>()
        val oldGeneration = checkNotNull(store.openingGeneration(tableId))
        val matchId = checkNotNull(store.matchId(tableId))
        awaitCheck("The hand follows the current opening's timeline before loading ($label)", "the hand order of the current opening") {
            val sample = handOrderSample(tableId)
            when {
                store.matchId(tableId) != matchId || store.openingGeneration(tableId) != oldGeneration ->
                    AutotestWaitOutcome.Failed("The client game changed to ${store.matchId(tableId)} opening ${store.openingGeneration(tableId)}")
                sample != null && sample.timelineMatchId == matchId && sample.timelineOpeningGeneration == oldGeneration -> AutotestWaitOutcome.Ready(sample)
                else -> AutotestWaitOutcome.Pending("Hand order $sample")
            }
        } ?: return
        val server = checkNotNull(client.singleplayerServer) { "No integrated server" }
        val hold = DebugScenarioFixtureHold()
        val recorder = AutotestHandRenderRecorder(tableId = tableId, oldMatchId = matchId, oldOpeningGeneration = oldGeneration)
        val newOpening = AutotestHandRenderObservation(client, controller, GlobalContext.get().get(), recorder).use { observation ->
            withHeldPackets(MahjongChannels.observerView.channelId, MahjongChannels.handOrderEntry.channelId, beforeRelease = hold::close) {
                val loaded = loadHeld(label, server, hold) ?: return@withHeldPackets null
                val tiles = observeHeldHand(label, server, loaded, hold, observation) ?: return@withHeldPackets null
                if (!check("The new hand tiles have no local layout ($label)", tiles.none { controller.display(it) != null })) return@withHeldPackets null
                val aim = aimAt(tiles[tiles.size / 2])
                val targeted = targetedAlong(aim, screenshotName = "reset-first-held")
                Opening(loaded.matchId, loaded.openingGeneration).takeIf {
                    check("The crosshair selects the tile it aims at ($label)", targeted == aim.tile, "aimed ${aim.tile}, selected $targeted")
                }
            }
        } ?: return
        val loaded = waitUntil { store.opening(tableId) == newOpening }
        if (!check("The game of the held opening applies after its release ($label)", loaded, "expected $newOpening, client ${store.opening(tableId)}")) return
        if (!waitForCurrentTimeline(label, tableId)) return
        checkHandOrderAtRest(label = "after the held game and entries arrive", requireTimeline = true)
    }

    /**
     * 載入包牌前碰的場景並由伺服器保持局面，見 [DebugGameScenarioLoader.loadHeld]。
     *
     * @param label 檢查名稱中標示情況的文字。
     * @param server 整合伺服器。
     * @param hold 這次載入使用的持有。
     * @return 換上的局面。失敗時為 null，已記錄。
     */
    private suspend fun AutotestContext.loadHeld(label: String, server: MinecraftServer, hold: DebugScenarioFixtureHold): DebugHeldScenarioOutcome.Held? {
        val playerId = checkNotNull(client.player).uuid
        val load = server.executeDeferred {
            val player = checkNotNull(server.playerList.getPlayer(playerId)) { "The player is not on the server" }
            AutotestWorldServices.debug(server).scenario.loadHeld(player, SCENARIO_ID, hold, DebugHeldScenarioShape.DISCARD_REACTION)
        }
        val name = "The scenario loads and holds its position ($label)"
        return when (val result = awaitOutcome("the held scenario load") { nestedDeferredOutcome("the held scenario load", load) }) {
            is AutotestWaitResult.Failed -> null.also { check(name, passed = false, detail = result.reason) }
            is AutotestWaitResult.Ready -> when (val outcome = result.value) {
                is DebugHeldScenarioOutcome.Rejected -> null.also { check(name, passed = false, detail = "${outcome.reason} (may have been applied: ${outcome.committed})") }
                is DebugHeldScenarioOutcome.Held -> outcome.also { check(name, passed = true) }
            }
        }
    }

    /**
     * 等載入的呈現播完、新的手牌都到達用戶端，再從正上方的鏡頭看它們，等繪製的判斷結果。每次檢查都確認伺服器的對局仍是載入的局面，
     * 見 [heldGameChange]。
     *
     * - 呈現播完：牌桌除了 [hold] 持有的忙碌標記之外沒有在忙，與載入指令等牌桌空下來的條件相同。
     *
     * @param label 檢查名稱中標示情況的文字。
     * @param server 整合伺服器。
     * @param loaded 換上的局面。
     * @param hold 保持局面的持有。
     * @param observation 繪製的觀察。
     * @return 新的手牌在用戶端的實體，依手牌順序。失敗時為 null，已記錄。
     */
    private suspend fun AutotestContext.observeHeldHand(
        label: String,
        server: MinecraftServer,
        loaded: DebugHeldScenarioOutcome.Held,
        hold: DebugScenarioFixtureHold,
        observation: AutotestHandRenderObservation,
    ): List<MahjongTileEntity>? {
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val tracker = AutotestWorldServices.services(server).presentationBusyTracker
        awaitCheck("The held scenario's presentation finishes ($label)", "the held scenario's presentation") {
            heldGameChange(server, loaded, playerId)?.let { return@awaitCheck AutotestWaitOutcome.Failed(it) }
            if (tracker.isBusy(loaded.tableId, excluding = hold.heldLease)) {
                AutotestWaitOutcome.Pending("Busy with ${tracker.pendingOperations(loaded.tableId)}")
            } else {
                AutotestWaitOutcome.Ready(Unit)
            }
        } ?: return null
        val tiles = awaitCheck("The new hand tiles reach the client ($label)", "the new hand tiles on the client") {
            heldGameChange(server, loaded, playerId)?.let { return@awaitCheck AutotestWaitOutcome.Failed(it) }
            val newMatchTiles = matchTiles(client, loaded.tableId, loaded.matchId)
            val found = loaded.handTileIds.associateWith { newMatchTiles[it] }
            val missing = found.filterValues { it == null }.keys
            if (missing.isEmpty()) AutotestWaitOutcome.Ready(found.values.map { checkNotNull(it) }) else AutotestWaitOutcome.Pending("Missing $missing")
        } ?: return null
        val entityIds = loaded.handTileIds.map { ManagedTileEntityIds.entityId(loaded.matchId, it).toJavaUuid() }.toSet()
        val drawn = withOverheadCamera(tiles) {
            observation.bind(entityIds = entityIds, matchId = loaded.matchId, openingGeneration = loaded.openingGeneration)
            awaitCheck("The new hand tiles are drawn from the old opening by the default path ($label)", "a world pass drawing the new hand tiles") {
                heldGameChange(server, loaded, playerId)?.let { AutotestWaitOutcome.Failed(it) } ?: observation.recorder.outcome
            }
        }
        return tiles.takeIf { drawn != null }
    }

    /**
     * 伺服器已發布的對局與載入的局面有什麼不同。保持期間對局不應推進，有不同代表保持失效。
     *
     * @param server 整合伺服器。
     * @param loaded 換上的局面。
     * @param playerId 本人。
     * @return 不同之處。仍是載入的局面時為 null。
     */
    private fun heldGameChange(server: MinecraftServer, loaded: DebugHeldScenarioOutcome.Held, playerId: Uuid): String? {
        val game = AutotestWorldServices.services(server).authoritativeStore.state.value.games[loaded.tableId] ?: return "The game is gone"
        val phase = game.tableState.turnPhase
        val hand = game.tableState.players.firstOrNull { it.id == playerId }?.hand?.standingTiles?.map { it.id }
        return when {
            game.matchId != loaded.matchId -> "The match changed to ${game.matchId}"
            game.openingGeneration != loaded.openingGeneration -> "The opening changed to ${game.openingGeneration}"
            phase !is TurnPhase.AwaitingDiscardReaction || DebugHeldScenarioWait.DiscardReaction(phase.reaction.id) != loaded.wait -> "The turn moved on to $phase"
            hand != loaded.handTileIds -> "The hand changed to $hand"
            else -> null
        }
    }

    /**
     * 以第一人稱、從正上方往下看 [tiles] 的鏡頭執行 [block]。鏡頭高度依牌的範圍、目前的垂直視野與畫面比例算出，留有餘裕。
     *
     * 結束後還原鏡頭模式；世界與連線沒有換掉、鏡頭仍是這個鏡頭時才還原鏡頭實體。
     *
     * @param tiles 要框住的牌。
     * @param block 鏡頭就位後執行的工作。
     * @return [block] 的結果。
     */
    private suspend fun <T> AutotestContext.withOverheadCamera(tiles: List<MahjongTileEntity>, block: suspend () -> T): T {
        val level = checkNotNull(client.level) { "No client level" }
        val connection = client.connection
        val bounds = tiles.map { it.boundingBox }.reduce(AABB::minmax)
        val radius = maxOf(bounds.xsize, bounds.zsize) / 2
        val halfFov = Math.toRadians(client.options.fov().get() / 2.0)
        val aspect = client.window.width.toDouble() / client.window.height.coerceAtLeast(1)
        val halfView = minOf(tan(halfFov), tan(halfFov) * aspect)
        val height = bounds.maxY + radius / halfView * OVERHEAD_MARGIN
        val camera = ArmorStand(level, bounds.center.x, height, bounds.center.z)
        camera.setPos(bounds.center.x, height - camera.eyeHeight, bounds.center.z)
        camera.isInvisible = true
        camera.setNoGravity(true)
        camera.xRot = STRAIGHT_DOWN_DEGREES
        camera.xRotO = STRAIGHT_DOWN_DEGREES
        camera.setOldPosAndRot()
        val previousCamera = client.cameraEntity ?: client.player
        val previousType = client.options.cameraType
        client.options.cameraType = CameraType.FIRST_PERSON
        client.setCameraEntity(camera)
        try {
            return block()
        } finally {
            client.options.cameraType = previousType
            if (client.level === level && client.connection === connection && client.cameraEntity === camera) previousCamera?.let(client::setCameraEntity)
        }
    }

    /**
     * 扣住送給本人的指定頻道封包，執行 [block] 後放行。
     *
     * - 開始時記下世界、連線與整合伺服器，換上與放行都在這個伺服器的執行緒進行，等待都依附這一組對象：
     *   用戶端已離開這個世界或伺服器已停止時，等待立刻以失敗結束，不會等一個不會再執行的工作。
     * - 換上沒有完成時丟掉收送方式（之後才執行的換上沒有作用），記錄失敗並回傳 null，不執行 [block]。
     * - [block] 失敗或被取消時也會放行。放行前先執行 [beforeRelease]。
     * - 放行沒有完成時（無法排入、伺服器已停止、用戶端已離開世界，或收尾丟出例外）在用戶端直接丟掉扣住的封包並換回原本的傳輸，
     *   記錄失敗。
     *
     * @param channels 要扣住的頻道。
     * @param beforeRelease 放行前執行的收尾，例如結束伺服器保持的局面。
     * @param block 扣住期間執行的檢查。
     * @return [block] 的結果。換上沒有完成時為 null。
     */
    private suspend fun <T> AutotestContext.withHeldPackets(vararg channels: ResourceLocation, beforeRelease: () -> Unit = {}, block: suspend (AutotestPacketGate) -> T): T? {
        val captured = waitAnchors()
        val server = checkNotNull(captured.server as? MinecraftServer) { "No integrated server" }
        val gate = AutotestPacketGate(checkNotNull(client.player).uuid, channels.toSet(), server)
        var installed: AutotestWaitResult<Unit>? = null
        try {
            installed = onCapturedServer("the installation of the packet gate", server, captured, gate::install)
        } finally {
            if (installed !is AutotestWaitResult.Ready) gate.discard()
        }
        if (installed is AutotestWaitResult.Failed) return null.also { check("The packets are held", passed = false, detail = installed.reason) }
        try {
            return block(gate)
        } finally {
            // 檢查失敗或步驟被取消時也要放行，否則之後的步驟收不到封包。
            withContext(NonCancellable) {
                var released: AutotestWaitResult<Unit>? = null
                try {
                    beforeRelease()
                    released = onCapturedServer("the release of the held packets", server, captured, gate::release)
                } finally {
                    if (released !is AutotestWaitResult.Ready) gate.discard()
                }
                check("The held packets are released", released is AutotestWaitResult.Ready, (released as? AutotestWaitResult.Failed)?.reason)
            }
        }
    }

    /**
     * 在 [server] 的執行緒執行 [work] 並等它完成，等待依附 [captured]，見 [AutotestContext.awaitDeferred]。
     *
     * @param operation 在等什麼。
     * @param server 執行的伺服器。
     * @param captured 等待依附的世界、連線與伺服器。
     * @param work 要執行的工作。
     * @return 完成時為 Ready。無法排入或等待以失敗結束時為 Failed。
     */
    private suspend fun AutotestContext.onCapturedServer(operation: String, server: MinecraftServer, captured: AutotestWaitAnchors, work: () -> Unit): AutotestWaitResult<Unit> {
        val done = try {
            server.executeDeferred(work)
        } catch (rejected: RejectedExecutionException) {
            return AutotestWaitResult.Failed("$operation could not be scheduled: $rejected")
        }
        return awaitDeferred(operation, done, captured)
    }

    /**
     * 等本人手牌改用目前開局的時間軸。
     *
     * @param label 檢查名稱中標示情況的文字。
     * @param tableId 本人所坐的桌子。
     * @return 在時限內改用時為 true。失敗時已記錄。
     */
    private suspend fun AutotestContext.waitForCurrentTimeline(label: String, tableId: Uuid): Boolean {
        val store = GlobalContext.get().get<ClientMahjongStateStore>()
        val current = waitUntil {
            val sample = handOrderSample(tableId)
            sample != null && sample.timelineMatchId == store.matchId(tableId) && sample.timelineOpeningGeneration == store.openingGeneration(tableId)
        }
        return check("The hand switches to the current opening's timeline after the release ($label)", current, handOrderSample(tableId).toString())
    }

    /**
     * 用戶端世界中的一張牌。
     *
     * @param id 牌的識別碼。
     * @return 牌的實體。不在用戶端世界時為 null。
     */
    private fun AutotestContext.tileEntity(id: Uuid): MahjongTileEntity? = currentMatchTiles(client, checkNotNull(AutotestTable.tableId))[id]

    /**
     * 載入包牌前碰的場景，換成新的一場。
     *
     * @param label 檢查名稱中標示情況的文字。
     * @return 載入成功時為 true。
     */
    private suspend fun AutotestContext.loadScenario(label: String): Boolean {
        val feedback = runCommand("mahjongcraft debug scenario load $SCENARIO_ID")
        // 指令只排程載入，結果之後才以回饋送回。
        val answered = waitUntil { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result" }
        return check("The scenario loads ($label)", answered && feedback.succeeded, detail)
    }

    /**
     * 一個開局：場次與開局世代。情境換上的是新的一場，開局世代不一定比舊的大，所以以兩者一起辨認。
     *
     * @property matchId 場次。
     * @property generation 開局世代。
     */
    private data class Opening(val matchId: Uuid, val generation: Long)

    /**
     * 用戶端目前的開局。
     *
     * @param tableId 牌桌識別碼。
     * @return 開局；用戶端沒有這張桌的對局時為 null。
     */
    private fun ClientMahjongStateStore.opening(tableId: Uuid): Opening? {
        val matchId = matchId(tableId) ?: return null
        return openingGeneration(tableId)?.let { Opening(matchId, it) }
    }

    /**
     * 排列是否取自 [old] 以外的開局的時間軸。
     *
     * @param old 舊的開局。
     * @return 取自另一個開局的時間軸時為 true；不是取自時間軸時為 false。
     */
    private fun HandOrderSample.isFromAnotherOpeningThan(old: Opening): Boolean {
        val matchId = timelineMatchId ?: return false
        val generation = timelineOpeningGeneration ?: return false
        return Opening(matchId, generation) != old
    }

    /**
     * 從本人眼睛對準一張牌的視線。
     *
     * @property tile 對準的牌。
     * @property yaw 視線的水平角度。
     * @property pitch 視線的俯仰角度。
     */
    private data class Aim(val tile: Uuid, val yaw: Float, val pitch: Float)

    /**
     * 一張牌看得見的位置：本幀擺放位置（沒有時為伺服器位置）底面中心往上半個牌厚，不論立著或倒下都在牌內。
     *
     * @param tile 牌。
     * @return 位置。
     */
    private fun visiblePoint(tile: MahjongTileEntity): Vec3 {
        val base = GlobalContext.get().get<ClientHandTileLayoutController>().display(tile)?.position?.let { Vec3(it.x, it.y, it.z) } ?: tile.position()
        return base.add(0.0, tile.tileSize.depth / 2, 0.0)
    }

    /**
     * 一張立牌看得見的範圍的近似：本幀擺放位置底面中心，寬一張牌寬的正方形底面、一張牌高。只用來挑選視線。
     *
     * @param tile 牌。
     * @return 範圍。
     */
    private fun visibleBounds(tile: MahjongTileEntity): AABB {
        val size = tile.tileSize
        val base = visiblePoint(tile).subtract(0.0, size.depth / 2, 0.0)
        val half = size.width / 2
        return AABB(base.x - half, base.y, base.z - half, base.x + half, base.y + size.height, base.z + half)
    }

    /**
     * 本人眼睛對準一張牌某個位置的視線。
     *
     * @param tile 視線所屬的牌。
     * @param target 對準的位置。預設為牌看得見的位置，見 [visiblePoint]。
     * @return 對準的視線，角度的定義與原版相同。
     */
    private fun AutotestContext.aimAt(tile: MahjongTileEntity, target: Vec3 = visiblePoint(tile)): Aim {
        val eye = checkNotNull(client.player).eyePosition
        val dx = target.x - eye.x
        val dy = target.y - eye.y
        val dz = target.z - eye.z
        val yaw = Math.toDegrees(atan2(dz, dx)).toFloat() - QUARTER_TURN_DEGREES
        val pitch = -Math.toDegrees(atan2(dy, sqrt(dx * dx + dz * dz))).toFloat()
        return Aim(tile = tile.uuid.toKotlinUuid(), yaw = yaw, pitch = pitch)
    }

    /**
     * 沿 [aim] 的方向看，等選取更新後記下選到的實體並截圖，再還原視線。
     *
     * 轉向後等遊戲刻推進，再等新的一幀畫出，讀到的是依新視線與那一幀的擺放位置選取的結果。
     *
     * @param aim 視線。
     * @param screenshotName 視線就位時要截圖的名稱。為 null 時不截圖。
     * @return 選到的實體。沒有選到實體或等不到新的一幀時為 null，後者已記錄失敗。
     */
    private suspend fun AutotestContext.targetedAlong(aim: Aim, screenshotName: String? = null): Uuid? {
        val player = checkNotNull(client.player)
        val yaw = player.yRot
        val pitch = player.xRot
        try {
            player.yRot = aim.yaw
            player.xRot = aim.pitch
            waitTicks(TARGET_SETTLE_TICKS)
            if (!check("The client renders a frame along the new line of sight", waitForWorldRenderStart())) return null
            val targeted = (client.hitResult as? EntityHitResult)?.entity?.uuid?.toKotlinUuid()
            screenshotName?.let { screenshot(it) }
            return targeted
        } finally {
            player.yRot = yaw
            player.xRot = pitch
        }
    }

    /**
     * 本人手牌在某一刻的擺放與視線選取。
     *
     * @property positions 每張立牌與摸牌的擺放位置。
     * @property aim 對準一張立牌且選到它的視線。
     */
    private data class HandView(val positions: Map<Uuid, Vec3>, val aim: Aim) {
        companion object {
            /**
             * 本人每張立牌與摸牌本幀的擺放位置。
             *
             * @param context 步驟環境。
             * @param sample 本人手牌的排列。
             * @return 每張牌的擺放位置。沒有擺放位置的牌為 null。
             */
            fun positionsOf(context: AutotestContext, sample: HandOrderSample): Map<Uuid, Vec3?> {
                val controller = GlobalContext.get().get<ClientHandTileLayoutController>()
                val tiles = currentMatchTiles(context.client, checkNotNull(AutotestTable.tableId))
                val ids = sample.order.standing.filterNotNull() + listOfNotNull(sample.order.drawnId)
                return ids.associateWith { id -> tiles[id]?.let(controller::display)?.position?.let { Vec3(it.x, it.y, it.z) } }
            }

            /**
             * 記下本人手牌的擺放，對準一張立牌並截圖，記下選到的牌。視線之後還原。
             *
             * - 優先對準視線不穿過其伺服器包圍盒的立牌，見 [visiblePoint]。
             * - 沒有這種立牌時，檢查每張立牌與摸牌的本幀擺放位置與伺服器位置相同，再對準中間那張。
             * - 有這種立牌時，另挑一張到伺服器位置的視線不經過它看得見範圍的立牌，對準它的伺服器位置，確認選不到它。
             *   這個場景中那個位置都有其他牌看得見，選到的是那張牌；位置空著時的退回方式由選取的單元測試涵蓋。
             *
             * @param context 步驟環境。
             * @param label 檢查名稱中標示情況的文字。
             * @param sample 本人手牌的排列。
             * @param screenshotName 視線就位時的截圖名稱。
             * @return 擺放與視線。缺擺放位置或選到的不是對準的牌時為 null，已記錄失敗。
             */
            suspend fun capture(context: AutotestContext, label: String, sample: HandOrderSample, screenshotName: String): HandView? {
                val positions = positionsOf(context, sample)
                if (!context.check("Every hand tile has a display position to capture ($label)", positions.values.none { it == null }, positions.toString())) return null
                val standing = sample.order.standing.filterNotNull().map { checkNotNull(context.tileEntity(it)) }
                val eye = checkNotNull(context.client.player).eyePosition
                val distinct = standing.filter { it.boundingBox.clip(eye, visiblePoint(it)).isEmpty }
                val tile = distinct.getOrNull(distinct.size / 2) ?: run {
                    val unchanged = positions.all { (id, position) -> position != null && position.distanceTo(checkNotNull(context.tileEntity(id)).position()) < POSITION_TOLERANCE }
                    if (!context.check("The hand is displayed where the server places it when no tile can tell the two apart ($label)", unchanged, positions.toString())) return null
                    standing[standing.size / 2]
                }
                val aim = context.aimAt(tile)
                val targeted = context.targetedAlong(aim, screenshotName)
                val detail = "aimed ${aim.tile}, selected $targeted, ${distinct.size} of ${standing.size} tiles moved away from the server's position"
                if (!context.check("The crosshair selects the tile it aims at ($label)", targeted == aim.tile, detail)) return null
                if (distinct.isNotEmpty() && !context.checkOldSpotEmpty(label, distinct, eye)) return null
                return HandView(positions.mapValues { checkNotNull(it.value) }, aim)
            }
        }
    }

    /**
     * 對準一張已移走的立牌在伺服器上的位置，確認選不到它。
     *
     * @param label 檢查名稱中標示情況的文字。
     * @param moved 本幀擺放位置離開伺服器位置的立牌。
     * @param eye 挑選時的眼睛位置。
     * @return 通過時為 true。失敗時已記錄。
     */
    private suspend fun AutotestContext.checkOldSpotEmpty(label: String, moved: List<MahjongTileEntity>, eye: Vec3): Boolean {
        val tile = moved.firstOrNull { visibleBounds(it).clip(eye, it.boundingBox.center).isEmpty }
            ?: return check("A moved tile's server position can be aimed at apart from where it is seen ($label)", passed = false)
        val aim = aimAt(tile, tile.boundingBox.center)
        val targeted = targetedAlong(aim)
        return check("The crosshair does not select a tile at the server position it moved away from ($label)", targeted != aim.tile, "aimed ${aim.tile}, selected $targeted")
    }

    /** 換成新開局的場景。 */
    private const val SCENARIO_ID = "mahjongcraft:riichi/debug/before_pao_pon"

    /** 比對擺放位置時允許的誤差（格）。 */
    private const val POSITION_TOLERANCE = 1.0e-3

    /** 轉視線後等選取更新的 tick 數。 */
    private const val TARGET_SETTLE_TICKS = 2

    /** 原版水平角度與數學角度之間差的四分之一圈（度）。 */
    private const val QUARTER_TURN_DEGREES = 90f

    /** 正上方鏡頭的高度相對於剛好框住牌所需高度的倍數。 */
    private const val OVERHEAD_MARGIN = 1.5

    /** 往正下方看的俯仰角度。 */
    private const val STRAIGHT_DOWN_DEGREES = 90f
}
