@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInRuleModuleIds
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.MahjongTableController
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.MahjongTableControllerState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongSoundTimelineEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugTablePresentationGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigVariantResolver
import net.minecraft.server.MinecraftServer
import net.minecraft.world.phys.Vec3
import org.koin.core.context.GlobalContext
import java.util.UUID
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 同一張牌桌換成新的一場時，舊場留下的呈現不落到新場上。
 *
 * - 關上牌桌的呈現等待點，讓舊場的一份呈現工作停在確認場次之前，並把桌子的兩條呈現時間軸延到很久以後，代表舊場還在播的長演出。
 * - 中止舊場、回到房間後，在桌旁擺一個屬於這張桌子、很久以後才播放的演出實體，代表中止清理沒趕上而留下的舊場演出。
 * - 新的一場關掉砌牌牆，開局沒有牌牆段，由發牌段開啟同批開局。
 * - 新場的開局註冊完、第一份開局工作停下時，桌子應已改記新場，兩條時間軸都歸零，留下的演出實體已移除，最新的開局批次屬於新場。
 * - 放行舊場的工作後它略過，時間軸與場次維持新場的樣子。最後放行新場，新場照常開局到可以操作。
 * - 結束前中止新場，還原房間原本的設定再開一場，確認照常開局。
 * - 本機玩家每一場都坐回被中止那一場的起家座位。
 * - 步驟結束時（包括檢查失敗而提早結束時）中止牌桌上的對局，讓共用牌桌回到房間；已記下原本的設定時一併還原。
 *   之後的步驟不依賴這一步留下的對局。程式例外中斷時只放行等待點，不做這個收尾。
 */
internal object AutotestMatchSwitchStep : AutotestStep {
    override val id: String = "match-switch"

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("A game is ready at the table", context.ensureGameRunning())) {
            tableId?.let { context.restoreTable(it, original = null) }
            return
        }
        checkNotNull(tableId)
        var original: GameConfig? = null
        val gate = AutotestWorldServices.debug().presentationGate
        gate.close(tableId)
        val switched = try {
            context.switchMatch(tableId, gate) { original = it }
        } finally {
            gate.open(tableId)
        }
        if (switched) context.restartWithOriginalSettings(tableId, checkNotNull(original))
        context.restoreTable(tableId, original)
    }

    /**
     * 在關上的牌桌上換場並檢查舊場的呈現不落到新場。
     *
     * @param tableId 牌桌識別碼。
     * @param gate 已關上這張牌桌的等待點。
     * @param rememberSettings 舊場中止、回到房間後，收到房間改設定前的原本設定。
     * @return 新場開局完成時為 true。
     */
    private suspend fun AutotestContext.switchMatch(tableId: Uuid, gate: DebugTablePresentationGate, rememberSettings: (GameConfig) -> Unit): Boolean {
        val old = checkNotNull(AutotestWorldServices.services().gameRepository.getGame(tableId))
        if (!runCheckedCommand("mahjongcraft debug round combo 1")) return false
        val oldHeld = waitUntil(SYNC_TIMEOUT) { gate.held(tableId).any { it.matchId == old.matchId } }
        if (!check("A presentation of the old match waits before its check", oldHeld, gate.held(tableId).toString())) return false
        val stretched = onServer { server ->
            val state = tableState(server, tableId) ?: return@onServer null
            val until = server.overworld().gameTime + STRETCHED_TICKS
            state.extendPresentationUntil(until)
            state.extendContinuingWinPresentationUntil(until)
            state.presentedMatchId
        }
        if (!check("The table presents the old match", stretched == old.matchId, "presented $stretched")) return false

        // 本場數指令已改過對局，中止以目前的對局為依據。
        val current = AutotestWorldServices.services().gameRepository.getGame(tableId)
        if (!check("The old match is still at the table", current?.matchId == old.matchId)) return false
        val aborted = AutotestWorldServices.debug().gameAbort.abort(expectedGame = checkNotNull(current), reasonId = ABORT_REASON_ID, diagnostic = "Autotest switches matches")
        if (!check("The old match is aborted", aborted)) return false
        val room = waitUntil(SYNC_TIMEOUT) { AutotestWorldServices.services().roomRepository.getRoom(tableId) != null }
        if (!check("The table returns to its room", room)) return false
        waitTicks(SETTLE_TICKS)
        val leftover = onServer { server -> spawnLeftoverPresentation(server, tableId) }
        if (!check("A leftover presentation of the old match stays at the table", leftover != null)) return false
        val settings = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig
        if (!check("The room has its settings", settings != null)) return false
        rememberSettings(checkNotNull(settings))
        if (!configureWalls(tableId, buildsWall = false)) return false
        val seat = startMatchAtSeatOf(current) ?: return false

        val newHeld = waitUntil(READY_TIMEOUT) { gate.held(tableId).any { it.matchId != old.matchId } }
        if (!check("The first opening work of the new match waits before its check", newHeld, gate.held(tableId).toString())) return false
        val newMatchId = gate.held(tableId).first { it.matchId != old.matchId }.matchId
        val committed = AutotestWorldServices.services().gameRepository.getGame(tableId)?.matchId
        if (!check("The waiting opening belongs to the committed match", committed == newMatchId, "committed $committed")) return false
        if (!checkTableResetFor(tableId, newMatchId, "after the new opening registers")) return false
        val leftoverRemoved = onServer { server -> server.overworld().getEntity(checkNotNull(leftover)) == null }
        if (!check("The new opening removes the leftover presentation", leftoverRemoved)) return false
        if (!check("The new match keeps the table busy while its opening waits", isTableBusy())) return false
        val newOperations = gate.held(tableId).filter { it.matchId == newMatchId }.map { it.operation }
        val wallless = "publishWallStructure" !in newOperations && "publishInitialDeal" in newOperations
        if (!check("The new match opens without a wall stage", wallless, newOperations.toString())) return false
        val batch = AutotestWorldServices.services().openingPresentationOperations.latestTicket(tableId)
        if (!check("The deal opens the new match's opening batch", batch?.matchId == newMatchId, batch.toString())) return false

        gate.release(tableId, old.matchId)
        val oldResumed = waitUntil(SYNC_TIMEOUT) { gate.held(tableId).none { it.matchId == old.matchId } }
        if (!check("The old presentation resumes", oldResumed)) return false
        waitTicks(SETTLE_TICKS)
        if (!checkTableResetFor(tableId, newMatchId, "after the old presentation resumes")) return false

        gate.open(tableId)
        if (!check("The new match opens and can take the next action", waitUntil(READY_TIMEOUT) { isGameReady() })) return false
        if (!checkSeat(tableId, seat)) return false
        val presented = onServer { server -> tableState(server, tableId)?.presentedMatchId }
        return check("The table presents the new match after its opening", presented == newMatchId, "presented $presented")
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
        if (!check("The table returns to its room again", waitUntil(SYNC_TIMEOUT) { AutotestWorldServices.services().roomRepository.getRoom(tableId) != null })) return
        if (!restoreSettings(tableId, original)) return
        val seat = startMatchAtSeatOf(current) ?: return
        if (!check("A match with the original settings opens and can take the next action", waitUntil(READY_TIMEOUT) { isGameReady() })) return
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
    private suspend fun AutotestContext.restoreSettings(tableId: Uuid, original: GameConfig): Boolean {
        val playerId = checkNotNull(client.player).uuid
        onServer { server -> AutotestWorldServices.services(server).roomService.updateConfig(checkNotNull(server.playerList.getPlayer(playerId)), original) }
        val applied = waitUntil(SYNC_TIMEOUT) { AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig == original }
        return check("The room uses its original settings", applied)
    }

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
        val definition = checkNotNull(GlobalContext.get().get<GameConfigPresentationRegistry>().find(BuiltInRuleModuleIds.RIICHI))
        val config = GameConfigVariantResolver.options(definition)
            .map { variant -> GameConfigVariantResolver.apply(definition, current, variant.id) }
            .firstOrNull { (it.ruleConfig as RiichiRuleConfig).buildsWall == buildsWall }
        if (!check("A riichi variant builds walls: $buildsWall", config != null)) return false
        val playerId = checkNotNull(client.player).uuid
        onServer { server -> AutotestWorldServices.services(server).roomService.updateConfig(checkNotNull(server.playerList.getPlayer(playerId)), checkNotNull(config)) }
        val applied = waitUntil(SYNC_TIMEOUT) { roomBuildsWall(tableId) == buildsWall }
        return check("The room builds walls: $buildsWall", applied, "room builds walls: ${roomBuildsWall(tableId)}")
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
     * @return 已送出開局要求時為要求的座位。本機玩家不在 [previous] 中或指令失敗時記錄失敗並回傳 null。
     */
    private suspend fun AutotestContext.startMatchAtSeatOf(previous: Game): Int? {
        val playerId = checkNotNull(client.player).uuid.toKotlinUuid()
        val seat = previous.tableState.players.firstOrNull { it.id == playerId }?.initialSeatIndex
        if (!check("The player sits in the aborted match", seat != null) || seat == null) return null
        return seat.takeIf { runCheckedCommand("mahjongcraft debug room start $it") }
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
     * 檢查桌子已改記新場，兩條時間軸都沒有舊場留下的期限。
     *
     * @param tableId 牌桌識別碼。
     * @param matchId 新場的場次。
     * @param moment 檢查時機，用於檢查名稱。
     * @return 通過時為 true。
     */
    private suspend fun AutotestContext.checkTableResetFor(tableId: Uuid, matchId: Uuid, moment: String): Boolean {
        val snapshot = onServer { server -> tableState(server, tableId)?.let { Triple(it.presentedMatchId, it.presentationBusyUntilGameTime, it.continuingWinPresentationBusyUntilGameTime) } }
        val reset = snapshot != null && snapshot.first == matchId && snapshot.second == 0L && snapshot.third == 0L
        return check("The table presents only the new match $moment", reset, snapshot.toString())
    }

    /**
     * 在牌桌旁擺一個屬於這張桌子、很久以後才播放的聲音時間線。
     *
     * @param server 伺服器。
     * @param tableId 牌桌識別碼。
     * @return 擺好的實體識別碼。沒有擺好時為 null。
     */
    private fun spawnLeftoverPresentation(server: MinecraftServer, tableId: Uuid): UUID? {
        val level = server.overworld()
        val entity = MahjongSoundTimelineEntity(world = level).apply {
            val position = Vec3.atCenterOf(AutotestTable.POSITION)
            moveTo(position.x, position.y + 1.0, position.z, 0f, 0f)
            configure(tableId = tableId, soundId = LEFTOVER_SOUND_ID, volume = 1f, pitch = 1f, playAtGameTime = level.gameTime + STRETCHED_TICKS)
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

    /** 這個步驟中止舊場使用的原因。不是正式原因，訊息與牌譜顯示為未知原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_match_switch"

    /** 留下的演出實體排定播放的聲音。 */
    private const val LEFTOVER_SOUND_ID = "mahjongcraft:tile.draw_land"

    /** 延長時間軸的遊戲刻數，遠長於這個步驟的時限。 */
    private const val STRETCHED_TICKS = 72_000L

    /** 放行舊場工作後，讓它在主執行緒跑完的遊戲刻數。 */
    private const val SETTLE_TICKS = 5

    /** 等伺服器處理一個操作的最長時間。 */
    private val SYNC_TIMEOUT = 10.seconds

    /** 等開局的最長時間。 */
    private val READY_TIMEOUT = 2.minutes
}
