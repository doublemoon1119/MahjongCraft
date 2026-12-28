package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorldServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.offeredActions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.submit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.tableScreenshots
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitForAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilTableIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.ManagedTileEntityIds
import net.minecraft.server.MinecraftServer
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 載入台灣麻將的和牌時翻開暗槓場景：本人當莊家，帶著不公開的暗槓自摸。攤牌時本人的暗槓翻成牌面朝上，對家的暗槓維持朝下。
 *
 * - 需要前面步驟開好的牌局。場景把牌桌換成台灣麻將，排在其他台灣麻將步驟之後。
 * - 自摸後在伺服器讀兩組暗槓的牌：等本人暗槓的四張牌都播完動畫、牌面朝上。這段期間牌消失（例如換局清桌）就不可能再等到，
 *   等待以失敗結束；對家的暗槓在那一刻翻開也是失敗。
 */
internal object AutotestClosedKanWinStep : AutotestStep {
    override val id: String = "closed-kan-win"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        if (!context.check("A game is ready before the closed kan win scenario", context.ensureGameRunning())) return
        val tableId = checkNotNull(AutotestTable.tableId)
        val feedback = context.runCommand("mahjongcraft debug scenario load $SCENARIO_ID")
        // 指令只排程載入，結果之後才以回饋送回。
        val answered = context.waitUntil { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result" }
        if (!context.check("The closed kan win scenario loads", answered && feedback.succeeded, detail)) return
        if (!context.check("The closed kan win scenario presentation finishes", context.waitUntilTableIdle())) return

        val playerId = checkNotNull(context.client.player).uuid.toKotlinUuid()
        val game = AutotestWorldServices.services().gameRepository.getGame(tableId)
        if (!context.check("The closed kan win scenario has a game", game != null) || game == null) return
        val ownKan = game.tableState.players.firstOrNull { it.id == playerId }?.closedKanTileIds().orEmpty()
        val otherKan = game.tableState.players.filter { it.id != playerId }.flatMap { it.closedKanTileIds() }
        if (!context.check("Both closed kans are on the table", ownKan.size == KONG_SIZE && otherKan.size == KONG_SIZE, "own $ownKan, other $otherKan")) return
        context.tableScreenshots("closed-kan-win-before")

        val tsumo = context.waitForAction(BuiltInGameActionIds.TSUMO)
        if (!context.check("Tsumo is offered", tsumo != null, context.offeredActions()) || tsumo == null) return
        if (!context.check("Tsumo is accepted", context.submit(tsumo))) return

        val flipped = context.awaitServerOutcome(
            operation = "the winner's closed kan to turn face up",
            sample = { server -> (ownKan + otherKan).associateWith { tileId -> server.tileState(game.matchId, tileId) } },
            evaluate = { states -> flipOutcome(states, ownKan, otherKan) },
        )
        val reason = (flipped as? AutotestWaitResult.Failed)?.reason
        if (!context.check("The winner's closed kan turns face up and the other closed kan stays face down", flipped is AutotestWaitResult.Ready, reason)) return
        context.tableScreenshots("closed-kan-win-flipped")
    }

    /**
     * 判斷兩組暗槓目前的狀態。
     *
     * @param states 每張牌的姿態與是否還在播動畫。牌不在世界上時為 null。
     * @param ownKan 本人暗槓的牌。
     * @param otherKan 對家暗槓的牌。
     * @return 本人的暗槓全部翻開而且靜止時等到；牌不見或對家的暗槓翻開時失敗。
     */
    private fun flipOutcome(states: Map<Uuid, TileState?>, ownKan: List<Uuid>, otherKan: List<Uuid>): AutotestWaitOutcome<Unit> {
        val missing = states.filterValues { it == null }.keys
        val own = ownKan.map { states[it] }
        val other = otherKan.map { states[it] }
        return when {
            missing.isNotEmpty() -> AutotestWaitOutcome.Failed("Closed kan tiles left the table before the flip finished: $missing")
            other.any { it?.pose != MahjongTilePose.FACE_DOWN } -> AutotestWaitOutcome.Failed("The other player's closed kan turned: $other")
            own.all { it?.pose == MahjongTilePose.FACE_UP && !it.animating } -> AutotestWaitOutcome.Ready(Unit)
            else -> AutotestWaitOutcome.Pending("own closed kan $own")
        }
    }

    /**
     * 在伺服器讀一張管理中牌的姿態。
     *
     * @param matchId 牌所屬的場次。
     * @param tileId 牌的識別碼。
     * @return 牌的狀態。任何世界都找不到這張牌時為 null。
     */
    private fun MinecraftServer.tileState(matchId: Uuid, tileId: Uuid): TileState? = allLevels
        .firstNotNullOfOrNull { level -> ManagedTileEntityIds.find(level, matchId, tileId) }
        ?.let { tile -> TileState(pose = tile.tilePose, animating = tile.isAnimating) }

    /**
     * 玩家暗槓的牌。
     *
     * @return 依副露順序與組內順序排列的牌識別碼。
     */
    private fun MahjongPlayer.closedKanTileIds(): List<Uuid> = hand.melds.filter { it.type == MeldType.ClosedKan }.flatMap { meld -> meld.tiles.map { it.id } }

    /**
     * 一張牌在伺服器上的狀態。
     *
     * @property pose 目前的姿態。
     * @property animating 是否還有沒播完的動畫。
     */
    private data class TileState(val pose: MahjongTilePose, val animating: Boolean)

    /** 和牌時翻開暗槓的場景。 */
    private const val SCENARIO_ID = "mahjongcraft:taiwan/debug/closed_kan_win"

    /** 一組槓的張數。 */
    private const val KONG_SIZE = 4
}
