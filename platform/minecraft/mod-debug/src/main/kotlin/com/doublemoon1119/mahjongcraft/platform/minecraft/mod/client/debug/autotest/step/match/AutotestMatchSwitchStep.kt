package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableController
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableControllerState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitMatchReturn
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.awaitWhileMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.checkHandOrderAtRest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endRoundByCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.holdLocalTurn
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.isGameReady
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.isTableBusy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.VenueSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongSoundTimelineEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningWallState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugTablePresentationGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.room.DebugRoomCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigVariantResolver
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import java.util.UUID
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

/**
 * 同一張牌桌換成新的一場時，舊場留下的呈現不落到新場上。
 *
 * - 輪到本機玩家動作時，關上牌桌的呈現等待點但只停下流局結算，以帶選項的開發指令強制結束舊場這一局，讓它的結算呈現停在確認場次之前；
 *   之後等待點改為停下所有工作。並把桌子的兩條呈現時間軸延到很久以後，代表舊場還在播的長演出。
 * - 中止舊場、回到房間後，以舊場的表演識別碼在桌旁擺一個很久以後才播放的演出實體，代表中止清理沒趕上而留下的舊場演出；
 *   舊場已不在場地，它在新的一場開始之前就移除。
 * - 新的一場關掉砌牌牆，開局沒有實體牌牆。
 * - 新場的座位工作（開局的第一個項目）停在等待點時，新開局還沒重設桌子：桌子仍呈現舊場，整桌忙碌。
 * - 只放行舊場的工作，它略過，不破壞等待中的新開局。
 * - 放行新場後，牌牆結果是沒有實體牌牆；桌子已改記新場，舊場延長的期限都已清除。新場照常開局到可以操作。
 * - 新場發牌生成第一張牌之前，在那張牌的 UUID 上放一張屬於舊場的牌：放置當下它確實在世界中，之後被這次生成移除，同一個
 *   UUID 是屬於新場、牌 ID 相同而且看得見的牌。
 * - 新場開局後，本人手牌的排列取自屬於新場的時間軸，與實際牌位都符合快照，見 [checkHandOrderAtRest]。
 * - 結束前中止新場，還原房間原本的設定再開一場，確認照常開局。
 * - 本機玩家每一場都坐回被中止那一場的起家座位。
 * - 步驟結束時（包括檢查失敗而提早結束時）中止牌桌上的對局，讓共用牌桌回到房間；已記下原本的設定時一併還原。
 *   之後的步驟不依賴這一步留下的對局。程式例外中斷時只放行等待點，不做這個收尾。
 */
internal object AutotestMatchSwitchStep : AutotestStep {
    override val id: String = "match-switch"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("A game is ready at the table", context.ensureGameRunning())) {
            tableId?.let { context.restoreTable(it, original = null) }
            return
        }
        checkNotNull(tableId)
        var original: GameConfig? = null
        val gate = AutotestWorldServices.debug().presentationGate
        val dealOccupant = AutotestWorldServices.debug().dealOccupant
        val switched = try {
            context.switchMatch(tableId, gate) { original = it }
        } finally {
            gate.open(tableId)
            withContext(NonCancellable) { context.onServer { _ -> dealOccupant.disarm() } }
        }
        if (switched) context.restartWithOriginalSettings(tableId, checkNotNull(original))
        context.restoreTable(tableId, original)
    }

    /**
     * 在關上的牌桌上換場並檢查舊場的呈現不落到新場。
     *
     * @param tableId 牌桌識別碼。
     * @param gate 這張牌桌的等待點，在這裡關上。
     * @param rememberSettings 舊場中止、回到房間後，收到房間改設定前的原本設定。
     * @return 新場開局完成時為 true。
     */
    private suspend fun AutotestContext.switchMatch(tableId: Uuid, gate: DebugTablePresentationGate, rememberSettings: (GameConfig) -> Unit): Boolean {
        // 停在本機玩家這一輪，對局在強制結束之前不會自己前進。
        val old = (holdLocalTurn() ?: return false).use {
            val old = checkNotNull(AutotestWorldServices.services().gameRepository.getGame(tableId))
            // 只停下結算，強制結束之前的其他呈現照常進行，桌子不會因此忙碌而拒絕強制結束。
            gate.close(tableId, operations = setOf(DRAW_OPERATION))
            if (!endRoundByCommand(options = "[combo=1]")) return false
            old
        }
        val oldHeld = awaitWhileMatchAt("A presentation of the old match waits before its check", tableId, old.matchId) {
            gate.held(tableId).any { it.matchId == old.matchId && it.operation == DRAW_OPERATION }
        }
        if (!oldHeld) return false
        gate.close(tableId)
        val stretch = onServer { server ->
            val state = tableState(server, tableId) ?: return@onServer null
            val until = server.overworld().gameTime + STRETCHED_TICKS
            state.extendPresentationUntil(until)
            state.extendContinuingWinPresentationUntil(until)
            state.presentedMatchId to until
        }
        if (!check("The table presents the old match", stretch?.first == old.matchId, "presented ${stretch?.first}")) return false
        val stretchedUntil = checkNotNull(stretch).second
        val oldKey = onServer { _ -> AutotestWorldServices.services().activeTablePresentations.current(tableId) }
        if (!check("The old match has a presentation key", oldKey != null)) return false

        // 強制結束已改過對局，中止以目前的對局為依據。
        val current = AutotestWorldServices.services().gameRepository.getGame(tableId)
        if (!check("The old match is still at the table", current?.matchId == old.matchId)) return false
        val aborted = AutotestWorldServices.debug().gameAbort.abort(expectedGame = checkNotNull(current), reasonId = ABORT_REASON_ID, diagnostic = "Autotest switches matches")
        if (!check("The old match is aborted", aborted)) return false
        if (!awaitMatchReturn(tableId, old.matchId)) return false
        waitTicks(SETTLE_TICKS)
        val leftover = onServer { server -> spawnLeftoverPresentation(server, tableId, checkNotNull(oldKey)) }
        if (!check("A leftover presentation of the old match is placed at the table", leftover != null)) return false
        // 牌桌是房間時，伺服器下一次整理牌桌就移除舊場的殘留呈現；牌桌不再是那一場回來的房間時不會再移除。
        val leftoverRemoved = awaitServerOutcome(
            operation = "the removal of the old match's leftover presentation",
            sample = { server -> (server.overworld().getEntity(checkNotNull(leftover)) == null) to VenueSnapshot.read(AutotestWorldServices.services(server), tableId) },
            evaluate = { (removed, venue) ->
                when {
                    removed -> AutotestWaitOutcome.Ready(Unit)
                    venue.game != null || venue.room?.lastMatchId != old.matchId -> AutotestWaitOutcome.Failed("The table is no longer the old match's room: $venue")
                    else -> AutotestWaitOutcome.Pending("still placed")
                }
            },
        )
        val removedDetail = (leftoverRemoved as? AutotestWaitResult.Failed)?.reason
        if (!check("A leftover presentation of the old match is removed once the table is a room", leftoverRemoved is AutotestWaitResult.Ready, removedDetail)) return false
        val settings = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig
        if (!check("The room has its settings", settings != null)) return false
        rememberSettings(checkNotNull(settings))
        if (!configureWalls(tableId, buildsWall = false)) return false
        val (seat, newMatchId) = startMatchAtSeatOf(current) ?: return false

        val newHeld = awaitWhileMatchAt("The seats of the new match wait before their check", tableId, newMatchId) {
            gate.held(tableId).any { it.matchId == newMatchId && it.operation == SEAT_OPERATION }
        }
        if (!newHeld) return false
        if (!checkOpeningWaits(tableId, old.matchId, stretchedUntil, "while the new opening waits")) return false

        gate.release(tableId, old.matchId)
        // 放行在同一次呼叫內移除舊場停下的工作，不需要等。
        if (!check("The old presentation resumes", gate.held(tableId).none { it.matchId == old.matchId })) return false
        waitTicks(SETTLE_TICKS)
        if (!checkOpeningWaits(tableId, old.matchId, stretchedUntil, "after the old presentation resumes")) return false

        AutotestWorldServices.debug().dealOccupant.arm(tableId = tableId, matchId = newMatchId, occupantMatchId = old.matchId)
        gate.open(tableId)
        if (!awaitWhileMatchAt("The new match settles its opening wall", tableId, newMatchId) { openingWall(tableId, newMatchId) != OpeningWallState.Pending }) return false
        val wall = openingWall(tableId, newMatchId)
        if (!check("The new match opens without a physical wall", wall == OpeningWallState.NoWall, "wall $wall")) return false
        if (!checkTableResetFor(tableId, newMatchId, stretchedUntil)) return false

        if (!awaitWhileMatchAt("The new match opens and can take the next action", tableId, newMatchId) { isGameReady() }) return false
        if (!checkDealOccupantReplaced(newMatchId)) return false
        if (checkHandOrderAtRest("in the new match", requireTimeline = true) == null) return false
        if (!checkSeat(tableId, seat)) return false
        val presented = onServer { server -> tableState(server, tableId)?.presentedMatchId }
        return check("The table presents the new match after its opening", presented == newMatchId, "presented $presented")
    }

    /**
     * 新場發牌前放在一張牌 UUID 上的舊場牌被移除，同一個 UUID 換成新場看得見的那張牌。
     *
     * @param newMatchId 新場次。
     * @return 檢查通過時為 true。
     */
    private suspend fun AutotestContext.checkDealOccupantReplaced(newMatchId: Uuid): Boolean {
        val placed = AutotestWorldServices.debug().dealOccupant.placed
        if (!check("An old-match tile occupies a dealt tile's UUID before it spawns", placed?.inWorld == true, "placed $placed")) return false
        val occupant = checkNotNull(placed).occupant
        val result = onServer { server ->
            val tile = server.overworld().getEntity(occupant.uuid) as? MahjongTileEntity
            listOf(
                occupant.isRemoved,
                tile !== occupant && tile?.managedMatchId == newMatchId,
                tile?.logicalTileId == placed.tileId,
                tile?.isInvisible == false,
            )
        }
        return check("The dealt tile replaces the old-match tile with the same UUID", result.all { it }, "removed, new match, tile id, visible: $result")
    }

    /**
     * 中止目前這一場，還原房間原本的設定後再開一場，確認照常開局。
     *
     * @param tableId 牌桌識別碼。
     * @param original 房間原本的設定。
     */
    private suspend fun AutotestContext.restartWithOriginalSettings(tableId: Uuid, original: GameConfig) {
        val current = AutotestWorldServices.services().gameRepository.getGame(tableId)
        if (!check("The wall-less match is at the table", current != null)) return
        val aborted = AutotestWorldServices.debug().gameAbort.abort(expectedGame = checkNotNull(current), reasonId = ABORT_REASON_ID, diagnostic = "Autotest restores the settings")
        if (!check("The wall-less match is aborted", aborted)) return
        if (!awaitMatchReturn(tableId, current.matchId)) return
        if (!restoreSettings(tableId, original)) return
        val (seat, matchId) = startMatchAtSeatOf(current) ?: return
        if (!awaitWhileMatchAt("A match with the original settings opens and can take the next action", tableId, matchId) { isGameReady() }) return
        checkSeat(tableId, seat)
    }

    /**
     * 讓共用牌桌回到房間：中止牌桌上還在的對局。已記下原本的設定而房間設定不同時改回原本的設定。
     *
     * @param tableId 牌桌識別碼。
     * @param original 房間原本的設定。還沒記下時為 null。
     */
    private suspend fun AutotestContext.restoreTable(tableId: Uuid, original: GameConfig?) {
        val inRoom = endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the match switch")
        if (!check("The table is a room at the end of the step", inRoom)) return
        if (original != null && AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig != original) restoreSettings(tableId, original)
    }

    /**
     * 以房主身分把房間改回 [original]。
     *
     * @param tableId 牌桌識別碼。
     * @param original 房間原本的設定。
     * @return 房間已套用時為 true。
     */
    private suspend fun AutotestContext.restoreSettings(tableId: Uuid, original: GameConfig): Boolean = applyRoomSettings(tableId, original, "The room uses its original settings")

    /**
     * 以房主身分把房間換成砌牌牆與否符合 [buildsWall] 的第一個日麻玩法。
     *
     * 日麻不砌牌牆時固定搭配其他設定組成一個玩法，所以依房間設定頁的玩法選擇換整組設定，不單改牌牆。
     *
     * @param tableId 牌桌識別碼。
     * @param buildsWall 是否砌牌牆。
     * @return 房間已套用時為 true。
     */
    private suspend fun AutotestContext.configureWalls(tableId: Uuid, buildsWall: Boolean): Boolean {
        val current = checkNotNull(AutotestWorldServices.services().roomRepository.getRoom(tableId)).gameConfig
        if (!check("The table plays riichi", current.ruleConfig is RiichiRuleConfig, current.ruleConfig::class.simpleName)) return false
        val definition = checkNotNull(GlobalContext.get().get<GameConfigPresentationRegistry>().find(RiichiRuleModuleIds.RIICHI))
        val config = GameConfigVariantResolver.options(definition)
            .map { variant -> GameConfigVariantResolver.apply(definition, current, variant.id) }
            .firstOrNull { (it.ruleConfig as RiichiRuleConfig).buildsWall == buildsWall }
        if (!check("A riichi variant builds walls: $buildsWall", config != null)) return false
        val playerId = checkNotNull(client.player).uuid
        val job = onServer { server -> AutotestWorldServices.services(server).roomService.updateConfig(checkNotNull(server.playerList.getPlayer(playerId)), checkNotNull(config)) }
        if (!awaitJob("The settings request finishes", job)) return false
        val builds = roomBuildsWall(tableId)
        return check("The room builds walls: $buildsWall", builds == buildsWall, "room builds walls: $builds")
    }

    /**
     * 房間目前是否砌牌牆。
     *
     * @param tableId 牌桌識別碼。
     * @return 房間的砌牌牆設定。沒有房間或不是日麻時為 null。
     */
    private suspend fun roomBuildsWall(tableId: Uuid): Boolean? {
        val rule = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig?.ruleConfig
        return (rule as? RiichiRuleConfig)?.buildsWall
    }

    /**
     * 以房主身分開下一場，本機玩家坐回 [previous] 中自己的起家座位。
     *
     * @param previous 剛中止的那一場，中止前讀到的對局。
     * @return 開局的工作完成、牌桌上是要求的那一場時為要求的座位與那一場的場次。本機玩家不在 [previous] 中、牌桌不是房間、開局沒排入、
     *   沒完成或牌桌上不是那一場時記錄失敗並回傳 null。
     */
    private suspend fun AutotestContext.startMatchAtSeatOf(previous: Game): Pair<Int, Uuid>? {
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val seat = previous.tableState.players.firstOrNull { it.id == playerId }?.initialSeatIndex
        if (!check("The player sits in the aborted match", seat != null) || seat == null) return null
        val tableId = previous.id
        val room = AutotestWorldServices.services().roomRepository.getRoom(tableId)
        if (!check("The table is a room before the start", room != null) || room == null) return null
        val matchId = Uuid.random()
        val started = onServer { server ->
            server.playerList.getPlayer(playerId.toJavaUuid())?.let { player ->
                AutotestWorldServices.services(server).roomService.start(
                    player = player,
                    seatOrder = DebugRoomCommand.seatOrder(room.playerIds, playerId, seat),
                    matchId = matchId,
                    expectedRoom = room,
                )
            }
        }
        if (!awaitJob("The match start at seat $seat finishes", started)) return null
        val committed = AutotestWorldServices.services().gameRepository.getGame(tableId)?.matchId
        return (seat to matchId).takeIf { check("The requested match is at the table", committed == matchId, "match $committed") }
    }

    /**
     * 檢查本機玩家在牌桌目前這一場的起家座位是 [seat]。
     *
     * @param tableId 牌桌識別碼。
     * @param seat 要求的座位。
     * @return 坐在 [seat] 時為 true。
     */
    private suspend fun AutotestContext.checkSeat(tableId: Uuid, seat: Int): Boolean {
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val players = AutotestWorldServices.services().gameRepository.getGame(tableId)?.tableState?.players
        val seated = players?.firstOrNull { it.id == playerId }?.initialSeatIndex
        return check("The new match seats the player at seat $seat, as in the aborted match", seated == seat, "seat $seated")
    }

    /**
     * 檢查新場的開局還在等待點上時，桌子還沒有被重設：
     *
     * - 仍呈現舊場。
     * - 舊場延長的整桌期限與連莊演出期限都沒有被清除或縮短。
     * - 整桌仍忙碌。
     *
     * @param tableId 牌桌識別碼。
     * @param oldMatchId 舊場的場次。
     * @param stretchedUntil 舊場延長到的期限。
     * @param moment 檢查時機，用於檢查名稱。
     * @return 通過時為 true。
     */
    private suspend fun AutotestContext.checkOpeningWaits(tableId: Uuid, oldMatchId: Uuid, stretchedUntil: Long, moment: String): Boolean {
        val snapshot = onServer { server ->
            val state = tableState(server, tableId)
            OpeningWaitSnapshot(
                presentedMatchId = state?.presentedMatchId,
                busyUntil = state?.presentationBusyUntilGameTime,
                continuingWinBusyUntil = state?.continuingWinPresentationBusyUntilGameTime,
            )
        }
        if (!check("The table still presents the old match $moment", snapshot.presentedMatchId == oldMatchId, "presented ${snapshot.presentedMatchId}")) return false
        val deadlinesKept = (snapshot.busyUntil ?: 0L) >= stretchedUntil && (snapshot.continuingWinBusyUntil ?: 0L) >= stretchedUntil
        if (!check("The deadlines the old match stretched are kept $moment", deadlinesKept, snapshot.toString())) return false
        return check("The new match keeps the table busy $moment", isTableBusy())
    }

    /**
     * 新場開局等待時的桌況。
     *
     * @property presentedMatchId 桌子呈現的場次。
     * @property busyUntil 整桌期限。
     * @property continuingWinBusyUntil 連莊演出期限。
     */
    private data class OpeningWaitSnapshot(
        val presentedMatchId: Uuid?,
        val busyUntil: Long?,
        val continuingWinBusyUntil: Long?,
    )

    /**
     * 檢查桌子已改記新場，舊場延長的期限都已清除。新場的發牌可能已立即把整桌時間軸延到自己的翻牌結束，那遠早於舊場延長的期限。
     *
     * @param tableId 牌桌識別碼。
     * @param matchId 新場的場次。
     * @param stretchedUntil 舊場延長到的期限。
     * @return 通過時為 true。
     */
    private suspend fun AutotestContext.checkTableResetFor(tableId: Uuid, matchId: Uuid, stretchedUntil: Long): Boolean {
        val snapshot = onServer { server -> tableState(server, tableId)?.let { Triple(it.presentedMatchId, it.presentationBusyUntilGameTime, it.continuingWinPresentationBusyUntilGameTime) } }
        val reset = snapshot != null && snapshot.first == matchId && snapshot.second < stretchedUntil && snapshot.third == 0L
        return check("The table presents only the new match after its opening resets the table", reset, snapshot.toString())
    }

    /**
     * 牌桌目前開局在 [matchId] 這一場時的牌牆狀態。
     *
     * @param tableId 牌桌識別碼。
     * @param matchId 查詢的場次。
     * @return 牌牆狀態。目前的開局不屬於這一場時為 null。
     */
    private suspend fun AutotestContext.openingWall(tableId: Uuid, matchId: Uuid): OpeningWallState? = onServer { server ->
        AutotestWorldServices.services(server).openingControls.wallState(tableId, matchId)
    }

    /**
     * 在牌桌旁擺一個屬於這張桌子、很久以後才播放的聲音時間線。
     *
     * @param server 伺服器。
     * @param tableId 牌桌識別碼。
     * @param key 聲音時間線帶的表演識別碼。
     * @return 擺好的實體識別碼。沒有擺好時為 null。
     */
    private fun spawnLeftoverPresentation(server: MinecraftServer, tableId: Uuid, key: Uuid): UUID? {
        val level = server.overworld()
        val entity = MahjongSoundTimelineEntity(type = ModEntities.mahjongSoundTimeline, world = level).apply {
            val position = Vec3.atCenterOf(AutotestTable.POSITION)
            moveTo(position.x, position.y + 1.0, position.z, 0f, 0f)
            configure(tableId = tableId, soundId = LEFTOVER_SOUND_ID, volume = 1f, pitch = 1f, playAtGameTime = level.gameTime + STRETCHED_TICKS)
            bindPresentation(key)
        }
        return entity.uuid.takeIf { level.addFreshEntity(entity) }
    }

    /**
     * 伺服器上牌桌的控制器狀態。
     *
     * @param server 伺服器。
     * @param tableId 牌桌識別碼。
     * @return 控制器狀態。找不到這張牌桌時為 null。
     */
    private fun tableState(server: MinecraftServer, tableId: Uuid): MahjongTableControllerState? = (server.overworld().getBlockEntity(AutotestTable.POSITION) as? MahjongTableController)?.mahjongTableState?.takeIf { it.tableId == tableId }

    /** 新場座位工作在等待點上的操作名稱，是開局的第一個項目。 */
    private const val SEAT_OPERATION = "publishGameStarted"

    /** 舊場強制結束後，停在等待點的流局結算呈現工作。 */
    private const val DRAW_OPERATION = "publishExhaustiveDrawSettlement"

    /** 這個步驟中止舊場使用的原因。不是正式原因，訊息與牌譜顯示為未知原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_match_switch"

    /** 留下的演出實體排定播放的聲音。 */
    private const val LEFTOVER_SOUND_ID = "mahjongcraft:tile.draw_land"

    /** 延長時間軸的遊戲刻數，遠長於這個步驟的時限。 */
    private const val STRETCHED_TICKS = 72_000L

    /** 放行舊場工作後，讓它在主執行緒跑完的遊戲刻數。 */
    private const val SETTLE_TICKS = 5
}
