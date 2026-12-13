@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AdoptedHumanCommand
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiGameLength
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestTickLeaseRelease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.acquireTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.awaitClientRestored
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.awaitTickLeaseQuota
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.releaseTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientAutomaticControlStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestPlayEvidence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestPlayFixture
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestPlayLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestPlayMatchResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestPlaySettlement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestReplayFingerprint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTickMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitAnchors
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.TableHelperWaits
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.VenueSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.executeDeferred
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.TickLeaseOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.baselineTickIntervalNanos
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.DebugWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestArchiveOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestReplayArchive
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestReplayFacts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest.AutotestServerTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.room.DebugRoomCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RoomConfigSubmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugScriptedAiStrategy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import net.minecraft.server.MinecraftServer
import org.koin.core.context.GlobalContext
import java.util.concurrent.RejectedExecutionException
import kotlin.time.Duration
import kotlin.time.TimeSource
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

/**
 * 以固定的種子開一局戰，三家 AI 以固定的腳本摸切，本機玩家從開局起就啟用自動操作，打到結束並回房（加速的一輪以刻速租約加速，
 * 見 [playMatch]），再把房間還原，
 * 讀出這一場的牌譜寫進報告並檢查發生了什麼。
 *
 * - 需要 `table` 步驟建立的牌桌，牌桌上有進行中的一場。`active` 情境在這一步開始時結束那一場；`idle` 情境先結束那一場、
 *   確認牌桌已是它回來的閒置房間，再開始同樣的流程，見 [AutotestPlayScenario]。
 * - 只有走完全部流程而且每一項檢查都通過時才算完成。其他情況（檢查失敗、例外或取消）停止之後所有步驟：房間可能還留著
 *   這一步改過的設定或進行中的一場，不做中途還原。
 * - 讀取與等待都依附開始時的世界、連線與整合伺服器，任一個換掉或伺服器停止時失敗；寫入使用那個伺服器的服務。
 */
internal object AutotestPlayStep : AutotestStep {
    override val id: String = "play"

    /** 這一步固定的種子字詞。 */
    internal const val SEED_WORD = "play-1"

    /** 本機玩家固定的起家座位。 */
    internal const val SEAT = 0

    /** 固定的一場使用的規則。 */
    private const val RIICHI_RULE_ID = "mahjongcraft:riichi"

    /** 固定開局的名稱，寫進證據。 */
    private const val FIXTURE = "play-one-hand"

    /** 固定開局的版本；開局的設定、種子或策略改變時遞增。 */
    private const val FIXTURE_VERSION = 1

    /** 加速的一輪的每刻間隔：原版的十倍速。 */
    private const val INTERVAL_NANOS = 5_000_000L

    /** 整場正常結束時，證據記下的結束原因。 */
    private const val COMPLETED = "completed"

    /** 結束牌桌上原本那一場時的中止原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_play"

    override suspend fun run(context: AutotestContext) {
        var completed = false
        try {
            completed = context.playFixedHand()
        } finally {
            if (!completed || context.checks.any { !it.passed }) {
                context.abortRun("The play step did not finish cleanly; the table may still hold its settings or its match")
            }
        }
    }

    /**
     * 依序執行這一步。
     *
     * - 還原房間之前任何一項檢查失敗時立即返回。
     * - 之後讀出牌譜事實、寫出牌譜，再一起記下牌譜內容與命令來源的各項檢查；是否成功由 [run] 依全部檢查判斷。
     *
     * @return 走完全部流程時為 true。
     */
    private suspend fun AutotestContext.playFixedHand(): Boolean {
        val scenario = AutotestPlayScenario.read()
        val tableId = AutotestTable.tableId ?: return check("The table step left a table", false, "Run the table step before play")
        val captured = waitAnchors()
        val server = captured.server as? MinecraftServer ?: return check("An integrated server runs the table", false)
        val world = AutotestWorldServices.services(server)
        val debug = AutotestWorldServices.debug(server)
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()

        val tableMatch = readVenue(captured, tableId)?.game?.matchId ?: return check("The table step left a match in progress", false)
        if (scenario.idleEntry) {
            // 準備：結束 table 步驟留下的那一場，之後的入口必須看到它回來的閒置房間。
            val ended = endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest prepares an idle room for the play step", ownedMatchIds = setOf(tableMatch), captured = captured)
            if (!check("The preparation returns match $tableMatch to the room", ended)) return false
        }
        val entry = readVenue(captured, tableId) ?: return false
        val activeMatch = entry.game?.matchId
        when {
            scenario.idleEntry -> if (!check("The play step enters from an idle room", entry.game == null && entry.room?.lastMatchId == tableMatch, "$entry")) return false
            activeMatch != tableMatch -> return check("The play step enters from the match the table step left", false, "$entry")
            else -> {
                val ended = endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the table's match before the play step", ownedMatchIds = setOf(tableMatch), captured = captured)
                if (!check("The table's match $tableMatch returns to the room", ended)) return false
            }
        }
        val returnedEntry = readVenue(captured, tableId) ?: return false
        val snapshot = returnedEntry.room
        if (!check("The table is the idle room match $tableMatch returned to", returnedEntry.game == null && snapshot?.lastMatchId == tableMatch, "$returnedEntry")) return false
        checkNotNull(snapshot)
        if (!check("The local player hosts a room with three AI members", snapshot.hostId == playerId && snapshot.playerIds.size == 4 && snapshot.aiPlayerIds.size == 3, roster(snapshot))) return false

        val prepared = prepareRoom(debug, snapshot, playerId) ?: return false
        val readback = readVenue(captured, tableId)?.room
        if (!check("The room holds the fixed settings and strategies", readback == prepared, readback?.let(::roster))) return false
        checkNotNull(readback)

        val matchId = Uuid.random()
        val seatOrder = DebugRoomCommand.seatOrder(readback.playerIds, playerId, SEAT)
        val playMark = TimeSource.Monotonic.markNow()
        val played = playMatch(server, world, captured, readback, playerId, seatOrder, matchId, scenario) ?: return false
        val (returned, lease) = played
        val playMillis = playMark.elapsedNow().inWholeMilliseconds

        if (!restoreRoom(captured, debug, snapshot, returned, playerId)) return false
        val rule = debug.moduleRegistry.getModule(prepared.gameConfig.ruleConfig).id
        val document = archivedReplay(captured, world, matchId) ?: return false
        val facts = try {
            AutotestReplayFacts.read(document, matchId)
        } catch (invalid: IllegalArgumentException) {
            check("The replay facts can be read", false, invalid.message)
            null
        }
        val published = try {
            Result.success(publishReplay(rule = rule, ordinal = 0, document = document, matchId = matchId))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }
        check("The replay is written to the report", published.isSuccess, published.exceptionOrNull()?.let { "${it::class.simpleName}: ${it.message}" })
        val fingerprint = published.getOrNull()
        if (facts == null || fingerprint == null) return false
        checkFacts(facts, readback, seatOrder)
        val commands = debug.humanCommands.commands(matchId).filter { it.playerId == playerId }
        val sources = AutotestHumanCommands.failure(commands, localDiscards = facts.discards.count { it.seat == SEAT })
        check("Every local discard comes from the automatic controls", sources == null, sources ?: AutotestHumanCommands.summary(commands))
        if (checks.all { it.passed }) {
            playEvidence = evidence(rule = rule, matchId = matchId, replay = fingerprint, facts = facts, commands = commands, lease = lease, playMillis = playMillis)
        }
        return true
    }

    /**
     * 這一場的證據，供比對原速與加速兩輪；只在每一項檢查都通過之後呼叫，牌譜事實已確認恰好一局、正常結束。
     *
     * @param rule 規則識別碼。
     * @param matchId 這一場。
     * @param replay 寫進報告的牌譜指紋。
     * @param facts 牌譜事實。
     * @param commands 本機玩家在這一場被採用的命令。
     * @param lease 加速的一輪的租約；原速時為 null。
     * @param playMillis 從開局到回到房間的真實時間。
     * @return 證據。
     */
    private fun evidence(
        rule: String,
        matchId: Uuid,
        replay: AutotestReplayFingerprint,
        facts: AutotestReplayFacts,
        commands: List<AdoptedHumanCommand>,
        lease: AutotestPlayLease?,
        playMillis: Long,
    ): AutotestPlayEvidence {
        val round = facts.roundCompletions.single()
        val seats = facts.playerIds.indices
        return AutotestPlayEvidence(
            fixture = AutotestPlayFixture(
                name = FIXTURE,
                version = FIXTURE_VERSION,
                rule = rule,
                seats = facts.playerIds.size,
                seed = SEED_WORD,
                strategies = List(facts.playerIds.size - 1) { DebugScriptedAiStrategy.TSUMOGIRI_KEY },
            ),
            matchId = matchId.toString(),
            replay = replay,
            settlement = AutotestPlaySettlement(kind = checkNotNull(round.classification), scores = seats.map(round.settledScores::getValue)),
            matchResult = AutotestPlayMatchResult(reason = COMPLETED, scores = seats.map(facts.matchCompletions.single().finalScores::getValue)),
            discards = AutotestHumanCommands.discards(commands),
            lease = lease,
            phases = mapOf("playMillis" to playMillis),
        )
    }

    /**
     * 在 [captured] 的伺服器執行緒讀一次牌桌。
     *
     * @param captured 開始時的世界、連線與伺服器。
     * @param tableId 牌桌識別碼。
     * @return 讀到的場地；讀不到時為 null，已記錄。
     */
    private suspend fun AutotestContext.readVenue(captured: AutotestWaitAnchors, tableId: Uuid): VenueSnapshot? {
        val read = awaitServerOutcome(
            operation = "the table",
            captured = captured,
            sample = { VenueSnapshot.read(AutotestWorldServices.services(it), tableId) },
            evaluate = { AutotestWaitOutcome.Ready(it) },
        )
        return when (read) {
            is AutotestWaitResult.Ready -> read.value
            is AutotestWaitResult.Failed -> null.also { check("The table can be read", false, read.reason) }
        }
    }

    /**
     * 把房間改成固定的設定與策略：一局戰，三家 AI 以固定的腳本摸切。
     *
     * - 規則設定換成立直麻將預設的一局戰（[RiichiRuleConfig] 的預設值，[RiichiGameLength.OneGame]），房間原本的立直選項不沿用；
     *   其餘設定沿用目前設定。經過與房間畫面相同的審查，只寫入審查接受的設定。
     * - 每次寫入都綁定 [snapshot] 的房間實例。
     *
     * @param debug 開始時的伺服器的 debug 服務。
     * @param snapshot 開始前讀到的房間。
     * @param playerId 本機玩家，房主。
     * @return 預期寫入後的房間；任一項失敗時為 null，已記錄。
     */
    private suspend fun AutotestContext.prepareRoom(debug: DebugWorldServices, snapshot: Room, playerId: Uuid): Room? {
        val submitted = snapshot.gameConfig.copy(ruleConfig = RiichiRuleConfig(gameLength = RiichiGameLength.OneGame))
        val module = debug.moduleRegistry.getModule(submitted.ruleConfig).id
        if (!check("The fixed settings use the riichi rule", module == RIICHI_RULE_ID, module)) return null
        val review = RoomConfigSubmission.review(submitted, snapshot.gameConfig, debug.configPresentations, debug.moduleRegistry)
        if (!check("The one-hand settings pass the room review", review is RoomConfigSubmission.Result.Accepted, review.toString())) return null
        val config = (review as RoomConfigSubmission.Result.Accepted).config
        val instanceId = snapshot.admission.instanceId
        val written = TableHelperWaits.settingsWriteFailure(config) {
            debug.updateRoomConfig(roomId = snapshot.id, operatorId = playerId, newConfig = config, expectedInstanceId = instanceId)
        }
        if (!check("The room plays a one-hand match", written == null, written)) return null
        for (aiId in snapshot.aiPlayerIds) {
            val outcome = debug.changeAiStrategy(
                roomId = snapshot.id,
                operatorId = playerId,
                targetAiId = aiId,
                strategyKey = DebugScriptedAiStrategy.TSUMOGIRI_KEY,
                expectedInstanceId = instanceId,
            )
            if (!check("AI $aiId plays the fixed script", outcome is Outcome.Success, outcome.toString())) return null
        }
        return snapshot.copy(gameConfig = config, aiPlayerStrategyKeys = snapshot.aiPlayerIds.associateWith { DebugScriptedAiStrategy.TSUMOGIRI_KEY })
    }

    /**
     * 開這一場並等它回到房間。
     *
     * - 兩種模式都讓這張牌桌的 AI 決策不限等待，回到房間之後改回：AI 的結果與等待上限誰先到不影響這一場。卡住由 CI 的時間上限回報。
     * - 加速的一輪在開局之前取得刻速租約（[INTERVAL_NANOS]），閘門是這張牌桌正在推進；兩邊各完成一個加速刻之後才開局，回到房間之後
     *   釋放並確認伺服器改回、用戶端回到原版換算、沒有干擾。原速的一輪不取得租約。
     *
     * @param server 開始時的伺服器。
     * @param world 開始時的伺服器的服務。
     * @param captured 開始時的世界、連線與伺服器。
     * @param room 寫入固定設定後讀回的房間。
     * @param playerId 本機玩家。
     * @param seatOrder 要求的座位順序。
     * @param matchId 預先決定的場次。
     * @param scenario 這一輪的情境。
     * @return 回到的房間與加速的一輪的租約證據（原速時為 null）；失敗時為 null，已記錄。
     */
    private suspend fun AutotestContext.playMatch(
        server: MinecraftServer,
        world: WorldEntryServices,
        captured: AutotestWaitAnchors,
        room: Room,
        playerId: Uuid,
        seatOrder: List<Uuid>,
        matchId: Uuid,
        scenario: AutotestPlayScenario,
    ): Pair<Room, AutotestPlayLease?>? {
        val accelerated = AutotestClientRunner.tickMode() == AutotestTickMode.ACCELERATED
        var lease: AutotestClientTickLease? = null
        var release: AutotestTickLeaseRelease? = null
        val returned = AutotestWorldServices.debug(server).aiDecisionTimeouts.override(room.id, Duration.INFINITE).use {
            try {
                if (accelerated) {
                    val acquisition = acquireTickLease(intervalNanos = INTERVAL_NANOS, gateClosed = { world.advanceManager.isAdvancing(room.id) })
                    val held = acquisition.lease ?: return null.also { check("The tick lease is acquired", false, acquisition.failure) }
                    lease = held
                    val quota = awaitTickLeaseQuota(held, quota = 1) { server.tickCount }
                    if (!check("Both sides complete an accelerated tick before the start", quota == null, quota)) return null
                }
                if (!startFixedMatch(server, room, playerId, seatOrder, matchId)) return null
                if (scenario.failAfterStart) return null.also { check("The injected failure stops the play step after the start", false) }
                awaitReturn(captured, room.id, room, matchId)
            } finally {
                lease?.let { held -> release = withContext(NonCancellable) { releaseTickLease(held) } }
            }
        } ?: return null
        val held = lease ?: return returned to null
        val ended = checkNotNull(release)
        val result = ended.result
        if (!check("The tick lease restores the server's tick rate", result?.outcome == TickLeaseOutcome.RESTORED && result.interference == null, "$result ${ended.failure}")) return null
        val restored = awaitClientRestored(held)
        if (!check("The client converts with the vanilla interval after the lease", restored == null, restored)) return null
        val evidence = AutotestPlayLease(
            baselineIntervalNanos = baselineTickIntervalNanos,
            intervalNanos = INTERVAL_NANOS,
            restore = checkNotNull(result).outcome.name.lowercase().replace('_', '-'),
            interference = result.interference,
            serverCompleted = result.server?.completed ?: 0L,
            clientCompleted = ended.client.completions,
        )
        return returned to evidence
    }

    /**
     * 以固定的種子與座位從 [room] 開這一場，本機玩家一開始就啟用自動操作，確認開局被採用。
     *
     * - 開局的交易在鎖內確認房間仍是 [room]、座位包含每位成員，並把自動操作寫進新的對局；採用就代表三者都已提交。
     * - 不等對局出現在牌桌上：這一場從第一個決策起自動進行，可能在任何取樣之前就打完。座位的實際排列由牌譜確認。
     *
     * @param server 開始時的伺服器。
     * @param room 寫入固定設定後讀回的房間；房間不同時開局被拒。
     * @param playerId 本機玩家。
     * @param seatOrder 要求的座位順序。
     * @param matchId 預先決定的場次。
     * @return 開局被採用時為 true；失敗已記錄。
     */
    private suspend fun AutotestContext.startFixedMatch(
        server: MinecraftServer,
        room: Room,
        playerId: Uuid,
        seatOrder: List<Uuid>,
        matchId: Uuid,
    ): Boolean {
        val outcome = CompletableDeferred<Outcome<Uuid, RoomError>?>()
        val queued = try {
            server.executeDeferred {
                server.playerList.getPlayer(playerId.toJavaUuid())?.let { player ->
                    AutotestWorldServices.services(server).roomService.start(
                        player = player,
                        seatOrder = seatOrder,
                        matchSeed = DebugRoomCommand.matchSeed(SEED_WORD),
                        matchId = matchId,
                        expectedRoom = room,
                        initialAutomaticControls = mapOf(playerId to AutotestServerTable.AUTOMATIC_CONTROLS),
                        outcome = outcome,
                    )
                }
            }
        } catch (rejected: RejectedExecutionException) {
            return check("The fixed match start is queued", false, "The start could not be scheduled: $rejected")
        }
        // 玩家不在伺服器時開局沒有排入，結果不會完成；先確認排入了開局的工作。開局工作失敗時例外往外傳，這一步失敗。
        if (queued.await() == null) return check("The fixed match start is queued", false, "The local player is not on the server")
        val result = outcome.await()
        return check("The fixed match $matchId is adopted with the local player's automatic controls", result == Outcome.Success(room.id), "$result")
    }

    /**
     * 等這一場打完並回到房間，在同一次讀取中確認：房間仍是寫入固定設定的那個實例與成員，最近一場是這一場，而且正常結束。
     *
     * @param captured 開始時的世界、連線與伺服器。
     * @param tableId 牌桌識別碼。
     * @param room 寫入固定設定後讀回的房間。
     * @param matchId 這一場。
     * @return 回到的房間；失敗時為 null，已記錄。
     */
    private suspend fun AutotestContext.awaitReturn(captured: AutotestWaitAnchors, tableId: Uuid, room: Room, matchId: Uuid): Room? {
        val result = awaitServerOutcome(
            operation = "the fixed match $matchId back to the room",
            captured = captured,
            sample = { VenueSnapshot.read(AutotestWorldServices.services(it), tableId) },
            evaluate = { venue ->
                when (val returned = TableHelperWaits.matchReturn(venue, matchId)) {
                    is AutotestWaitOutcome.Ready -> AutotestWaitOutcome.Ready(checkNotNull(venue.room))
                    is AutotestWaitOutcome.Pending -> returned
                    is AutotestWaitOutcome.Failed -> returned
                }
            },
        )
        val returned = when (result) {
            is AutotestWaitResult.Ready -> result.value
            is AutotestWaitResult.Failed -> return null.also { check("The fixed match returns to the room", false, result.reason) }
        }
        val ended = check("The fixed match ends normally", returned.lastMatchResult?.matchId == matchId, "${returned.lastMatchResult}")
        val same = check(
            name = "The table returns to the same room",
            passed = returned.copy(lastMatchId = room.lastMatchId, lastMatchResult = room.lastMatchResult) == room,
            detail = roster(returned),
        )
        return returned.takeIf { ended && same }
    }

    /**
     * 把房間的設定與每個 AI 的策略寫回 [snapshot]，讀回整份確認。
     *
     * - 每次寫入前讀一次牌桌，確認房間的實例與最近一場仍是這一場回來時的值；寫入都綁定那個實例。
     * - 最後讀回整個房間，必須等於這一場回來的房間換回原本的設定與策略，包括最近一場與結果。
     *
     * @param captured 開始時的世界、連線與伺服器。
     * @param debug 開始時的伺服器的 debug 服務。
     * @param snapshot 開始前讀到的房間。
     * @param returned 這一場回到的房間。
     * @param playerId 本機玩家，房主。
     * @return 還原時為 true；失敗已記錄。
     */
    private suspend fun AutotestContext.restoreRoom(captured: AutotestWaitAnchors, debug: DebugWorldServices, snapshot: Room, returned: Room, playerId: Uuid): Boolean {
        val instanceId = returned.admission.instanceId
        suspend fun stillReturned(name: String): Boolean {
            val current = readVenue(captured, returned.id)?.room
            return check(name, current?.admission?.instanceId == instanceId && current.lastMatchId == returned.lastMatchId, current?.let(::roster))
        }
        if (!stillReturned("The room keeps its instance and last match before its settings are restored")) return false
        val written = TableHelperWaits.settingsWriteFailure(snapshot.gameConfig) {
            debug.updateRoomConfig(roomId = snapshot.id, operatorId = playerId, newConfig = snapshot.gameConfig, expectedInstanceId = instanceId)
        }
        if (!check("The room uses its original settings", written == null, written)) return false
        for ((aiId, strategyKey) in snapshot.aiPlayerStrategyKeys) {
            if (!stillReturned("The room keeps its instance and last match before AI $aiId's strategy is restored")) return false
            val outcome = debug.changeAiStrategy(roomId = snapshot.id, operatorId = playerId, targetAiId = aiId, strategyKey = strategyKey, expectedInstanceId = instanceId)
            if (!check("AI $aiId uses its original strategy", outcome is Outcome.Success, outcome.toString())) return false
        }
        val restored = readVenue(captured, snapshot.id)?.room
        val expected = returned.copy(gameConfig = snapshot.gameConfig, aiPlayerStrategyKeys = snapshot.aiPlayerStrategyKeys)
        return check("The room is back to its original settings and strategies", restored == expected, restored?.let(::roster))
    }

    /**
     * 等這一場封存進牌譜，以同一個牌譜 session 讀出。
     *
     * @param captured 開始時的世界、連線與伺服器。
     * @param world 開始時的伺服器的服務。
     * @param matchId 這一場。
     * @return 牌譜文件；沒有封存或讀不到時為 null，已記錄。
     */
    private suspend fun AutotestContext.archivedReplay(captured: AutotestWaitAnchors, world: WorldEntryServices, matchId: Uuid): JsonObject? {
        val sessionId = world.historyWriter.currentSessionId ?: return null.also { check("The fixed match is archived", false, "No history session") }
        val archived = awaitOutcome("the archive of $matchId", captured) {
            when (val outcome = AutotestReplayArchive.archiveOutcome(world, matchId, sessionId)) {
                AutotestArchiveOutcome.Pending -> AutotestWaitOutcome.Pending("Not archived yet")
                AutotestArchiveOutcome.Archived -> AutotestWaitOutcome.Ready(Unit)
                else -> AutotestWaitOutcome.Failed(outcome.toString())
            }
        }
        if (!check("The fixed match is archived", archived is AutotestWaitResult.Ready, (archived as? AutotestWaitResult.Failed)?.reason)) return null
        return when (val read = awaitOutcome("the replay document of $matchId", captured) { AutotestReplayArchive.readDocument(world, matchId, sessionId) }) {
            is AutotestWaitResult.Ready -> read.value.also { check("The replay of the fixed match can be read", true) }
            is AutotestWaitResult.Failed -> null.also { check("The replay of the fixed match can be read", false, read.reason) }
        }
    }

    /**
     * 檢查牌譜記下的這一場：四家照要求的順序入座，恰好一局而且荒牌流局，正常結束，本機至少打出一張牌，兩組分數都涵蓋四家。
     *
     * @param facts 牌譜事實。
     * @param room 開局時的房間。
     * @param seatOrder 要求的座位順序。
     */
    private fun AutotestContext.checkFacts(facts: AutotestReplayFacts, room: Room, seatOrder: List<Uuid>) {
        val seats = room.playerIds.indices.toSet()
        check("The replay seats every member in the requested order", facts.playerIds == seatOrder, "${facts.playerIds}, requested $seatOrder")
        check("The replay has exactly one round", facts.roundCount == 1 && facts.roundCompletions.size == 1, "${facts.roundCount} rounds, ${facts.roundCompletions.size} completions")
        check("The round ends in an exhaustive draw", facts.roundCompletions.singleOrNull()?.classification == AutotestReplayFacts.EXHAUSTIVE_DRAW, "${facts.roundCompletions}")
        check("The round settles every seat", facts.roundCompletions.singleOrNull()?.settledScores?.keys == seats, "${facts.roundCompletions}")
        check("The match completes once and is not aborted", facts.matchCompletions.size == 1 && facts.abortCount == 0, "${facts.matchCompletions.size} completions, ${facts.abortCount} aborts")
        check("The match records a final score for every seat", facts.matchCompletions.singleOrNull()?.finalScores?.keys == seats, "${facts.matchCompletions}")
        check("The local player discards at least once", facts.discards.any { it.seat == SEAT }, "${facts.discards.size} discards")
    }

    /**
     * 房間的實例、房主、成員與策略，供失敗時寫出。
     *
     * @param room 房間。
     * @return 說明文字。
     */
    private fun roster(room: Room): String = "instance ${room.admission.instanceId}, host ${room.hostId}, members ${room.playerIds}, " +
        "strategies ${room.aiPlayerStrategyKeys}, last match ${room.lastMatchId}"
}

/**
 * 替本機玩家開啟自動摸切、自動和牌與不吃碰槓，之後本機玩家不需要任何操作，每一局都以和牌或流局結束。
 *
 * @param tableId 本機玩家所在的牌桌。
 * @return 全部開啟時為 true。失敗時已記錄。
 */
internal suspend fun AutotestContext.enableAutomaticPlay(tableId: Uuid): Boolean {
    val controls = GlobalContext.get().get<ClientAutomaticControlStateStore>()
    val received = waitUntil { controls.snapshot()?.gameId == tableId.toString() }
    if (!check("The seated player receives the table's automatic controls with the view", received)) return false
    for (control in AUTOMATIC_CONTROLS) {
        // 同一時間只能有一個更新要求在等伺服器回覆，等前一個生效再送下一個。
        runClientCommand("mahjongcraft_client automatic_control $control on")
        // 指令在用戶端立即送出要求；伺服器回覆或要求失效時才清掉，之後的狀態就是這次要求的結果。
        if (!waitUntil { controls.pendingRequest() == null }) return false
        val enabled = controls.snapshot()?.enabledControlIds.orEmpty()
        if (!check("Automatic control $control is on", control in enabled, "enabled $enabled for ${controls.snapshot()?.gameId}")) return false
    }
    return true
}

/** 替本機玩家開啟的自動操作：自動摸切、自動和牌、不吃碰槓。 */
private val AUTOMATIC_CONTROLS = listOf("mahjongcraft:auto_tsumogiri", "mahjongcraft:auto_win", "mahjongcraft:decline_calls")
