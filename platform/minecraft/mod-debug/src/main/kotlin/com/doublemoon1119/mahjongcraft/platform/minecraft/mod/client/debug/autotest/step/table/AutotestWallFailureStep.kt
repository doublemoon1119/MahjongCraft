package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.table

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.applyRoomSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endMatchAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.endRoundByCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.holdLocalTurn
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.ManagedTileEntityIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningWallState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugEntitySpawnFault
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import net.minecraft.world.phys.AABB
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicReference
import kotlin.uuid.Uuid

/**
 * 下一局的牌牆生成失敗時，上一局的牌不留在桌上，新的一局直接把牌發到手牌。
 *
 * - 先讓牌桌回到房間，把房間改成東風戰再開一場：一局戰在第一局結束後可能就結束整場，東風戰的第一局結束後不會。
 * - 牌桌玩日麻，這一局以實體牌牆開局，牌牆的牌都以隱形加入世界，不在落下前先出現。確認強制結束的選項補全列出日麻的選項。
 * - 讓這張牌桌之後的牌牆生成失敗，等輪到本機玩家動作時以 `/mahjongcraft debug round end` 結束這一局並開下一局。
 * - 第一次拒絕牌牆生成時（新牌牆的牌都還沒有加入世界），記下桌上所有屬於這張牌桌的牌與這時的對局，也就是牌牆失敗的那個開局。
 * - 那個開局的牌牆結果是失敗，發牌之後它的手牌在桌上，記下的牌都已移除。
 * - 對局在等待中結束或換成別場時直接記錄失敗並說明，不等到時限。
 * - 步驟結束時（包括檢查失敗或程式例外而提早結束時）恢復牌牆生成，中止牌桌上的對局讓共用牌桌回到房間，再把房間改回原本的設定。
 */
internal object AutotestWallFailureStep : AutotestStep {
    override val id: String = "wall-failure"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        val tableId = AutotestTable.tableId
        if (!context.check("The table is set up", tableId != null)) return
        checkNotNull(tableId)
        if (!context.check("The table is a room before the step", context.endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest frees the table for an East match"))) return
        val original = AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig
        if (!context.check("The room has settings", original != null)) return
        checkNotNull(original)
        val fault = AutotestWorldServices.debug().spawnFault
        try {
            context.checkFailedWallDeal(tableId, original, fault)
        } finally {
            fault.stopObserving(tableId, WALL_SOURCE)
            fault.restore(tableId, WALL_SOURCE)
            withContext(NonCancellable) { context.restoreRoom(tableId, original) }
        }
    }

    /**
     * 中止牌桌上的對局讓共用牌桌回到房間，房間設定已改變時改回原本的設定。
     *
     * @param tableId 牌桌識別碼。
     * @param original 房間原本的設定。
     */
    private suspend fun AutotestContext.restoreRoom(tableId: Uuid, original: GameConfig) {
        val inRoom = endMatchAt(tableId, reasonId = ABORT_REASON_ID, diagnostic = "Autotest ends the wall failure step")
        if (!check("The table is a room at the end of the step", inRoom)) return
        if (AutotestWorldServices.services().roomRepository.getRoom(tableId)?.gameConfig != original) {
            applyRoomSettings(tableId, original, "The room uses its original settings")
        }
    }

    /**
     * 在實體牌牆的一局中讓之後的牌牆生成失敗，開下一局，檢查牌牆失敗的那個開局把牌直接發到手牌，上一局的牌都已移除。
     *
     * @param tableId 牌桌識別碼。
     * @param original 房間原本的設定。
     * @param fault 讓牌牆生成失敗的故障。
     */
    private suspend fun AutotestContext.checkFailedWallDeal(tableId: Uuid, original: GameConfig, fault: DebugEntitySpawnFault) {
        // 東風戰的設定只有日麻有，其他規則的牌桌不適用這個步驟。
        val rule = original.ruleConfig
        if (!check("The table plays riichi", rule is RiichiRuleConfig, rule::class.simpleName)) return
        val east = original.copy(ruleConfig = (rule as RiichiRuleConfig).copy(gameLength = RiichiGameLength.East))
        if (!applyRoomSettings(tableId, east, "The room plays an East match")) return
        val spawnedHidden = ConcurrentLinkedQueue<Boolean>()
        fault.observe(tableId, WALL_SOURCE) { tile -> spawnedHidden += tile.isInvisible }
        if (!check("A match is ready at the table", ensureGameRunning())) return
        val prefix = "mahjongcraft debug round end ["
        val suggested = commandSuggestions(prefix)
        // 指令補全依候選文字排序，所以只比對候選。
        if (!check("The round end options follow the table's rule", suggested.toSet() == setOf("${prefix}dealer=", "${prefix}combo="), suggested.toString())) return
        val started = checkNotNull(AutotestWorldServices.services().gameRepository.getGame(tableId))
        val length = (started.tableState.config as? RiichiRuleConfig)?.gameLength
        if (!check("The started match is an East match", length == RiichiGameLength.East, "length $length")) return
        if (!check("The match is still in its first hand", started.tableState.roundSerial == 0, "round ${started.tableState.roundSerial}")) return
        val wall = openingWall(tableId, started.matchId)
        if (!check("The current hand opened with a physical wall", wall == OpeningWallState.Started, "wall $wall")) return
        fault.stopObserving(tableId, WALL_SOURCE)
        check(
            name = "The tiles of the wall stay hidden until they drop",
            passed = spawnedHidden.isNotEmpty() && spawnedHidden.all { it },
            detail = "${spawnedHidden.count { !it }} of ${spawnedHidden.size} visible",
        )
        val server = onServer { it }
        val refused = AtomicReference<RefusedWall?>()
        fault.fail(tableId, WALL_SOURCE) {
            refused.compareAndSet(
                null,
                RefusedWall(
                    tableTiles = managedTiles(server, tableId),
                    game = AutotestWorldServices.services(server).authoritativeStore.state.value.games[tableId],
                ),
            )
        }
        val turn = holdLocalTurn(sameRoundAs = started) ?: return
        if (!turn.use { endRoundByCommand() }) return

        val attempted = waitUntil { refused.get() != null || leftMatch(tableId, started) }
        if (!check("The next hand tries to build its wall", attempted && refused.get() != null, matchState(tableId, started))) return
        val failure = checkNotNull(refused.get())
        val failedGame = failure.game
        val nextHand = failedGame != null && failedGame.matchId == started.matchId && failedGame.tableState.roundSerial == started.tableState.roundSerial + 1
        if (!check("The failed wall belongs to the next hand of the match", nextHand, "round ${failedGame?.tableState?.roundSerial}")) return
        checkNotNull(failedGame)
        if (!check("The previous hand has tiles at the table when the wall fails", failure.tableTiles.isNotEmpty())) return

        val settled = waitUntil { openingWall(tableId, started.matchId) == OpeningWallState.Failed || leftMatch(tableId, started) }
        val outcome = openingWall(tableId, started.matchId)
        if (!check("The next hand records a failed wall", settled && outcome == OpeningWallState.Failed, "wall $outcome, ${matchState(tableId, started)}")) return
        // 發牌在同一次呈現裡先移除舊牌再擺出手牌，所以手牌出現時舊牌已經移除。
        val dealt = waitUntil { onServer { hasHandTiles(it, failedGame) } || leftMatch(tableId, started) }
        if (!check("The next hand deals its tiles straight to the hands", dealt && onServer { hasHandTiles(it, failedGame) }, matchState(tableId, started))) return
        val remaining = onServer { failure.tableTiles.count { id -> it.overworld().getEntity(id) != null } }
        check("No tile of the previous hand stays at the table", remaining == 0, "$remaining of ${failure.tableTiles.size} remain")
    }

    /**
     * 第一次拒絕牌牆生成時的桌子。
     *
     * @property tableTiles 這時桌上所有屬於這張牌桌的牌。
     * @property game 這時的對局，也就是牌牆失敗的那個開局。
     */
    private data class RefusedWall(val tableTiles: Set<UUID>, val game: Game?)

    /**
     * 對局是否已經結束或換成別場，等待不可能再成立。
     *
     * @param tableId 牌桌識別碼。
     * @param started 讓牌牆生成失敗之前的對局。
     * @return 已結束或換場時為 true。
     */
    private suspend fun AutotestContext.leftMatch(tableId: Uuid, started: Game): Boolean = onServer { server ->
        val game = AutotestWorldServices.services(server).authoritativeStore.state.value.games[tableId]
        game == null || game.matchId != started.matchId || game.isMatchOver
    }

    /**
     * 等待失敗時說明對局目前的狀態。
     *
     * @param tableId 牌桌識別碼。
     * @param started 讓牌牆生成失敗之前的對局。
     * @return 對局已結束、換場或仍在進行的第幾局。
     */
    private suspend fun AutotestContext.matchState(tableId: Uuid, started: Game): String = onServer { server ->
        val game = AutotestWorldServices.services(server).authoritativeStore.state.value.games[tableId]
        when {
            game == null -> "the table has no match"
            game.matchId != started.matchId -> "the table has another match"
            game.isMatchOver -> "the match is over"
            else -> "the match is at round ${game.tableState.roundSerial}"
        }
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
     * 桌旁所有屬於這張牌桌的牌。
     *
     * @param server 伺服器。
     * @param tableId 牌桌識別碼。
     * @return 牌的實體識別碼。
     */
    private fun managedTiles(server: MinecraftServer, tableId: Uuid): Set<UUID> = server.overworld()
        .getEntitiesOfClass(MahjongTileEntity::class.java, AABB(AutotestTable.POSITION).inflate(TILE_SEARCH_RADIUS)) { tile -> tile.managedTableId == tableId }
        .mapTo(mutableSetOf()) { tile -> tile.uuid }

    /**
     * [game] 開局時發到手牌的牌是否已有任何一張在世界中。
     *
     * @param server 伺服器。
     * @param game 牌牆失敗的那個開局。
     * @return 有任何一張手牌的實體時為 true。
     */
    private fun hasHandTiles(server: MinecraftServer, game: Game): Boolean = game.tableState.players.any { player -> player.hand.tiles.any { tile -> ManagedTileEntityIds.find(server.overworld(), game.matchId, tile.id) != null } }

    /** 牌牆生成的來源識別。 */
    private const val WALL_SOURCE = "tile-wall"

    /** 這個步驟中止對局使用的原因。不是正式原因，訊息與牌譜顯示為未知原因。 */
    private const val ABORT_REASON_ID = "mahjongcraft:autotest_wall_failure"

    /** 找桌旁牌的水平與垂直範圍。 */
    private const val TILE_SEARCH_RADIUS = 16.0
}
